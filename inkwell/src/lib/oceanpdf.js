// Private OceanofPDF catalogue (personal builds only, VITE_OCEANPDF_PRIVATE=true): the search
// runs in the app's own browser (OceanPDFActivity), where you pass any site check yourself and tap
// Import results. Results are kept here — not in the Ebooks screen — so they survive leaving the
// screen, and Android closing the app while the browser is open.
import { Capacitor, registerPlugin } from '@capacitor/core';
import { persisted } from './store.js';

const OceanPDF = registerPlugin('OceanPDF');
// Off for now (owner, 28 Dec): its hidden searches slowed the book page. Set OCEAN_ON to true to bring it back.
const OCEAN_ON = false;
export const CAN_OCEAN_PDF = OCEAN_ON && import.meta.env.VITE_OCEANPDF_PRIVATE === 'true' && Capacitor.getPlatform() === 'android' && Capacitor.isPluginAvailable('OceanPDF');

/** { query, items: [{ id, title, url, cover, author, formats }], at } — the last import. */
export const oceanHits = persisted('oceanHits', { query: '', items: [], at: 0 });
/** The query waiting on the browser ('' when none). */
export const oceanBusy = persisted('oceanBusy', { query: '' });
oceanBusy.set({ query: '' }); // never left spinning after a restart

const decode = (s) => String(s || '').replace(/&#(\d+);/g, (_, n) => String.fromCharCode(+n)).replace(/&amp;/g, '&').replace(/&quot;/g, '"').replace(/&#039;|&apos;/g, "'");
export const oceanTitle = (title) =>
  decode(title)
    .replace(/^(\s*\[(?:PDF|EPUB)\]\s*)+/i, '')
    .replace(/\s+Download\s*$/i, '')
    .trim();
export const oceanFormats = (title) => ['PDF', 'EPUB'].filter((f) => String(title || '').toUpperCase().includes('[' + f + ']'));
const okUrl = (u) => {
  try {
    const x = new URL(u);
    return x.protocol === 'https:' && /^(www\.)?oceanofpdf\.com$/i.test(x.hostname);
  } catch {
    return false;
  }
};
const okImg = (u) => {
  try {
    return new URL(u).protocol === 'https:';
  } catch {
    return false;
  }
};

/** Only well-formed results from the site itself (the native side checks too). */
export function cleanHits(items) {
  return (Array.isArray(items) ? items : [])
    .filter((x) => x && x.title && okUrl(x.url))
    .slice(0, 50)
    .map((x) => ({
      id: String(x.id || x.url),
      title: oceanTitle(x.title),
      formats: oceanFormats(decode(x.title)),
      url: String(x.url),
      cover: okImg(x.cover) ? String(x.cover) : '',
      author: decode(x.author).trim().slice(0, 120),
    }))
    .filter((x) => x.title);
}

/** Every result imported so far (newest first, at most 300), so a book's sources can show its copies. */
export const oceanAll = persisted('oceanAll', { items: [] });
const words = (s) =>
  String(s || '')
    .toLowerCase()
    .normalize('NFKD')
    .replace(/[\u0300-\u036f]/g, '')
    .split(/[^a-z0-9]+/)
    .filter((w) => w.length > 1 && !/^(the|an|of|and|by|pdf|epub|download|book|novel)$/.test(w));
/** The main title (no subtitle or series bracket), for searching and matching. */
export const mainOceanTitle = (t) => String(t || '').split(/\s*[:(\[]|\s+[-–—]\s+/)[0].trim();
/** An author's surname ("David Epstein" and "Epstein, David" both: epstein). */
export const surnameOf = (author) => {
  const a = String(author || '').split(/\s*(?:&|;|\band\b)\s*/)[0];
  const w = words(a.includes(',') ? a.split(',')[0] : a);
  return w[w.length - 1] || '';
};
/** The author a result names, or the one in its address (…/authors/dorthe-nors/…). */
const authorOf = (h) => h.author || (/\/authors\/([a-z0-9-]+)\//i.exec(h.url || '')?.[1] || '').replace(/-/g, ' ');
/** Results that are this book: the same main title (no extra words) and the same author. */
export function oceanMatches(title, author, items) {
  const want = words(mainOceanTitle(title));
  if (!want.length) return [];
  const same = new Set(want);
  const last = surnameOf(author);
  return (items || []).filter((h) => {
    const have = new Set(words(mainOceanTitle(oceanTitle(h.title))));
    if (have.size !== same.size || ![...same].every((w) => have.has(w))) return false;
    const by = words(authorOf(h));
    if (!last) return true;
    // No author on either side: only a title long enough to be this book.
    return by.length ? by.includes(last) : want.length >= 3;
  });
}
function remember(items) {
  oceanAll.set((all) => {
    const urls = new Set(items.map((x) => x.url));
    return { items: [...items, ...(all.items || []).filter((x) => !urls.has(x.url))].slice(0, 300) };
  });
}

/** Hidden searches: title (lower case) -> { at, check } — once a day per title; `check`: the site wants you. */
export const oceanSearched = persisted('oceanSearched', {});
/** The title a hidden search is running for ('' when none). */
export const oceanQuiet = persisted('oceanQuiet', { q: '' });
oceanQuiet.set({ q: '' });
const DAY = 864e5;
const mark = (k, v) => oceanSearched.set((all) => ({ ...Object.fromEntries(Object.entries(all).slice(-199)), [k]: { at: Date.now(), ...v } }));
let chain = Promise.resolve();
/** Searches OceanofPDF in a hidden browser (no page, no import) — one at a time, once a day per title. */
let waiting = 0;
export function quietSearch(query) {
  // Typing on Discover: only the term you stop on (a second and a half later) is searched.
  clearTimeout(waiting);
  waiting = setTimeout(() => runQuiet(query), 1500);
}
/** A hidden search now (Discover's button); the site's page only if its check needs you. */
export const quietSearchNow = (query) => runQuiet(query, true);
/** Another hidden search, queued after the current one (once a day, like the first). */
export const quietSearchAlso = (query) => runQuiet(query);
function runQuiet(query, now) {
  const q = String(query || '').trim();
  const k = q.toLowerCase();
  if (!CAN_OCEAN_PDF || q.length < 2) return chain;
  const prev = oceanSearched.get()[k];
  // Found (or asked for the check): a day. Didn't answer: an hour.
  if (!now && prev && Date.now() - prev.at < (prev.ok || prev.check ? DAY : DAY / 24)) return chain;
  chain = chain.then(async () => {
    if (!now && oceanSearched.get()[k] && Date.now() - oceanSearched.get()[k].at < DAY / 24) return;
    oceanQuiet.set({ q: k });
    try {
      const r = await OceanPDF.quietSearch({ query: q });
      const items = cleanHits(r?.items);
      oceanHits.set({ query: q, items, at: Date.now() });
      remember(items);
      mark(k, { ok: true });
    } catch (e) {
      const code = e?.code || e?.message || '';
      if (code !== 'busy') mark(k, { check: code === 'check' });
      if (now && code === 'check') searchOcean(q).catch(() => {});
    } finally {
      oceanQuiet.set({ q: '' });
    }
  });
  return chain;
}

/** The book being got with no window: { key, stage: pressing|code|getting|failed, text, imgs, wrong, note }. */
export const oceanStep = persisted('oceanStep', { key: '' });
oceanStep.set({ key: '' });
export function startOceanBook(item, format, mode = 'read') {
  const key = oceanKey(item, format);
  oceanStep.set({ key, stage: 'pressing', mode, seen: Date.now() });
  return OceanPDF.startBook({ url: item.url, title: item.title || '', format: format.toLowerCase(), key, mode }).catch((e) => {
    oceanStep.set({ key: '' });
    throw e;
  });
}
export const submitOceanCode = (code) => OceanPDF.submitCode({ code: String(code || '').trim() });
export function cancelOceanBook() {
  oceanStep.set({ key: '' });
  return OceanPDF.cancelBook().catch(() => {});
}

let listening = false;
export function listenOcean(onImported, onFile) {
  if (!CAN_OCEAN_PDF || listening) return;
  listening = true;
  // Retained by the plugin until a listener is here, so an import made while the app's page was
  // reloading still arrives.
  OceanPDF.addListener('results', (e) => {
    const items = cleanHits(e?.items);
    oceanHits.set({ query: String(e?.query || ''), items, at: Date.now() });
    remember(items);
    if (e?.query) mark(String(e.query).toLowerCase(), { ok: true });
    oceanBusy.set({ query: '' });
    onImported?.(items.length);
  }).catch(() => {});
  OceanPDF.addListener('cancelled', () => oceanBusy.set({ query: '' })).catch(() => {});
  OceanPDF.addListener('step', (e) => {
    const cur = oceanStep.get();
    if (!e?.key || e.key !== cur.key) return; // a run you cancelled, or another row's
    if (e.stage === 'done') return oceanStep.set({ key: '' });
    if (e.stage === 'code-not-sent') return oceanStep.set({ ...cur, note: e.note === 'wait' ? 'wait' : 'none' });
    if (e.stage === 'code') return oceanStep.set({ seen: Date.now(), mode: cur.mode, key: e.key, stage: 'code', text: String(e.text || ''), imgs: Array.isArray(e.imgs) ? e.imgs.slice(0, 3) : [], wrong: !!e.wrong, ready: e.ready !== false });
    // `since`: when this stage began (the "still here" steps every 5 s don't move it).
    const since = cur.stage === e.stage && cur.since ? cur.since : Date.now();
    oceanStep.set({ mode: cur.mode, key: e.key, stage: e.stage, why: e.why || '', page: String(e.page || ''), at: String(e.at || ''), seen: Date.now(), since });
  }).catch(() => {});
  // A book file the browser got (you started the download on the site).
  OceanPDF.addListener('file', (e) => onFile?.(e)).catch(() => {});
}

export async function searchOcean(query) {
  oceanBusy.set({ query });
  try {
    await OceanPDF.search({ query });
  } catch (e) {
    oceanBusy.set({ query: '' });
    throw e;
  }
}

/** A downloaded file as a book for the reader (kept with your ebooks like any other). */
export function oceanFileBook(e, directReaderBook) {
  const format = /^(EPUB|PDF)$/.test(e?.format) ? e.format : '';
  if (!format || !e?.path) return null;
  const link = Capacitor.convertFileSrc(String(e.path).startsWith('file:') ? e.path : 'file://' + e.path);
  const title = oceanTitle(e.title) || String(e.name || 'Book').replace(/\.(epub|pdf)$/i, '').replace(/_/g, ' ');
  const file = { name: String(e.name || `book.${format.toLowerCase()}`), format, size: Number(e.size) || 0, resolve: async () => link };
  return directReaderBook({ link, title, format }, file, { title, author: '' });
}

/** Each result's formats as separate rows (EPUB first); both when the title doesn't say. */
export const oceanFormatsOf = (item) => (item?.formats?.length ? ['EPUB', 'PDF'].filter((f) => item.formats.includes(f)) : ['EPUB', 'PDF']);
/** Books got from OceanofPDF: `${url}#${format}` -> the reader book (opens straight from then on). */
export const oceanSaved = persisted('oceanSaved', {});
export const oceanKey = (item, format) => `${item.url}#${String(format || '').toUpperCase()}`;

/** The book page in the app's browser; with a format, its button is pressed for you (then the site's check). */
export const openOceanBook = (item, { format, mode } = {}) =>
  OceanPDF.openBook({ url: item.url, title: item.title || 'OceanofPDF', ...(format ? { format: format.toLowerCase(), key: oceanKey(item, format), mode: mode || 'read' } : {}) });
