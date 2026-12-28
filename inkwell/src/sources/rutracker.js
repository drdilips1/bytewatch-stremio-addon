// RuTracker searched from the phone (Audiohub+, Android). RuTracker now refuses requests from the
// rutracker worker's Cloudflare addresses (HTTP 403 even with a valid login), so when the
// RuTracker addon's server fails, the phone searches the site itself in the app's hidden browser,
// with your own RuTracker login (signed in once in the in-app browser; the cookie stays on the
// phone). The answer is shaped like the worker's (`results` of { title, author, magnetUrl, … }),
// so the addon's mapping reads it as usual.
import { registerPlugin, Capacitor } from '@capacitor/core';

const Web = registerPlugin('InkwellWeb');
export const BASE = 'https://rutracker.org/forum';
const FORUM = '1501'; // English-language audiobooks (as the worker)
const MAX_TOPICS = 12; // topic pages opened for their magnets
const TOGETHER = 3;
const PAGE_TIMEOUT = 25000;

export const available = () => Capacitor.getPlatform() === 'android' && Capacitor.isPluginAvailable('InkwellWeb');
/** The RuTracker addon (its address goes through /rutracker/ or the rutracker worker). */
export const isRutracker = (addon, url = '') => /rutracker/i.test(`${url} ${addon?.url || ''} ${addon?.manifest?.id || ''}`);

const fail = (message, extra = {}) => Object.assign(new Error(message), { final: true, ...extra });
export const SIGN_IN = 'Sign in to RuTracker on this phone (tap Sign in to RuTracker), then search again';

// Refused on this phone too: remembered for 6 hours, so later searches skip the phone at once instead
// of loading RuTracker in the hidden browser and waiting out its check every time — that froze the
// screen and held every book's Sources for ~50 s (28 Dec). Signing in again clears it.
const REFUSED_KEY = 'inkwell:rutrackerRefusedAt';
const REFUSED_FOR = 6 * 3600e3;
const refusedRecently = () => Date.now() - (Number(localStorage.getItem(REFUSED_KEY)) || 0) < REFUSED_FOR;
const markRefused = () => localStorage.setItem(REFUSED_KEY, String(Date.now()));

/** RuTracker's log-in page in the in-app browser (its cookie is kept by the app). */
export const signIn = () => (localStorage.removeItem(REFUSED_KEY), Web.open({ url: `${BASE}/login.php`, title: 'RuTracker — sign in' }));

const parse = (html) => new DOMParser().parseFromString(html, 'text/html');
async function page(path, { visit = true } = {}) {
  const r = await Promise.race([Web.trackerFetch({ base: 'https://rutracker.org', path: '/forum/' + path }), new Promise((_, no) => setTimeout(() => no(fail('RuTracker didn’t answer in time')), PAGE_TIMEOUT))]);
  const html = String(r?.text || '');
  // Refused in the background (a bot check — DDoS-Guard / Cloudflare — stops scripted requests):
  // the page opened the way a person would, as Mobilism does; the check clears itself there.
  // Topic pages (visit: false) never do this: up to 12 full pages loading in the hidden browser
  // froze the app's own screen (28 Dec); a refused topic is skipped instead.
  if ((r?.status || 0) === 403 && !visit) return { status: 403, html, doc: parse(html) };
  if ((r?.status || 0) === 403) {
    const v = await Web.pageVisit({ url: `${BASE}/${path}`, timeout: PAGE_TIMEOUT }).catch(() => null);
    if (v?.html && !v.check && v.status !== 403) return { status: 200, html: v.html, doc: parse(v.html) };
    const said = clean(v?.title || parse(html).title || '').slice(0, 60);
    return { status: 403, html, doc: parse(html), said, check: !!v?.check };
  }
  return { status: r?.status || 0, html, doc: parse(html) };
}

const clean = (s) => String(s || '').replace(/\s+/g, ' ').trim();
const signedOut = (doc, html) => (/name=["']login_username/i.test(html) || !!doc.querySelector('input[name="login_username"]')) && !doc.querySelector('a.tLink, a[href*="viewtopic.php?t="].tt-text');

/** The search page → [{ id, title, size, seeders }]. */
export function rowsOn(doc) {
  const out = [];
  const seen = new Set();
  for (const tr of doc.querySelectorAll('tr')) {
    const a = tr.querySelector('a.tLink, a.tt-text, a[href*="viewtopic.php?t="]');
    const id = /[?&]t=(\d+)/.exec(a?.getAttribute('href') || '')?.[1];
    if (!id || seen.has(id)) continue;
    const title = clean(a.textContent);
    if (!title) continue;
    seen.add(id);
    const sizeCell = tr.querySelector('td.tor-size, [data-ts_text].tor-size') || tr.querySelector('td[data-ts_text]');
    const size = Number(sizeCell?.getAttribute('data-ts_text')) || 0;
    const seed = tr.querySelector('.seedmed, b.seedmed, .seed');
    out.push({ id, title, size: size > 1024 ? size : 0, seeders: seed ? Number(clean(seed.textContent).replace(/\D/g, '')) || 0 : null });
  }
  return out;
}

/** "Weir Andy - Project Hail Mary [2021, MP3]" → "Weir Andy" (the Latin part when it's Russian / English). */
export function authorOf(title) {
  const t = String(title || '').replace(/^\[[^\]]{1,40}\]\s*/, '');
  const m = t.split(/\s+[-–—]\s+/);
  if (m.length < 2) return '';
  let a = m[0].replace(/\[[^\]]*\]|\([^)]*\)/g, '').trim();
  if (a.includes('/')) a = a.split('/').map((x) => x.trim()).find((x) => /[A-Za-z]/.test(x)) || a;
  return a;
}
const formatOf = (title) => /\b(MP3|FLAC|M4B|M4A|AAC|OGG|OPUS)\b/i.exec(title)?.[1]?.toUpperCase() || 'audiobook';

async function topic(row) {
  try {
    const { html } = await page(`viewtopic.php?t=${row.id}`, { visit: false });
    const magnet = /href=["'](magnet:[^"']+)["']/i.exec(html)?.[1]?.replace(/&amp;/g, '&') || '';
    if (!magnet) return null;
    return {
      title: row.title,
      author: authorOf(row.title),
      narrator: '',
      language: 'English',
      format: formatOf(row.title),
      sizeBytes: row.size,
      seeders: row.seeders,
      magnetUrl: magnet,
      infoHash: (/xt=urn:btih:([a-z0-9]{32,40})/i.exec(magnet)?.[1] || '').toUpperCase(),
      sourceUrl: `${BASE}/viewtopic.php?t=${row.id}`,
    };
  } catch {
    return null;
  }
}

/** Search RuTracker's English audiobooks from the phone: { results } like the worker's answer. */
export async function search(query) {
  const q = clean(query);
  if (!available() || q.length < 2) return { results: [] };
  if (refusedRecently()) throw fail('RuTracker refused this phone earlier — tap Sign in to RuTracker to try again', { signin: true });
  const { status, html, doc, said, check } = await page(`tracker.php?f=${FORUM}&nm=${encodeURIComponent(q)}`);
  if (status === 302 || signedOut(doc, html)) throw fail(SIGN_IN, { signin: true });
  // Still refused: open RuTracker once on screen (its check, and your sign-in), then search again.
  if (status === 403) markRefused();
  if (status === 403) throw fail(`RuTracker refused this phone (${check ? 'its bot check' : said ? `“${said}”` : 'HTTP 403'}) — tap Sign in to RuTracker, let it load / log in, then come back`, { signin: true });
  if (status >= 400) throw fail(`RuTracker answered HTTP ${status} on this phone too`);
  const rows = rowsOn(doc).slice(0, MAX_TOPICS);
  const results = [];
  for (let i = 0; i < rows.length; i += TOGETHER) results.push(...(await Promise.all(rows.slice(i, i + TOGETHER).map(topic))).filter(Boolean));
  return { results };
}
