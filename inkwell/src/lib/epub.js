// EPUB → reader HTML: unzip in the app, follow the spine (reading order) and
// turn the chapters into one sanitized document with inline images, in the
// same { html, headings } shape the reader uses for Gutenberg books.
import { sharedOk, writeToDownloads, folderFor, fileName, mimeOf, fileUrl, removeFile } from './sharedfiles.js';
import { Capacitor, registerPlugin } from '@capacitor/core';
import { openZip } from './zipblob.js';
import { isbnsIn, ebookFits } from './ebookcheck.js';
import { isFanfic } from './fanfic.js';
import { details as cloudDetails } from '../sources/debrid.js';
import { getBytes, reportBytes } from './http.js';
import { persisted, summarize, progress } from './store.js';
import { textBlocks, speakable } from './tts.js';
import { downloadLink as annasLink } from '../sources/annas.js';
import { libgenById, workerFileId } from './libgendirect.js';

const IMG_TYPES = { jpg: 'image/jpeg', jpeg: 'image/jpeg', png: 'image/png', gif: 'image/gif', webp: 'image/webp', svg: 'image/svg+xml' };

// Resolve "../Images/a.jpg" against "OEBPS/Text/ch1.xhtml".
function join(base, rel) {
  const parts = base.split('/').slice(0, -1);
  for (const seg of decodeURIComponent(rel.split('#')[0]).split('/')) {
    if (seg === '..') parts.pop();
    else if (seg && seg !== '.') parts.push(seg);
  }
  return parts.join('/');
}

const parseXml = (text) => new DOMParser().parseFromString(text, 'application/xml');

/** Share of an element's text that is link text (contents pages are nearly all links). */
export function linkDense(el) {
  const all = el.textContent.replace(/\s+/g, '').length;
  if (!all) return false;
  const links = [...el.querySelectorAll('a')];
  const inLinks = links.reduce((a, l) => a + l.textContent.replace(/\s+/g, '').length, 0);
  return (el.tagName === 'A' ? 1 : inLinks / all) >= 0.7;
}

const SKIP_TYPES = { toc: 'contents', index: 'index', 'copyright-page': 'copyright', cover: 'cover', landmarks: 'contents', loi: 'contents', lot: 'contents' };
const SKIP_TITLE = /^\s*(table of contents|contents|index|copyright|list of (illustrations|figures|tables|maps))\s*$/i;

// ---- where the actual book starts ------------------------------------------------
const START_HEADING = /^\s*(chapter|part|book)\s+(1|one|i)\b|^\s*(prologue|chapter\s*1)\b|^\s*(1|i|one)\s*$/i;
const plain = (html) => html.replace(/<(script|style)[\s\S]*?<\/\1>/gi, ' ').replace(/<[^>]+>/g, ' ').replace(/&[a-z#0-9]+;/gi, ' ').replace(/\s+/g, ' ').trim();

/**
 * Index (in reading order) of the first page of the book proper. Uses the book's
 * own marker when it has one (EPUB 3 "bodymatter" landmark, EPUB 2 guide "text"),
 * otherwise the first page headed Chapter 1 / Part One / Prologue, otherwise the
 * first long page of text. 0 when unsure — nothing is skipped then.
 */
function findBodyStart(order, manifest, guide, files, opfPath, text) {
  const indexOf = (href) => order.findIndex((m) => m.href === href.split('#')[0]);
  // Front matter is rarely more than a dozen pages (or 40% of a short book).
  const maxFront = Math.min(order.length - 1, Math.max(12, Math.floor(order.length * 0.4)));
  const sane = (i) => i > 0 && i <= maxFront;
  // EPUB 3 landmarks in the navigation document
  const nav = Object.values(manifest).find((m) => /\bnav\b/.test(m.props));
  if (nav && files[nav.href]) {
    const doc = new DOMParser().parseFromString(text(nav.href), 'application/xhtml+xml');
    for (const a of doc.querySelectorAll('a')) {
      const types = `${a.getAttribute('epub:type') || ''} ${a.closest('li')?.getAttribute('epub:type') || ''}`;
      if (/\bbodymatter\b/.test(types)) {
        const i = indexOf(join(nav.href, a.getAttribute('href') || ''));
        if (sane(i)) return i;
      }
    }
  }
  // EPUB 2 guide
  for (const [href, type] of Object.entries(guide)) {
    if (type === 'text' || type === 'start') {
      const i = indexOf(href);
      if (sane(i)) return i;
    }
  }
  // Heading that says Chapter 1 / Part One / Prologue
  const limit = maxFront + 1;
  for (let i = 0; i < limit; i++) {
    const raw = text(order[i].href);
    const h = /<h[1-3][^>]*>([\s\S]*?)<\/h[1-3]>/i.exec(raw);
    const title = /<title[^>]*>([\s\S]*?)<\/title>/i.exec(raw);
    if ((h && START_HEADING.test(plain(h[1]))) || (title && START_HEADING.test(plain(title[1])))) return sane(i) ? i : 0;
  }
  // First long page of text (title, copyright, dedication pages are short)
  for (let i = 0; i < limit; i++) {
    const t = plain(text(order[i].href));
    if (t.length > 2500 && !/copyright|all rights reserved|isbn/i.test(t.slice(0, 600))) return sane(i) ? i : 0;
  }
  return 0;
}

const BACK_TITLE = /^\s*(also by|by the same author|praise for|about the publisher|other (books|titles) by|more from|newsletter|discover more)\b/i;
/** Publisher pages at the back ("Also by…", "Praise for…"): left out of Listen too. */
function backMatter(body, docTitle) {
  const heading = body.querySelector('h1,h2,h3')?.textContent || docTitle || '';
  return BACK_TITLE.test(heading) ? 'back' : '';
}

/** Is this chapter file front/back matter to leave out of Listen and Read aloud? */
function skipKind(body, m, guideType, docTitle) {
  if (/\bnav\b/.test(m.props)) return 'contents';
  if (guideType && SKIP_TYPES[guideType]) return SKIP_TYPES[guideType];
  const top = [body, ...body.children, ...[...body.children].flatMap((c) => [...c.children])];
  for (const el of top) {
    const t = (el.getAttribute('epub:type') || '').toLowerCase();
    for (const k of t.split(/\s+/)) if (SKIP_TYPES[k]) return SKIP_TYPES[k];
  }
  const heading = body.querySelector('h1,h2,h3')?.textContent || docTitle || '';
  if (SKIP_TITLE.test(heading)) return /index/i.test(heading) ? 'index' : /copyright/i.test(heading) ? 'copyright' : 'contents';
  const links = body.querySelectorAll('a').length;
  if (links >= 5 && linkDense(body)) return 'contents';
  return '';
}

// Presentational attributes that squeeze or shift the text in the reader.
const DROP_ATTRS = /^(on|style$|class$|epub:|xmlns|width$|height$|align$|valign$|border$|cellpadding$|cellspacing$|bgcolor$|color$|face$|size$|dir$|xml:)/;
const nextFrame = () => new Promise((r) => setTimeout(r, 0));

// Chapters' text (unpacked) above this would not fit in the reader on a phone: a clear message
// instead of a crash. Pictures don't count — they're only unpacked when you scroll to them.
const TEXT_LIMIT = 150 * 2 ** 20;
const tooBig = (mb) => Object.assign(new Error(`This book is too big for the app's reader (${mb} MB of text) — open it in another app from the book's ⋯ menu`), { tooBig: true });

/** Big pictures (textbook figures, scans) made phone-sized: wider than 1600 px or over 600 KB. */
async function shrink(bytes, type) {
  const blob = new Blob([bytes], { type });
  if (bytes.length < 600000 || /svg|gif/.test(type) || typeof createImageBitmap !== 'function') return blob;
  try {
    const bmp = await createImageBitmap(blob);
    const k = Math.min(1, 1600 / bmp.width);
    const c = document.createElement('canvas');
    c.width = Math.round(bmp.width * k);
    c.height = Math.round(bmp.height * k);
    c.getContext('2d').drawImage(bmp, 0, 0, c.width, c.height);
    bmp.close?.();
    const out = await new Promise((r) => c.toBlob(r, 'image/jpeg', 0.85));
    return out && out.size < blob.size ? out : blob;
  } catch {
    return blob;
  }
}

/**
 * The book's pictures are unpacked only when they come near the screen (a 500 MB textbook is
 * mostly pictures). Call with the reader's text element after showing doc.html; returns a stop.
 */
export function fillImages(root, doc) {
  const imgs = root && doc?.image ? root.querySelectorAll('img[data-iw-img]') : [];
  if (!imgs.length) return () => {};
  let io = null;
  const load = (img) => {
    io?.unobserve(img);
    const path = img.getAttribute('data-iw-img');
    img.removeAttribute('data-iw-img');
    doc.image(path).then((u) => (u ? (img.src = u) : img.remove())).catch(() => img.remove());
  };
  if (typeof IntersectionObserver === 'undefined') {
    imgs.forEach(load);
    return () => {};
  }
  io = new IntersectionObserver((es) => es.forEach((e) => e.isIntersecting && load(e.target)), { rootMargin: '2000px' });
  imgs.forEach((i) => io.observe(i));
  return () => io.disconnect();
}

/** The cover picture inside an EPUB (a Blob, or Uint8Array) as a Uint8Array, or null. Reads only the files it needs. */
export async function epubCover(data) {
  let zip;
  try {
    zip = await openZip(data instanceof Blob ? data : new Blob([data]));
  } catch {
    return null;
  }
  const text = (p) => (zip.has(p) ? zip.text(p) : '');
  const opfPath = parseXml(await text('META-INF/container.xml')).querySelector('rootfile')?.getAttribute('full-path') || zip.names.find((f) => f.endsWith('.opf'));
  let href = '';
  if (opfPath && zip.has(opfPath)) {
    const opf = parseXml(await text(opfPath));
    const items = [...opf.querySelectorAll('manifest > item')];
    const img = (it) => /^image\//.test(it.getAttribute('media-type') || '');
    const id = opf.querySelector('meta[name="cover"]')?.getAttribute('content');
    const it =
      items.find((x) => /(^|\s)cover-image(\s|$)/.test(x.getAttribute('properties') || '')) ||
      (id && items.find((x) => x.getAttribute('id') === id && img(x))) ||
      items.find((x) => img(x) && /cover/i.test(`${x.getAttribute('id')} ${x.getAttribute('href')}`));
    if (it) href = join(opfPath, it.getAttribute('href') || '');
  }
  const name = zip.has(href) ? href : zip.names.find((n) => /cover[^/]*\.(jpe?g|png|gif|webp)$/i.test(n));
  return name ? zip.read(name).catch(() => null) : null;
}

/**
 * Returns { html, headings, title, author, urls, image }. `data` is the EPUB file (a Blob, or
 * Uint8Array). The ZIP is read lazily: only the book's own files and chapters, one at a time;
 * pictures later, on demand (fillImages). Works in small steps so a big book never freezes the app.
 */
export async function epubToHtml(data) {
  const zip = await openZip(data instanceof Blob ? data : new Blob([data]));
  const files = Object.fromEntries(zip.names.map((n) => [n, 1]));
  const texts = new Map(); // the few files read up front (container, OPF, contents, first pages)
  const text = (path) => texts.get(path) || '';
  const preload = async (path) => path && files[path] && !texts.has(path) && texts.set(path, await zip.text(path));
  await preload('META-INF/container.xml');
  const container = parseXml(text('META-INF/container.xml'));
  const opfPath = container.querySelector('rootfile')?.getAttribute('full-path') || zip.names.find((f) => f.endsWith('.opf'));
  await preload(opfPath);
  await preload('META-INF/encryption.xml');
  if (!opfPath || !files[opfPath]) throw new Error("This EPUB has no table of contents (OPF) — it can't be read in the app");
  if (files['META-INF/encryption.xml'] && /EncryptedData/.test(text('META-INF/encryption.xml')) && !/font/i.test(text('META-INF/encryption.xml')))
    throw new Error('This EPUB is DRM-protected, so it can only be opened in the store app it came from');
  const opf = parseXml(text(opfPath));
  const manifest = {};
  opf.querySelectorAll('manifest > item').forEach((it) => (manifest[it.getAttribute('id')] = { href: join(opfPath, it.getAttribute('href') || ''), type: it.getAttribute('media-type') || '', props: it.getAttribute('properties') || '' }));
  // EPUB 2 "guide": which files are the contents, index, copyright page…
  const guide = {};
  opf.querySelectorAll('guide > reference').forEach((r) => (guide[join(opfPath, (r.getAttribute('href') || '').split('#')[0])] = (r.getAttribute('type') || '').toLowerCase()));
  const order = [...opf.querySelectorAll('spine > itemref')].map((r) => manifest[r.getAttribute('idref')]).filter((m) => m && /html/.test(m.type) && files[m.href]);
  if (!order.length) throw new Error('This EPUB has no readable chapters');
  const textSize = order.reduce((n, m) => n + zip.size(m.href), 0);
  if (textSize > TEXT_LIMIT) throw tooBig(Math.round(textSize / 2 ** 20));
  // findBodyStart looks at the contents page and the first pages only.
  await preload(Object.values(manifest).find((m) => /\bnav\b/.test(m.props))?.href);
  for (const m of order.slice(0, Math.max(13, Math.floor(order.length * 0.4) + 1))) await preload(m.href);
  // Where the book itself starts (Chapter 1 / Prologue…): pages before it are front matter.
  const bodyStart = findBodyStart(order, manifest, guide, files, opfPath, text);

  const urls = []; // blob URLs made so far (freed with the book)
  const made = new Map(); // image path -> promise of its blob URL
  const image = (path) => {
    if (!files[path]) return Promise.resolve('');
    if (!made.has(path))
      made.set(
        path,
        zip
          .read(path)
          .then((b) => shrink(b, IMG_TYPES[path.split('.').pop().toLowerCase()] || 'image/*'))
          .then((blob) => {
            const u = URL.createObjectURL(blob);
            urls.push(u);
            return u;
          })
      );
    return made.get(path);
  };

  const out = document.createElement('div');
  const paras = [];
  for (let ci = 0; ci < order.length; ci++) {
    const m = order[ci];
    if (ci % 4 === 3) await nextFrame(); // let the app breathe between chapters
    const raw = texts.get(m.href) ?? (await zip.text(m.href));
    texts.delete(m.href);
    let doc = new DOMParser().parseFromString(raw, 'application/xhtml+xml');
    if (doc.querySelector('parsererror') || !doc.body) doc = new DOMParser().parseFromString(raw, 'text/html');
    const body = doc.body || doc.documentElement;
    body.querySelectorAll('script,style,link,meta,iframe,object,embed,form').forEach((n) => n.remove());
    const skip = skipKind(body, m, guide[m.href], doc.title) || (ci < bodyStart ? 'front' : '') || backMatter(body, doc.title);
    body.querySelectorAll('*').forEach((el) => {
      const tag = el.tagName.toLowerCase();
      if (tag === 'img' || tag === 'image') {
        const src = el.getAttribute('src') || el.getAttribute('href') || el.getAttribute('xlink:href') || '';
        const img = document.createElement('img');
        const path = src && !/^[a-z]+:/i.test(src) ? join(m.href, src) : '';
        if (!files[path]) return el.remove();
        img.setAttribute('data-iw-img', path); // unpacked when it nears the screen (fillImages)
        img.alt = el.getAttribute('alt') || '';
        el.replaceWith(img);
        return;
      }
      if (tag === 'font' || tag === 'center' || tag === 'big' || tag === 'small') {
        el.replaceWith(...el.childNodes); // keep the text, drop the old formatting tag
        return;
      }
      // Footnotes (Ink & Echo's pop-ups): a link's own kind ("noteref") is read before the epub:
      // attributes go; every id is kept as "file#id" so a link anywhere in the book finds it.
      const kind = tag === 'a' ? `${el.getAttribute('epub:type') || ''} ${el.getAttribute('role') || ''}` : '';
      if (el.id) el.setAttribute('data-iw-id', `${m.href}#${el.id}`);
      for (const a of [...el.attributes]) {
        const n = a.name.toLowerCase();
        if (DROP_ATTRS.test(n)) el.removeAttribute(a.name);
        if ((n === 'href' || n === 'src') && /^\s*javascript:/i.test(a.value)) el.removeAttribute(a.name);
      }
      if (tag === 'a') {
        const href = el.getAttribute('href') || '';
        if (/^https?:/i.test(href)) el.setAttribute('target', '_blank');
        else {
          el.removeAttribute('href'); // internal links: the reader scrolls instead
          const frag = href.includes('#') ? href.slice(href.indexOf('#') + 1) : '';
          if (frag && !/^[a-z]+:/i.test(href)) {
            el.setAttribute('data-iw-href', `${href.startsWith('#') ? m.href : join(m.href, href)}#${decodeURIComponent(frag)}`);
            const short = el.textContent.trim().length <= 4 || !!el.closest('sup') || !!el.querySelector('sup');
            if (/noteref|doc-noteref/i.test(kind) || short) el.setAttribute('data-iw-note', '1');
          }
        }
      }
    });
    // svg wrappers left empty after image replacement
    body.querySelectorAll('svg').forEach((s) => !s.querySelector('img') && !s.textContent.trim() && s.remove());
    const section = document.createElement('section');
    section.className = 'chapter';
    section.id = 'iw-c-' + ci;
    if (skip) section.dataset.skip = skip;
    section.innerHTML = body.innerHTML;
    // Paragraphs for Listen, worked out here chapter by chapter (not all at once later).
    for (const el of textBlocks(section)) paras.push({ heading: /^H[1-4]$/.test(el.tagName), text: speakable(el.textContent), skip: !!skip || linkDense(el) });
    out.appendChild(section);
  }
  // Every chapter file may use the same ids ("chapter-title"): headings get their own, so Contents
  // doesn't send every tap to the first chapter (1 Dec).
  const ids = new Set();
  const headings = [...out.querySelectorAll('h1,h2,h3')]
    .map((h, i) => {
      if (!h.id || ids.has(h.id)) h.id = 'iw-h-' + i;
      ids.add(h.id);
      return { id: h.id, text: h.textContent.replace(/\s+/g, ' ').trim(), level: +h.tagName[1] };
    })
    .filter((h) => h.text && h.text.length < 120);
  const meta = (sel) => opf.getElementsByTagName(sel)[0]?.textContent?.trim() || '';
  const all = (sel) => [...opf.getElementsByTagName(sel)].map((e) => e.textContent || '').join(' ');
  return { html: out.innerHTML, headings, paras, title: meta('dc:title'), author: meta('dc:creator'), creators: [...opf.getElementsByTagName('dc:creator')].map((e) => (e.textContent || '').trim()).join(' ; '), isbns: isbnsIn(all('dc:identifier')), urls, image, fanfic: isFanfic(`${all('dc:publisher')} ${all('dc:source')} ${all('dc:subject')} ${all('dc:identifier')}`) };
}

// ---- ebooks in your TorBox / Real-Debrid -------------------------------------

/** Reader UIDs for cloud ebooks look like "tb:t:123#ebook" (kept apart from the item's audio progress). */
// Every cloud an ebook can come from: TorBox, Real-Debrid, AllDebrid, Premiumize, Debrid-Link,
// Easynews, source links, phone files, Audiobookshelf. One missing here opened as a blank page at 0%
// (a Premiumize EPUB went to the Project Gutenberg loader).
// Books from an OPDS catalog are downloaded the same way (from their file link, with the
// catalog's sign-in); they weren't counted here, so the reader opened them as a Gutenberg text
// and showed a blank page (29 Nov).
export const isCloudEbook = (book) => (/^(tb|rd|ad|pm|dl|en|src|loc|abs|wd|dbx):/.test(book?.uid || '') && book.uid.endsWith('#ebook')) || (/^opds:/.test(book?.uid || '') && !!book.ebookUrl);

// ---- direct ebook links from source addons (e.g. Bookracy) -------------------

const EBOOK_FORMATS = /^(epub|pdf|mobi|azw3?|fb2|djvu|cbz|cbr|txt)$/i;
const EBOOK_EXT = /\.(epub|pdf|mobi|azw3?|fb2|djvu|cbz|cbr|txt)(?:$|[?#&])/i;

// Short stable id for a link, so reading progress survives app restarts.
function hashStr(s) {
  let h = 5381;
  for (let i = 0; i < s.length; i++) h = ((h << 5) + h + s.charCodeAt(i)) | 0;
  return (h >>> 0).toString(36);
}

const safeDecode = (s) => {
  try {
    return decodeURIComponent(s);
  } catch {
    return s;
  }
};

/** The ebook file behind a source result's direct link, or null when it isn't an ebook. */
export function directEbookFile(r) {
  // Bookshare: the link is the book's page (you download it there, signed in) — not a file.
  if (r?.bookshare) return null;
  // A forum post's file-host links (Book Hunt's Mobilism results): the link is the post, not the
  // file — the book comes through TorBox / Real-Debrid, never opened straight in the reader.
  if (r?.downloads?.length) return null;
  // Anna's Archive: your membership's fast link, or the free copy (LibGen / slow server).
  if (r?.aaMd5) {
    if (!EBOOK_FORMATS.test(String(r.format || ''))) return null;
    const fmt = String(r.format).toUpperCase();
    return { name: `${String(r.title || 'Book').replace(/[\\/:*?"<>|]+/g, ' ').trim().slice(0, 90)}.${fmt.toLowerCase()}`, format: fmt, size: r.size || 0, resolve: () => annasLink(r.aaMd5) };
  }
  const link = r?.link || '';
  if (!/^https?:/i.test(link)) return null;
  const given = String(r.format || '').trim();
  const fmt = (EBOOK_FORMATS.test(given) ? given : EBOOK_EXT.exec(safeDecode(link))?.[1] || '').toUpperCase();
  if (!fmt) return null;
  const name = `${String(r.title || 'Book').replace(/[\\/:*?"<>|]+/g, ' ').trim().slice(0, 90)}.${fmt.toLowerCase()}`;
  return { name, format: fmt, size: r.size || 0, resolve: async () => link };
}

/**
 * An ebook's bytes. A LibGen worker link that fails on the worker's side (HTTP 5xx: it couldn't
 * reach LibGen's mirrors) is fetched straight from LibGen in the phone's hidden browser instead.
 */
export async function ebookBytes(url, opts = {}) {
  try {
    return await getBytes(url, opts);
  } catch (e) {
    const id = workerFileId(url);
    if (!id || !/HTTP 5\d\d/.test(e?.message || '')) throw e;
    const direct = await libgenById(id).catch(() => '');
    if (!direct) throw new Error(`LibGen isn't answering right now (${/HTTP \d+/.exec(e.message)?.[0]}) — try again later`);
    return getBytes(direct, opts);
  }
}

/** What an ebook file really is, from its first bytes ('' when it isn't one we know). */
export function sniffFormat(b) {
  const at = (i, text) => [...text].every((c, k) => b[i + k] === c.charCodeAt(0));
  if (at(0, '%PDF')) return 'PDF';
  if (at(0, 'PK')) return new TextDecoder().decode(b.slice(0, 120)).includes('application/epub+zip') ? 'EPUB' : 'ZIP';
  if (at(60, 'BOOKMOBI')) return 'MOBI';
  if (at(0, 'AT&TFORM')) return 'DJVU';
  return '';
}

/** A source result whose file type wasn't given: fetch it and look. The file (with its format), or null. */
export async function probeEbook(r) {
  const bytes = await ebookBytes(r.link);
  const fmt = sniffFormat(bytes);
  if (!fmt || fmt === 'ZIP') return null;
  const name = `${String(r.title || 'Book').replace(/[\\/:*?"<>|]+/g, ' ').replace(/\[[^\]]*\]\s*/g, '').trim().slice(0, 90)}.${fmt.toLowerCase()}`;
  return { name, format: fmt, size: bytes.length, resolve: async () => r.link };
}

/** The book to open in the reader for a source result's direct EPUB link. */
export const directReaderBook = (r, file, book) => ({
  uid: `src:${hashStr(r.link)}#ebook`,
  source: 'src',
  kind: 'text',
  title: book?.title || r.title,
  author: book?.author || r.author || '',
  cover: book?.cover || '',
  ebookName: file.name,
  ebookFormat: file.format,
  ebookUrl: r.link,
  ebookFile: file,
});

/** The book to open in the reader for one ebook file of a cloud item. */
export const cloudReaderBook = (book, file) => ({
  uid: `${book.uid.replace(/#ebook$/, '')}#ebook`,
  source: book.source,
  kind: 'text',
  title: book.title,
  author: book.author,
  cover: book.cover,
  ebookName: file.name,
  ebookFile: file,
  // A plain link (Audiobookshelf): lets the book reopen from Continue after a restart.
  ...(file.url ? { ebookUrl: file.url, ebookFormat: file.format } : {}),
});

// Parsed books kept in memory: only the last two (big books hold a lot of text and images).
const docs = new Map();
function remember(uid, doc) {
  docs.delete(uid);
  docs.set(uid, doc);
  while (docs.size > 2) {
    const [old, d] = docs.entries().next().value;
    docs.delete(old);
    (d.urls || []).forEach((u) => URL.revokeObjectURL(u));
  }
  return doc;
}

// Downloaded EPUBs are kept on the phone (the app's cache storage), so reopening,
// Listen and Read aloud don't download them again and work offline.
const CACHE = 'kathava-ebooks';
const cacheKey = (uid) => `https://kathava.local/ebook/${encodeURIComponent(uid)}`;
export async function cachedBytes(uid) {
  // Kept in Downloads/Audiohub/Ebooks (Android): read from there. Deleted there (in the file
  // manager): forgotten, so it downloads again like any book not kept.
  const kept = savedEbooks.get()[uid];
  if (kept?.fileUri) {
    try {
      const r = await fetch(fileUrl(kept.fileUri));
      if (r.ok) {
        const blob = await r.blob(); // a Blob, not one big array: a 500 MB textbook must not crash the app
        if (blob.size) return blob;
      }
    } catch {}
    savedEbooks.set((all) => {
      const next = { ...all };
      delete next[uid];
      return next;
    });
    return null;
  }
  try {
    const hit = await (await caches.open(CACHE)).match(cacheKey(uid));
    return hit ? await hit.blob() : null;
  } catch {
    return null;
  }
}
/** Ebooks kept on the phone (opened once in the app): readable offline, listed in Library → Ebooks → Downloaded. */
export const savedEbooks = persisted('savedEbooks', {}); // uid -> { book, format, size, at }
// Ebook files that turned out not to open (a broken or mislabelled file): left out of the
// book page's Available row and the ebook look-ups from then on. uid -> when
export const badEbooks = persisted('badEbooks', {});
export const markBadEbook = (uid) => uid && badEbooks.set((all) => ({ ...Object.fromEntries(Object.entries(all).slice(-300)), [uid]: Date.now() }));
export const isBadEbook = (b) => !!(b?.uid && badEbooks.get()[b.uid]);
// Ebooks kept before this list existed: add them (with what the reading history knows).
setTimeout(async () => {
  try {
    if (savedEbooks.get().__checked) return;
    const keys = await (await caches.open(CACHE)).keys();
    const prog = progress.get();
    const found = {};
    for (const req of keys) {
      const uid = decodeURIComponent(req.url.split('/ebook/')[1] || '');
      const book = prog[uid]?.book;
      if (uid && book && !savedEbooks.get()[uid]) found[uid] = { book: { ...book, kind: 'text' }, format: book.ebookFormat || 'EPUB', size: 0, at: prog[uid].updatedAt || Date.now() };
    }
    savedEbooks.set((all) => ({ ...all, ...found, __checked: 1 }));
  } catch {}
}, 6000);
// Once (Android): ebooks kept inside the app before this move out to Downloads/Audiohub/Ebooks —
// one book at a time, a piece at a time, then the inside copy goes.
setTimeout(async () => {
  if (!sharedOk || savedEbooks.get().__moved) return;
  try {
    const cache = await caches.open(CACHE);
    for (const [uid, v] of Object.entries(savedEbooks.get())) {
      if (uid.startsWith('__') || !v || v.fileUri) continue;
      const hit = await cache.match(cacheKey(uid));
      if (!hit) continue;
      const blob = await hit.blob();
      const format = v.format || 'EPUB';
      const folder = folderFor(format);
      const fileUri = await writeToDownloads(blob, { name: fileName(v.book || {}, format), folder, mime: mimeOf(format) });
      savedEbooks.set((all) => (all[uid] ? { ...all, [uid]: { ...all[uid], fileUri, folder, size: blob.size } } : all));
      await cache.delete(cacheKey(uid));
    }
    savedEbooks.set((all) => ({ ...all, __moved: 1 }));
  } catch {
    // Try again next start (no room, or Android said no).
  }
}, 20000);
async function keepBytes(book, bytes, format) {
  // Android: one copy in the phone's storage (Downloads/Audiohub/Ebooks — seen in the file
  // manager, opened by other apps, kept after reinstalling), not inside the app.
  if (sharedOk) {
    try {
      const folder = folderFor(format);
      const fileUri = await writeToDownloads(bytes, { name: fileName(book, format), folder, mime: mimeOf(format) });
      savedEbooks.set((all) => ({ ...all, [book.uid]: { book: { ...summarize(book), kind: 'text' }, format, size: bytes.size ?? bytes.length, at: Date.now(), fileUri, folder } }));
      return;
    } catch {
      // No room in Downloads, or no permission: kept inside the app as before.
    }
  }
  try {
    await (await caches.open(CACHE)).put(cacheKey(book.uid), new Response(bytes, { headers: { 'Content-Type': format === 'PDF' ? 'application/pdf' : 'application/epub+zip' } }));
    savedEbooks.set((all) => ({ ...all, [book.uid]: { book: { ...summarize(book), kind: 'text' }, format, size: bytes.size ?? bytes.length, at: Date.now() } }));
    // Ask Android not to clear the app's stored files when space runs low.
    navigator.storage?.persist?.().catch(() => {});
  } catch {}
}
export async function forgetEbook(uid) {
  docs.delete(uid);
  savedEbooks.set((all) => {
    if (!all[uid]) return all;
    const next = { ...all };
    delete next[uid];
    return next;
  });
  try {
    await (await caches.open(CACHE)).delete(cacheKey(uid));
  } catch {}
}

const loading = new Map(); // uid -> promise, so Read + Listen share one download

/**
 * `forBook`: the audiobook this ebook is for — its own details (OPF title / author / ISBN) must
 * fit it, else it's turned down (an error with `.mismatch`) and not kept on the phone.
 */
export function loadCloudEbook(book, { signal, fresh = false, forBook = null } = {}) {
  const fit = (doc) => (mismatch(doc, forBook), doc);
  if (docs.has(book.uid)) return Promise.resolve(docs.get(book.uid)).then(fit);
  // fresh: a download you asked for — not tied to one already running (that may be stuck).
  if (fresh || !loading.has(book.uid)) {
    const p = loadEbook(book, signal, forBook).finally(() => loading.get(book.uid) === p && loading.delete(book.uid));
    loading.set(book.uid, p);
  }
  return loading.get(book.uid).then(fit);
}

function mismatch(doc, forBook) {
  if (!forBook) return;
  const r = ebookFits(doc, forBook);
  if (!r.ok) throw Object.assign(new Error(r.why), { mismatch: true });
}

// PDFs: pdf.js loads only now (it's big). The bytes stay with the doc for the Pages view.
const isPdf = (bytes) => bytes[0] === 0x25 && bytes[1] === 0x50 && bytes[2] === 0x44 && bytes[3] === 0x46; // %PDF
async function toDoc(data) {
  const blob = data instanceof Blob;
  if (!isPdf(blob ? new Uint8Array(await data.slice(0, 4).arrayBuffer()) : data)) return epubToHtml(data);
  const bytes = blob ? new Uint8Array(await data.arrayBuffer()) : data;
  const { pdfToDoc } = await import('./pdf.js');
  const doc = await pdfToDoc(bytes);
  return { ...doc, bytes };
}

async function loadEbook(book, signal, forBook = null) {
  const saved = await cachedBytes(book.uid);
  if (saved) return remember(book.uid, await toDoc(saved));
  let file = book.ebookFile;
  // Direct links (reopened from Continue): the saved link is all we need.
  if (!file && book.ebookUrl) file = { name: book.ebookName || 'book.epub', format: book.ebookFormat || 'EPUB', resolve: async () => book.ebookUrl };
  // An ebook in your WebDAV / Dropbox folders.
  const drive = book.source === 'wd' || book.source === 'dbx' || book.source === 'smb' ? await import('../sources/clouddrive.js') : null;
  if (!file && drive && book.file) file = { name: book.ebookName, format: book.ebookFormat || 'EPUB', resolve: () => drive.ebookLink(book) };
  if (!file) {
    const d = await cloudDetails({ ...book, uid: book.uid.replace(/#ebook$/, ''), kind: 'text' });
    const list = d.ebooks || [];
    file = list.find((e) => e.name === book.ebookName) || list.find((e) => e.format === 'EPUB') || list[0];
  }
  if (!file) throw new Error('This ebook is no longer in your cloud');
  if (file.format !== 'EPUB' && file.format !== 'PDF') throw new Error(`${file.format} files can't be opened in the reader — use Send to Kindle / Open in another app on the book page`);
  // A book from your OPDS catalog: fetched with that catalog's sign-in (kept on this phone).
  const headers = book.opdsCat ? (await import('./opds.js')).authHeader((await import('../screens/Opds.jsx')).catalogOf(book.opdsCat)) : book.source === 'wd' && drive ? drive.davHeaders(book) : undefined;
  const url = await file.resolve();
  // Straight to a file on the phone (the app's own downloader), then read from there in pieces:
  // a big textbook never passes through the app's memory as one piece.
  const onPhone = book.uid.startsWith('loc:') ? null : await nativeEbook(book, url, file.format, headers, signal);
  const bytes = onPhone ? onPhone.blob : await ebookBytes(url, { signal, headers, blob: true });
  let doc;
  try {
    doc = await toDoc(bytes); // throws before keeping it if it isn't a readable EPUB / PDF
    mismatch(doc, forBook); // another book under this one's name: not kept
    // A source's "ebook" that turns out to be fan fiction (a fan-written EPUB under the real title):
    // not kept, and not offered again for this book.
    if (doc.fanfic && book.uid.startsWith('src:')) {
      markBadEbook(book.uid);
      throw new Error("This file is fan fiction, not the book — it won't be offered again. Try another copy.");
    }
  } catch (e) {
    if (onPhone) removeFile(onPhone.uri).catch(() => {});
    throw e;
  }
  const format = doc.bytes ? 'PDF' : 'EPUB';
  if (onPhone) savedEbooks.set((all) => ({ ...all, [book.uid]: { book: { ...summarize(book), kind: 'text' }, format, size: bytes.size, at: Date.now(), fileUri: onPhone.uri, folder: onPhone.folder } }));
  else if (!book.uid.startsWith('loc:')) keepBytes(book, bytes, format); // phone files are already on the phone
  return remember(book.uid, doc);
}

const Dl = Capacitor.isNativePlatform() && Capacitor.isPluginAvailable('InkwellDownloads') ? registerPlugin('InkwellDownloads') : null;
let ebookJobs = 0;
/** Download an ebook with the phone's own downloader (Android + iPhone): { uri, folder, blob }, or null to fetch it in the app instead. */
async function nativeEbook(book, url, format, headers, signal) {
  if (!Dl || !/^https?:/i.test(url || '')) return null;
  const job = `ebook-${Date.now()}-${ebookJobs++}`;
  const folder = folderFor(format);
  const stop = () => Dl.cancel({ job }).catch(() => {});
  signal?.addEventListener('abort', stop, { once: true });
  const sub = await Dl.addListener('progress', (p) => p.job === job && reportBytes({ url, got: p.received || 0, total: p.total || 0 })).catch(() => null);
  try {
    const r = await Dl.download({ url, headers: headers || {}, name: fileName(book, format === 'PDF' ? 'PDF' : 'EPUB'), folder, target: 'public', job, mime: mimeOf(format) });
    reportBytes({ url, got: r.size || 0, total: r.size || 0, done: true });
    const res = await fetch(fileUrl(r.uri));
    if (!res.ok) throw new Error('read back failed');
    return { uri: r.uri, folder, blob: await res.blob() };
  } catch (e) {
    if (signal?.aborted || e?.message === 'cancelled') throw new Error('stopped');
    reportBytes({ url, got: 0, total: 0, done: true });
    return null; // the in-app download below tries (it also knows LibGen's fallback)
  } finally {
    signal?.removeEventListener('abort', stop);
    sub?.remove?.();
  }
}
