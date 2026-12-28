import { Capacitor } from '@capacitor/core';
// "Source" addons in the InkShelf declarative format: the manifest describes an
// HTTP request (with {TITLE}/{AUTHOR}/{QUERY} placeholders) and how to map the
// JSON response into results carrying a magnet link / info-hash. Inkwell hands
// the magnet to the user's TorBox or Real-Debrid account to stream it.
import { getJson, sendJson } from '../lib/http.js';
import { addons, persisted, library } from '../lib/store.js';
import { logError, redact } from '../lib/report.js';
import { words, matches, cleanAuthor, otherBook, searchTitle, mainTitle } from '../lib/match.js';
import { infoHash, torboxCached } from './debrid.js';

export const isSourceManifest = (m) => !!(m && typeof m === 'object' && m.id && m.name && m.adapters?.source?.request?.url);

// No built-in sources: every source is an ordinary addon in Settings → Addons, shown by its
// own name and removable (a source that stops working — Bookracy — can just be removed).
// The ones Audiohub used to have built in are offered there as one-tap suggestions; on
// update they're added once as normal addons so nothing disappears (except Bookracy).
const SUGGESTED = [
  ['Knaben AudioBooks', 'audiobook', 'https://api.audiohubapp.com/addons/knaben-audiobooks.json', () => import('./builtin/knaben-audiobooks.json')],
  ['AudiobookBay', 'audiobook', 'https://api.audiohubapp.com/addons/audiobookbay.json', () => import('./builtin/audiobookbay.json')],
  ['Ink & Echo Audiobooks', 'audiobook', '', () => import('./builtin/inkandecho-audiobooks.json')],
  ['Knaben Ebooks', 'ebook', 'https://api.audiohubapp.com/addons/knaben-ebooks.json', () => import('./builtin/knaben-ebooks.json')],
  ['Ink & Echo Ebooks', 'ebook', '', () => import('./builtin/inkandecho-ebooks.json')],
].map(([name, kind, url, load]) => ({ name, kind, url, load }));
export const suggestedSources = () => SUGGESTED.filter((s) => !addons.get().some((a) => a.manifest.name === s.name));
export async function addSuggested(s) {
  const manifest = (await s.load()).default;
  addons.set((list) => [...list.filter((a) => a.manifest.id !== manifest.id), { kind: 'source', url: s.url, manifest }]);
  return manifest;
}
const moved = persisted('builtinsMoved', false);
if (!moved.get()) {
  moved.set(true);
  const hadBuiltins = Object.keys(library.get()).length > 0; // an existing install (they were always on)
  if (hadBuiltins) Promise.all(suggestedSources().map(addSuggested)).catch(() => {});
}
const OWN = new Set(SUGGESTED.map((s) => s.name));
export const sourceLabel = (name) => name;
// Leading tags some sources put on titles: "[EPUB] …", "M4B • Standard • ABB • …".
const cleanTitle = (t) => String(t).replace(/^\s*\[[^\]]{1,24}\]\s*/, '').replace(/^(?:[A-Za-z0-9+]{2,10}\s*•\s*){2,4}/, '').trim() || String(t);

// Anna's Archive, Mobilism and Bookshare search in the Android app's hidden browser: elsewhere
// (iPhone, the web app) they're left out quietly — the Book Hunt addon covers Anna's and Mobilism there.
const IN_APP_ONLY = new Set(['mobilism', 'annas', 'bookshare']);
const hiddenBrowser = () => Capacitor.getPlatform() === 'android' && Capacitor.isPluginAvailable('InkwellWeb');
// Book Hunt does the same searches on a server: on Android, where the built-in Anna's Archive /
// Mobilism are set up, it would only repeat their results — left out there.
const builtInsHere = () => hiddenBrowser() && addons.get().some((a) => a.special === 'mobilism' || a.special === 'annas');
export const sourceAddons = () =>
  addons.get().filter((a) => a.kind === 'source' && (!IN_APP_ONLY.has(a.special) || hiddenBrowser()) && !(a.manifest?.id === 'audiohub-bookhunt' && builtInsHere()));

// ---- helpers ----------------------------------------------------------------
function fill(v, vars, encode) {
  if (typeof v === 'string')
    return v.replace(/\{(TITLE|AUTHOR|QUERY|NARRATOR|ISBN|LIMIT)\}/gi, (_, k) => {
      const val = vars[k.toUpperCase()] ?? '';
      return encode ? encodeURIComponent(val) : val;
    });
  if (Array.isArray(v)) return v.map((x) => fill(x, vars, encode));
  if (v && typeof v === 'object') return Object.fromEntries(Object.entries(v).map(([k, x]) => [k, fill(x, vars, encode)]));
  return v;
}

const at = (obj, path) =>
  !path ? obj : String(path).split('.').reduce((o, k) => (o == null ? undefined : Array.isArray(o) && /^\d+$/.test(k) ? o[+k] : o[k]), obj);

// Share of the wanted title's words found in a result title, 0..1 — release
// names carry lots of extra words (author, format, uploader), so containment
// works better than symmetric similarity here.
function similarity(wanted, title) {
  const A = new Set(words(wanted)), B = new Set(words(title));
  if (!A.size || !B.size) return 0;
  let n = 0;
  A.forEach((w) => B.has(w) && n++);
  return n / A.size;
}

export function fmtSize(bytes) {
  const n = Number(bytes);
  if (!n) return '';
  const u = ['B', 'KB', 'MB', 'GB', 'TB'];
  const i = Math.min(u.length - 1, Math.floor(Math.log(n) / Math.log(1024)));
  return `${(n / 1024 ** i).toFixed(i >= 2 ? 1 : 0)} ${u[i]}`;
}

// Per-addon rate limiting + short result cache.
const calls = new Map();
const cache = new Map();
// Results survive restarts for a few hours, so reopening a book shows its sources at once.
const saved = persisted('sourceCache', {}); // key -> { t, v }
const SAVED_TTL = 6 * 3600e3;
function remembered(key) {
  const hit = cache.get(key) || saved.get()[key];
  return hit && Date.now() - hit.t < (cache.has(key) ? 10 * 60e3 : SAVED_TTL) ? hit.v : null;
}
// When a site doesn't answer: what it found for the same search before (up to 30 days old).
function fallback(addon, attempts) {
  for (const p of attempts) {
    const { title = '', author = '', query = '' } = p;
    const vars = { TITLE: title || query, AUTHOR: author, QUERY: query || [title, author].filter(Boolean).join(' '), LIMIT: '20' };
    const hit = saved.get()[addon.manifest.id + '|' + JSON.stringify(vars)];
    if (hit && Date.now() - hit.t < 30 * 86400e3 && hit.v?.length) return Object.assign([...hit.v], { older: hit.t });
  }
  return null;
}
function remember(key, v) {
  const e = { t: Date.now(), v };
  cache.set(key, e);
  saved.set((c) => {
    const next = { ...c, [key]: e };
    const keys = Object.keys(next);
    if (keys.length > 80) keys.sort((a, b) => next[a].t - next[b].t).slice(0, keys.length - 80).forEach((k) => delete next[k]);
    return next;
  });
}
// Respect an addon's requests-per-minute by waiting for a free slot instead of
// failing the search.
async function takeSlot(addon) {
  const rpm = addon.manifest.rateLimit?.requestsPerMinute;
  if (!rpm) return;
  for (let tries = 0; tries < 30; tries++) {
    const now = Date.now();
    const recent = (calls.get(addon.manifest.id) || []).filter((t) => now - t < 60e3);
    if (recent.length < rpm) {
      recent.push(now);
      calls.set(addon.manifest.id, recent);
      return;
    }
    calls.set(addon.manifest.id, recent);
    await new Promise((r) => setTimeout(r, Math.min(5000, 60e3 - (now - recent[0]) + 50)));
  }
  throw new Error(`${addon.manifest.name}: too many searches right now — try again in a minute`);
}

function cachedFlag(v) {
  if (v === true) return { any: true };
  if (!v || typeof v !== 'object') return { any: false };
  const flat = JSON.stringify(v).toLowerCase();
  return {
    torbox: /torbox|"tb"/.test(flat) && /true|cached|instant/.test(flat) ? !!(v.torbox ?? v.tb ?? v.TorBox ?? true) : false,
    realdebrid: /real|"rd"/.test(flat) && /true|cached|instant/.test(flat) ? !!(v.realdebrid ?? v.rd ?? v.RealDebrid ?? v['real-debrid'] ?? true) : false,
    any: /true|cached|instant/.test(flat),
  };
}

// ---- search ------------------------------------------------------------------
async function run(addon, params, onSlow) {
  // Try the precise search first; if it finds nothing, widen it (title only, then
  // the plain query). A dropped connection or a slow site (often a free server
  // waking up, or a busy search for a popular title) gets one more, longer go.
  const { title = '', author = '', query = '' } = params;
  const attempts = [params];
  if (author) attempts.push({ title, query });
  let lastErr = null;
  for (const p of attempts) {
    for (let retry = 0; retry < 2; retry++) {
      try {
        const r = await runOnce(addon, p, retry);
        // A wider search (title only) still has to be this book: same check as the precise one.
        if (r.length) return title && author && !p.author ? Object.assign(sameBook(r, title, author), { partial: r.partial }) : r;
        break;
      } catch (e) {
        lastErr = e;
        if (e.final || /too many searches/.test(e.message)) throw e;
        // Twice too slow: say so rather than make you wait through a wider search too.
        if (retry) {
          if (e.timeout) throw e;
          break;
        }
        if (e.timeout) onSlow?.();
        await new Promise((res) => setTimeout(res, 800));
      }
    }
  }
  if (lastErr) {
    const old = fallback(addon, attempts);
    if (old) return title && author ? Object.assign(sameBook(old, title, author), { older: old.older }) : old;
    throw lastErr;
  }
  return [];
}

// The same search already on its way (the book page refreshing, a second list) shares
// that request instead of sending another to a slow site.
const inflight = new Map();
function runOnce(addon, p, retry = 0) {
  const { title = '', author = '', query = '' } = p;
  const vars = { TITLE: title || query, AUTHOR: author, QUERY: query || [title, author].filter(Boolean).join(' '), LIMIT: '20' };
  const key = addon.manifest.id + '|' + JSON.stringify(vars);
  const hit = remembered(key);
  if (hit) return Promise.resolve(hit);
  // Browser-backed sources (Mobilism): searched in the in-app browser, not fetched as JSON.
  const once =
    addon.special === 'mobilism' ? () => searchMobilism(vars, p)
    : addon.special === 'annas' ? () => searchAnnas(vars, p)
    : addon.special === 'bookshare' ? () => searchBookshare(vars, p)
    : () => searchOnce(addon, vars, key, p, retry);
  if (!inflight.has(key)) inflight.set(key, once().finally(() => inflight.delete(key)));
  return inflight.get(key);
}

// Mobilism Audiobooks: topics from forum 124, checked one by one in your signed-in session.
async function searchMobilism(vars, { title = '', author = '', query = '' }) {
  const { search } = await import('./mobilism.js');
  // The forum needs every word in the post's title, and posts rarely carry the subtitle:
  // the main title (before ":" / " - "), without small words the forum ignores.
  const SKIP = new Set(['the', 'and', 'for', 'with', 'from', 'that', 'this', 'into', 'your', 'you', 'are', 'was', 'its', 'our']);
  const keyWords = (t) => words(String(t || '').split(/\s*[:(\[]|\s[-–—|]\s/)[0]).filter((w) => w.length >= 3 && !SKIP.has(w));
  const main = keyWords(title || query).join(' ') || title || query;
  let results = await search(main, title || query);
  // Nothing: the first words of the title and the author's surname.
  if (!results.length && title) {
    const sur = words(String(author || '').split(/,|&|\band\b/)[0]).slice(-1)[0] || '';
    const short = [...keyWords(title).slice(0, 2), sur].filter(Boolean).join(' ');
    if (short && short !== main) results = await search(short, title);
  }
  if (title && author) results = sameBook(results, title, author);
  return results;
}

// Anna's Archive: ebooks, searched in the in-app browser (title + author, then the title alone).
async function searchAnnas(vars, { title = '', author = '', query = '' }) {
  const { search } = await import('./annas.js');
  const q = query || [title, author].filter(Boolean).join(' ');
  let results = await search(q);
  if (!results.length && title && author) results = await search(title);
  if (title && author) results = sameBook(results, title, author);
  return results;
}

// Bookshare: your membership, searched in the in-app browser (title + author, then the title).
async function searchBookshare(vars, { title = '', author = '', query = '' }) {
  const { search } = await import('./bookshare.js');
  const q = query || [title, author].filter(Boolean).join(' ');
  let results = await search(q);
  if (!results.length && title && author) results = await search(title);
  if (title && author) results = sameBook(results, title, author);
  return results;
}

/** The headers an addon asks your details in (manifest.userConfig.fields), from what you entered. */
export function userHeaders(addon) {
  const out = {};
  for (const f of addon?.manifest?.userConfig?.fields || []) {
    const v = String(addon?.config?.[f.key] ?? '').trim();
    if (f.header && v) out[f.header] = encodeURIComponent(v);
  }
  return out;
}

const slowSources = new Map(); // addon id -> { fails, at }: sources that keep timing out
async function searchOnce(addon, vars, key, { title = '', author = '', query = '' }, retry) {
  const src = addon.manifest.adapters.source;
  await takeSlot(addon);

  const req = src.request || {};
  const method = (req.method || 'GET').toUpperCase();
  const url = fill(req.url, vars, true);
  // Your own details for this addon (Book Hunt: your Mobilism login, your Anna's key), kept on
  // this device and sent with each search in the headers the addon asks for.
  const headers = { ...(req.headers || {}), ...userHeaders(addon) };
  // Torrent search sites can take a while; the second go waits longer. A source that timed out
  // twice in the last half hour (down, or very slow) gets only 10 s — the others aren't held up.
  const id = addon.manifest.id;
  const slow = slowSources.get(id);
  const stalled = slow && slow.fails >= 2 && Date.now() - slow.at < 30 * 60e3;
  const timeout = stalled ? 10000 : Math.max(req.timeout || 0, retry ? 60000 : 30000);
  let data;
  try {
    data =
      method === 'GET'
        ? await getJson(url, { headers, timeout, fresh: true })
        : await sendJson(url, method, fill(req.body || {}, vars, false), headers, { timeout });
    slowSources.delete(id);
  } catch (e) {
    // AudiobookBay's server unreachable from this phone (its name not found — a network's DNS —
    // or the server down): the phone searches AudiobookBay itself at the site's own address
    // (Android; same as AudioYam), answering in this source's shape.
    data = await abbFromPhone(addon, url, src.response || {}, e, title || query).catch(() => null);
    // RuTracker refuses the worker's Cloudflare addresses: the phone searches it itself, with your
    // own RuTracker login in the in-app browser (Android). "Sign in" is said, not swallowed.
    if (!data) data = await rutrackerFromPhone(addon, url, src.response || {}, e, title || query);
    if (!data) {
      if (/timed out|timeout|took too long/i.test(e?.message || '')) slowSources.set(id, { fails: (slow && Date.now() - slow.at < 30 * 60e3 ? slow.fails : 0) + 1, at: Date.now() });
      if (stalled) throw Object.assign(new Error(`${addon.manifest.name} isn't answering — skipped for now`), { final: true });
      throw e;
    }
  }

  const res = src.response || {};
  const list = at(data, res.resultsPath);
  // Say why nothing shows instead of failing silently (these aren't retried).
  const why = (msg) => Object.assign(new Error(msg), { final: true });
  const hasData = data && typeof data === 'object' && Object.keys(data).length > 0;
  if ((list === undefined && hasData) || (list != null && !Array.isArray(list)))
    throw why(`unexpected reply — no result list at "${res.resultsPath || '(top level)'}" (keys: ${Object.keys(data || {}).slice(0, 6).join(', ')})`);
  // Nothing found and the addon says why (Book Hunt: "Mobilism's bot check stopped the server"):
  // shown under the results instead of an empty silence.
  const said = data && typeof data.errors === 'object' ? Object.values(data.errors).filter(Boolean) : [];
  if (Array.isArray(list) && !list.length && said.length) throw why(said.join(' · '));
  const map = res.mapping || {};
  const get = (row, field) => (map[field] ? at(row, map[field]) : row[field]);
  const threshold = addon.manifest.matching?.threshold ?? 0;
  const wanted = title || query;

  const all = (Array.isArray(list) ? list : [])
    .map((row, i) => {
      const r = {
        key: `${addon.manifest.id}:${i}:${get(row, 'infoHash') || get(row, 'title')}`,
        addon: addon.manifest.name,
        // An ebook source's results are ebooks, whatever their names say (Read, not Play).
        contentType: addon.manifest.contentType || '',
        title: OWN.has(addon.manifest.name) ? cleanTitle(get(row, 'title') || 'Untitled') : String(get(row, 'title') || 'Untitled'),
        author: get(row, 'author') || '',
        narrator: get(row, 'narrator') || '',
        magnet: get(row, 'magnetUrl') || get(row, 'magnet') || '',
        hash: '',
        size: Number(get(row, 'sizeBytes')) || 0,
        // Not given by the source (AudiobookBay's own pages don't show it): unknown, not 0.
        seeders: get(row, 'seeders') == null || get(row, 'seeders') === '' ? null : Number(get(row, 'seeders')) || 0,
        format: get(row, 'format') || '',
        language: get(row, 'language') || '',
        date: get(row, 'date') || '',
        cache: cachedFlag(get(row, 'debridCache')),
        link: get(row, 'downloadUrl') || get(row, 'url') || get(row, 'link') || get(row, 'pageUrl') || '',
      };
      r.hash = infoHash(r.magnet, get(row, 'infoHash'));
      // A forum topic's file-host links (Book Hunt's Mobilism results): sent to TorBox /
      // Real-Debrid as with Mobilism in the Android app.
      const dls = get(row, 'downloads');
      if (Array.isArray(dls) && dls.length) {
        r.downloads = dls.filter((d) => d && /^https?:/i.test(d.url || '')).map((d) => ({ url: d.url, host: d.host || '' }));
        r.inApp = true;
      }
      r.score = wanted ? similarity(wanted, r.title) : 1;
      return r;
    })
    .filter((r) => r.magnet || r.hash || /^https?:/i.test(r.link));
  if (list?.length && !all.length) throw why(`found ${list.length} result${list.length === 1 ? '' : 's'} but none had a magnet, info-hash or link — check the addon's mapping`);
  // Keep close matches; if the addon's threshold would hide everything, show the best few anyway.
  const close = all.filter((r) => r.score >= Math.min(threshold, 0.9));
  let results = close.length ? close : all.filter((r) => r.score >= 0.34).slice(0, 8);
  // From a book page (title and author known), keep only results for that book.
  if (title && author) results = sameBook(results, title, author);

  // A source that says 0 seeders for every result doesn't know them (AudiobookBay's pages
  // don't show seeders): unknown, not dead — else they all sit behind "no seeders".
  if (results.length && results.every((r) => r.seeders === 0 || r.seeders == null)) for (const r of results) r.seeders = null;
  results.sort((a, b) => Number(b.cache.any) - Number(a.cache.any) || Number(b.seeders !== 0) - Number(a.seeders !== 0) || b.score - a.score || (b.seeders || 0) - (a.seeders || 0));
  // For "Report a problem": what was asked and how many came back / were kept.
  noteSearch(addon, url, {
    reply: data == null ? 'empty reply' : Array.isArray(list) ? `${list.length} results` : 'no result list',
    usable: all.length,
    kept: results.filter((r) => !r.loose).length,
    loose: results.filter((r) => r.loose).length,
  });
  // Only remember searches that found something, so a temporary empty answer isn't sticky.
  // (Not when part of the addon failed: "Try again" should really ask again.)
  if (results.length && !said.length) remember(key, results);
  // Some found, but part of the addon failed (Book Hunt: Mobilism answered, Anna's Archive didn't):
  // the results show, and why the rest is missing is said under them.
  if (results.length && said.length) results.partial = said.join(' · ');
  return results;
}

// The last few searches per source, for Settings → Report a problem.
const searchLog = [];
function noteSearch(addon, url, info) {
  searchLog.push({ t: Date.now(), name: addon.manifest.name, url: redact(url), ...info });
  if (searchLog.length > 12) searchLog.shift();
}
export const recentSearches = () => searchLog.slice();

// The book's author(s) as first and last names: "Vivek H. Murthy, Jane Doe" ->
// { last: [murthy, doe], first: [vivek, jane] } (initials and "Dr" / "PhD" left out).
const NOT_NAMES = new Set(['phd', 'md', 'mrs', 'jr', 'sr', 'prof', 'dr']);
function names(author) {
  const last = [];
  const first = [];
  for (const a of String(author).split(/,|&|\band\b|;/)) {
    const w = words(cleanAuthor(a)).filter((x) => x.length >= 3 && !NOT_NAMES.has(x));
    if (!w.length) continue;
    last.push(w[w.length - 1]);
    if (w.length > 1) first.push(w[0]);
  }
  return { last, first };
}

// Release details that say nothing about which book it is.
const NOISE = /^(\d+|\d+kbps|kbps|mp3|m4b|m4a|aac|flac|opus|epub|pdf|mobi|azw3|audiobook|audio|book|ebook|unabridged|abridged|retail|vbr|cbr|read|narrated|english|eng|web|dl|rip|cd|part|pt|vol|volume|edition|complete|series|full|cast)$/;

/**
 * How surely a result is this book (from a book page, where title and author are known):
 * - title + the author's last name: yes
 * - title + only the first name: yes if the rest of the name is just release details
 *   ("Together (Vivek) MP3"), not other words ("Together Again – Vivek's Show")
 * - a long title (3+ words) with every word present: yes, even without the author
 * Anything else is marked loose: hidden behind "Show loose matches", never lost.
 */
/** Only the results that are surely this book (from sameBook below). */
export const sureMatches = (list, title, author) => sameBook(list, title, author).filter((r) => !r.loose);

function sameBook(list, title, author) {
  const t = searchTitle(title);
  const tw = new Set(words(t));
  const { last, first } = names(author);
  const long = tw.size >= 3;
  return list.map((r) => {
    const text = `${r.title} ${r.author || ''} ${r.narrator || ''}`;
    // Clearly another book (of the same author or series): never this one, however it matches.
    if (otherBook(r.title, t, author)) return { ...r, loose: true };
    let ok = false;
    if (matches(t, text)) {
      const hay = new Set(words(text));
      // The surname, or near it ("Dawkin" in a file name for "Dawkins").
      if (last.some((n) => hay.has(n) || (n.length >= 4 && [...hay].some((h) => h.startsWith(n) && h.length - n.length <= 2)))) ok = true;
      else if (long && r.score >= 0.6) ok = true;
      else if (first.some((n) => hay.has(n))) {
        const rest = words(r.title).filter((w) => !tw.has(w) && !first.includes(w) && !NOISE.test(w));
        ok = rest.length <= 1;
      }
    }
    return ok ? r : { ...r, loose: true };
  });
}

/**
 * Search the installed source addons (all, or just those named in `only`).
 * `onResult(addonName, results, error, slow)` per addon; `slow` means it's still trying.
 */
// A source that never answers (a request that neither ends nor fails) no longer keeps the search —
// and the book page's "Looking…" — going for ever: after this it counts as not answering, and its
// results still show if they come later.
export const SOURCE_DEADLINE = 35e3; // was 50 s: one slow source kept the whole list waiting (28 Dec)
export function searchSources(params, onResult, only = null) {
  return Promise.all(
    sourceAddons()
      .filter((a) => !only || only.includes(a.manifest.name))
      .map((a) => {
        let done = false;
        const work = searchOne(a, params, onResult).finally(() => (done = true));
        const late = new Promise((r) => setTimeout(r, SOURCE_DEADLINE)).then(() => {
          if (!done) onResult(a.manifest.name, [], Object.assign(new Error("didn't answer in time"), { slow: true }));
        });
        return Promise.race([work, late]);
      })
  );
}

function searchOne(a, params, onResult) {
  return run(a, params, () => onResult(a.manifest.name, [], null, true))
          .then((r) => {
            // Show results straight away; which ones TorBox can stream instantly is filled in after.
            // Didn't answer, but found this book before: show that, and say so.
            if (r.older) return onResult(a.manifest.name, r, Object.assign(new Error('older'), { older: r.older }));
            const part = r.partial ? Object.assign(new Error(r.partial), { partial: true }) : null;
            onResult(a.manifest.name, r, part);
            return markInstant(r).then((marked) => marked && onResult(a.manifest.name, marked, part));
          })
          .catch((e) => {
            logError(`source ${a.manifest.name}`, `${e.status ? `HTTP ${e.status} ` : ''}${e.message}`);
            onResult(a.manifest.name, [], e);
          });
}

/** The results again with TorBox's instant (cached) ones marked and moved up, or null if none. */
async function markInstant(results) {
  const instant = await Promise.race([torboxCached(results.map((r) => r.hash)), new Promise((r) => setTimeout(() => r(new Set()), 8000))]);
  if (!instant.size) return null;
  const out = results.map((r) => (instant.has(r.hash) ? { ...r, cache: { ...r.cache, torbox: true, any: true } } : r));
  return out.sort((a, b) => Number(b.cache.any) - Number(a.cache.any) || Number(b.seeders !== 0) - Number(a.seeders !== 0) || b.score - a.score || (b.seeders || 0) - (a.seeders || 0));
}

/**
 * An AudiobookBay source that failed (its worker couldn't reach the site): the same search from the
 * phone (sources/abbdirect.js), put into the shape this source's manifest reads (its results path
 * and field names). null when it isn't AudiobookBay, not Android, or the phone can't reach it either.
 */
async function rutrackerFromPhone(addon, url, res, err, wanted = '') {
  const rt = await import('./rutracker.js');
  if (!rt.available() || !rt.isRutracker(addon, url)) return null;
  let q = '';
  try {
    q = new URL(url).searchParams.get('q') || '';
  } catch {}
  if (!q) q = mainTitle(wanted) || wanted;
  if (!q) return null;
  const { results } = await rt.search(q);
  const { logError } = await import('../lib/report.js');
  logError(`source ${addon.manifest.name}`, `the worker failed (${String(err?.message || err).slice(0, 80)}); searched from the phone: ${results.length} results`);
  const map = res.mapping || {};
  const items = results.map((r) => {
    if (!Object.keys(map).length) return r;
    const o = {};
    for (const [field, key] of Object.entries(map)) if (typeof key === 'string' && r[field] !== undefined) o[key] = r[field];
    return o;
  });
  const path = String(res.resultsPath || '').split('.').filter(Boolean);
  if (!path.length) return items;
  const out = {};
  path.reduce((node, k, i) => (node[k] = i === path.length - 1 ? items : {}), out);
  return out;
}

async function abbFromPhone(addon, url, res, err, wanted = '') {
  // Which addons the phone stands in for comes from the config (the store build names no site).
  const { canSearchDirect, abbSearchDirect, helpsAddon } = await import('./abbdirect.js');
  if (!canSearchDirect() || !(await helpsAddon(addon, url))) return null;
  // A GET source carries the words in its link (?q=); Audiohub+'s own server takes them in the body.
  let q = '';
  try {
    q = new URL(url).searchParams.get('q') || '';
  } catch {}
  if (!q) q = mainTitle(wanted) || wanted;
  if (!q) return null;
  const { logError } = await import('../lib/report.js');
  try {
    const { results } = await abbSearchDirect(q);
    logError(`source ${addon.manifest.name}`, `the worker failed (${err?.status ? `HTTP ${err.status} ` : ''}${String(err?.message || err).slice(0, 80)}); searched from the phone: ${results.length} results`);
    const map = res.mapping || {};
    const items = results.map((r) => {
      const o = {};
      for (const [field, key] of Object.entries(map)) if (typeof key === 'string' && r[field] !== undefined) o[key] = r[field];
      return Object.keys(map).length ? o : r;
    });
    const path = String(res.resultsPath || '').split('.').filter(Boolean);
    if (!path.length) return items;
    const out = {};
    path.reduce((node, k, i) => (node[k] = i === path.length - 1 ? items : {}), out);
    return out;
  } catch (e) {
    logError(`source ${addon.manifest.name}`, e.message);
    return null;
  }
}
