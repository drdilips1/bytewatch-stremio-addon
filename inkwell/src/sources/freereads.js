// "Free to read" (a book's Sources, Ebook): the same book as a free EPUB / PDF file, found by title
// and author, only exact matches. Two places:
//   ia — Internet Archive's public (not lending-only) books, found through Open Library's search;
//        the files are on archive.org.
//   bsee — BookSee's catalogue: a search, then each match's page for its download link and format
//        (only EPUB / PDF are kept: the app's reader opens those).
// Results are shaped like a source's ebook results (link + format), so the ordinary source rows
// give them Read and Save.
import { getJson, getText } from '../lib/http.js';
import { mainTitle, surname, matches } from '../lib/match.js';

export const NAMES = { ia: 'Internet Archive', bsee: 'BookSee' };
const squash = (s) => String(s || '').replace(/\s+/g, ' ').trim();
const fileName = (t, f) => `${squash(t).replace(/[\\/:*?"<>|]+/g, ' ').slice(0, 90) || 'Book'}.${f.toLowerCase()}`;

/** The same book: the main title both ways, and the author's surname when both have one. */
export function sameBook(hit, title, author) {
  const t = mainTitle(title);
  if (!t || !matches(t, hit.title) || !matches(mainTitle(hit.title), t)) return false;
  const s = surname(author || '');
  return !s || !hit.author || matches(s, hit.author);
}

const row = (src, { title, author, link, format, size, id }) => ({
  key: `${src}:${id}:${format}`,
  addon: NAMES[src],
  contentType: 'ebook',
  title,
  author: author || '',
  narrator: '',
  magnet: '',
  hash: '',
  size: size || 0,
  seeders: null,
  format,
  language: '',
  date: '',
  cache: { any: false }, // not a torrent: nothing in TorBox / Real-Debrid
  score: 1,
  link,
  name: fileName(title, format),
  free: true,
});

// ---- Internet Archive (through Open Library) ------------------------------------------------

/** An archive.org item's files → its open EPUB and PDF (not the lending-only "_lcp" copies). */
export function iaFiles(meta) {
  if (!meta || meta.is_dark || meta.metadata?.['access-restricted-item'] === 'true') return [];
  const files = meta.files || [];
  const pick = (fmt, test) => files.filter((f) => test(f) && !/_lcp\.|_encrypted|\bLCP\b/i.test(`${f.name} ${f.format}`)).sort((a, b) => Number(a.size || 0) - Number(b.size || 0))[0];
  const epub = pick('EPUB', (f) => /\.epub$/i.test(f.name));
  const pdf = pick('PDF', (f) => /\.pdf$/i.test(f.name) && !/_bw\.pdf$/i.test(f.name));
  // A scan's PDF can be hundreds of MB: left out when there's an EPUB anyway.
  const hugePdf = pdf && Number(pdf.size || 0) > 100 * 1048576;
  return [
    ['EPUB', epub],
    ['PDF', hugePdf && epub ? null : pdf],
  ].filter(([, f]) => f);
}

export async function iaSearch(title, author) {
  const t = mainTitle(title);
  if (!t) return [];
  const p = new URLSearchParams({ title: t, fields: 'key,title,author_name,ia,ebook_access', limit: '10' });
  const s = surname(author || '');
  if (s) p.set('author', s);
  const d = await getJson(`https://openlibrary.org/search.json?${p}`, { timeout: 15000 });
  const docs = (d?.docs || []).filter((x) => x.ebook_access === 'public' && x.ia?.length).map((x) => ({ ...x, author: (x.author_name || [])[0] || '' })).filter((x) => sameBook(x, title, author));
  const out = [];
  for (const doc of docs.slice(0, 2)) {
    for (const id of doc.ia.slice(0, 3)) {
      const meta = await getJson(`https://archive.org/metadata/${encodeURIComponent(id)}`, { timeout: 15000 }).catch(() => null);
      const found = iaFiles(meta);
      if (!found.length) continue;
      for (const [format, f] of found) out.push(row('ia', { id, title: doc.title, author: doc.author, format, size: Number(f.size) || 0, link: `https://archive.org/download/${encodeURIComponent(id)}/${encodeURIComponent(f.name)}` }));
      break; // one copy per book
    }
    if (out.length) break;
  }
  return out;
}

// ---- BookSee ---------------------------------------------------------------------------------

const BS = 'https://en.booksee.org';
const parse = (html) => new DOMParser().parseFromString(html, 'text/html');

/** BookSee's search page → [{ id, title, author }]. */
export function bookseeList(html) {
  const doc = parse(html);
  const out = [];
  for (const box of doc.querySelectorAll('.resItemBox')) {
    const a = box.querySelector('a[href*="book/"]');
    const id = /book\/(\d+)/.exec(a?.getAttribute('href') || '')?.[1];
    const title = squash(a?.textContent);
    if (!id || !title || out.some((x) => x.id === id)) continue;
    out.push({ id, title, author: squash(box.querySelector('[itemprop="author"]')?.textContent) });
  }
  return out;
}

/** A BookSee book page → { link, format, size } (its download button and "(epub, 543 Kb)"). */
export function bookseeFile(html) {
  const doc = parse(html);
  const a = [...doc.querySelectorAll('a[href*="/dl/"]')].find((x) => /download/i.test(x.textContent || ''));
  if (!a) return null;
  const href = a.getAttribute('href') || '';
  const link = href.startsWith('//') ? 'https:' + href : href.startsWith('/') ? 'https://booksee.org' + href : href;
  const m = /\(\s*([a-z0-9]{2,5})\s*,\s*([\d.,]+)\s*(Kb|Mb|Gb|b)\s*\)/i.exec(a.closest('div')?.textContent || doc.body.textContent || '');
  if (!m) return null;
  const n = parseFloat(m[2].replace(',', '.'));
  const mult = { b: 1, kb: 1024, mb: 1048576, gb: 1073741824 }[m[3].toLowerCase()];
  return { link, format: m[1].toUpperCase(), size: Math.round(n * mult) };
}

export async function bookseeSearch(title, author) {
  const t = mainTitle(title);
  if (!t) return [];
  const q = [t, surname(author || '')].filter(Boolean).join(' ');
  const hits = bookseeList(await getText(`${BS}/s/?q=${encodeURIComponent(q)}`, { timeout: 20000 })).filter((h) => sameBook(h, title, author));
  const out = [];
  for (const h of hits.slice(0, 4)) {
    const f = bookseeFile(await getText(`${BS}/book/${h.id}`, { timeout: 20000 }).catch(() => ''));
    if (f && /^(EPUB|PDF)$/.test(f.format) && !out.some((x) => x.format === f.format)) out.push(row('bsee', { id: h.id, title: h.title, author: h.author, ...f }));
    if (out.length >= 2) break;
  }
  return out;
}

export const FREE_READS = { ia: iaSearch, bsee: bookseeSearch };
