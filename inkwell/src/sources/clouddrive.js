// Cloud storage as a place your books live: WebDAV (Nextcloud, ownCloud, Synology, pCloud, Koofr,
// Box…) and Dropbox. You pick folders; each folder of audio files becomes a book that streams
// from there, EPUB / PDF files open in the reader (user, 30 Nov). Addresses, passwords and the
// Dropbox sign-in stay on this phone (not synced).
import { Capacitor, registerPlugin } from '@capacitor/core';
import { persisted } from '../lib/store.js';
import { parsePropfind, groupBooks, AUDIO_FILE } from '../lib/clouddrive-core.js';

const Web = registerPlugin('InkwellWeb');
const ANDROID = Capacitor.getPlatform() === 'android';

// webdav: { url, user, pass, folders: [url], books, scannedAt }
// dropbox: { key, refresh, access, expires, folders: [path], books, scannedAt }; dropboxPending: { key, verifier }
export const drives = persisted('cloudDrives', { webdav: null, dropbox: null, dropboxPending: null });
// The app's Dropbox app key (public, PKCE — no secret). Settings asks for one until it's set here.
export const DROPBOX_APP_KEY = '';

const b64 = (s) => btoa(unescape(encodeURIComponent(s)));
const basic = (user, pass) => ({ Authorization: 'Basic ' + b64(`${user}:${pass}`) });
export const davHeaders = () => {
  const w = drives.get().webdav;
  return w ? basic(w.user, w.pass) : {};
};
export const webdavConnected = () => !!drives.get().webdav;
export const dropboxConnected = () => !!drives.get().dropbox?.refresh;

// ---- WebDAV ---------------------------------------------------------------------
const PROPS = '<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/></d:prop></d:propfind>';
async function propfind(url, auth) {
  const headers = { ...(auth || davHeaders()), Depth: '1', 'Content-Type': 'application/xml; charset=utf-8' };
  // Android's web requests can't send PROPFIND: the app's own native request does.
  if (ANDROID && Capacitor.isPluginAvailable('InkwellWeb')) return Web.davRequest({ url, method: 'PROPFIND', headers, body: PROPS });
  const res = await fetch(url, { method: 'PROPFIND', headers, body: PROPS });
  return { status: res.status, text: await res.text() };
}
/** A WebDAV folder's contents: [{ url, name, dir, size }]. */
export async function davList(url, auth) {
  const r = await propfind(url, auth);
  if (r.status === 401 || r.status === 403) throw new Error('The server refused the sign-in — check the user name and app password');
  if (r.status === 404) throw new Error('No folder at that address');
  if (r.status >= 400) throw new Error(`The server answered ${r.status} — is this its WebDAV address?`);
  return parsePropfind(r.text, url);
}
export async function connectWebdav({ url, user, pass }) {
  let u = String(url || '').trim();
  if (!/^https?:\/\//i.test(u)) u = 'https://' + u;
  if (!u.endsWith('/')) u += '/';
  await davList(u, basic(user, pass)); // must answer as a WebDAV folder
  drives.set((d) => ({ ...d, webdav: { url: u, user, pass, folders: [], books: [], scannedAt: 0 } }));
}
async function walkDav(root) {
  const files = [];
  const name = (u) => decodeURIComponent(new URL(u).pathname.replace(/\/+$/, '').split('/').pop() || '');
  const queue = [{ url: root, name: name(root), parent: '', parentName: '', depth: 0 }];
  for (let n = 0; queue.length && n < 500; n++) {
    const f = queue.shift();
    for (const e of await davList(f.url)) {
      if (e.dir) {
        if (f.depth < 4) queue.push({ url: e.url, name: e.name, parent: f.url, parentName: f.name, depth: f.depth + 1 });
      } else files.push({ id: e.url, name: e.name, size: e.size, folder: f.url, folderName: f.name, parent: f.parent, parentName: f.parentName });
    }
  }
  return files;
}

// ---- Dropbox --------------------------------------------------------------------
const DBX = 'https://api.dropboxapi.com/2';
const TOKEN = 'https://api.dropboxapi.com/oauth2/token';
const b64url = (bytes) => btoa(String.fromCharCode(...new Uint8Array(bytes))).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
const randomText = (n) => b64url(crypto.getRandomValues(new Uint8Array(n))).slice(0, n);

/** Step 1: the Dropbox sign-in page (it shows a code to paste back — no redirect needed). */
export async function dropboxSignInUrl(key) {
  const k = String(key || DROPBOX_APP_KEY).trim();
  if (!k) throw new Error('Add the Dropbox app key first');
  const verifier = randomText(64);
  const challenge = b64url(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(verifier)));
  drives.set((d) => ({ ...d, dropboxPending: { key: k, verifier } }));
  return `https://www.dropbox.com/oauth2/authorize?${new URLSearchParams({ client_id: k, response_type: 'code', code_challenge: challenge, code_challenge_method: 'S256', token_access_type: 'offline' })}`;
}
async function tokenCall(params) {
  const res = await fetch(TOKEN, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, body: new URLSearchParams(params).toString() });
  const j = await res.json().catch(() => ({}));
  if (!res.ok || !j.access_token) throw new Error(j.error_description || j.error || `Dropbox answered ${res.status}`);
  return j;
}
/** Step 2: the code from the Dropbox page → signed in (kept on this phone). */
export async function dropboxFinish(code) {
  const p = drives.get().dropboxPending;
  if (!p) throw new Error('Start with “Sign in with Dropbox”');
  const j = await tokenCall({ code: String(code || '').trim(), grant_type: 'authorization_code', code_verifier: p.verifier, client_id: p.key });
  drives.set((d) => ({ ...d, dropboxPending: null, dropbox: { key: p.key, refresh: j.refresh_token, access: j.access_token, expires: Date.now() + (j.expires_in || 3600) * 1000 - 60e3, folders: [], books: [], scannedAt: 0 } }));
}
async function dbxToken() {
  const d = drives.get().dropbox;
  if (!d?.refresh) throw new Error('Dropbox isn’t connected');
  if (d.access && Date.now() < d.expires) return d.access;
  const j = await tokenCall({ grant_type: 'refresh_token', refresh_token: d.refresh, client_id: d.key });
  drives.set((x) => ({ ...x, dropbox: { ...x.dropbox, access: j.access_token, expires: Date.now() + (j.expires_in || 3600) * 1000 - 60e3 } }));
  return j.access_token;
}
async function dbx(path, body) {
  const res = await fetch(DBX + path, { method: 'POST', headers: { Authorization: 'Bearer ' + (await dbxToken()), 'Content-Type': 'application/json' }, body: JSON.stringify(body) });
  const j = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(j.error_summary ? `Dropbox: ${j.error_summary}` : `Dropbox answered ${res.status}`);
  return j;
}
const dbxEntry = (e) => ({ id: e.path_lower, path: e.path_display, name: e.name, dir: e['.tag'] === 'folder', size: e.size || 0 });
/** A Dropbox folder's contents ('' = the top). */
export async function dbxList(path = '', recursive = false) {
  let j = await dbx('/files/list_folder', { path: path === '/' ? '' : path, recursive, limit: 2000 });
  const all = [...j.entries];
  for (let n = 0; j.has_more && n < 50; n++) {
    j = await dbx('/files/list_folder/continue', { cursor: j.cursor });
    all.push(...j.entries);
  }
  return all.map(dbxEntry);
}
async function walkDbx(root) {
  const up = (p) => p.replace(/\/[^/]*$/, '');
  const last = (p) => p.split('/').pop() || '';
  return (await dbxList(root, true))
    .filter((e) => !e.dir)
    .map((e) => {
      const folder = up(e.path);
      return { id: e.id, name: e.name, size: e.size, folder: folder.toLowerCase(), folderName: last(folder), parent: up(folder).toLowerCase(), parentName: last(up(folder)) };
    });
}
/** A short-lived link to one Dropbox file (asked for right before it plays or downloads). */
export const dbxLink = async (path) => (await dbx('/files/get_temporary_link', { path })).link;

// ---- both -------------------------------------------------------------------------
const KEY = { wd: 'webdav', dbx: 'dropbox' };
/** Folders you picked → their books, kept until the next scan. */
export async function scan(src, onStatus = () => {}) {
  const cfg = drives.get()[KEY[src]];
  if (!cfg) throw new Error('Not connected');
  if (!cfg.folders.length) throw new Error('Choose the folders with your books first');
  const files = [];
  for (const f of cfg.folders) {
    onStatus(`Looking in ${decodeURIComponent(String(f).replace(/\/+$/, '').split('/').pop() || f)}…`);
    files.push(...(src === 'wd' ? await walkDav(f) : await walkDbx(f)));
  }
  const books = groupBooks(files, src);
  drives.set((d) => ({ ...d, [KEY[src]]: { ...d[KEY[src]], books, scannedAt: Date.now() } }));
  return books;
}
export const setFolders = (src, folders) => drives.set((d) => ({ ...d, [KEY[src]]: { ...d[KEY[src]], folders } }));
export const disconnect = (src) => drives.set((d) => ({ ...d, [KEY[src]]: null }));
export const library = async (src) => drives.get()[KEY[src]]?.books || [];
const allBooks = () => [...(drives.get().webdav?.books || []), ...(drives.get().dropbox?.books || [])];

/** An ebook's file link: WebDAV's address (fetched with your sign-in), Dropbox's short link. */
export const ebookLink = (book) => (book.source === 'wd' ? Promise.resolve(book.file) : dbxLink(book.file));

async function details(book) {
  const b = allBooks().find((x) => x.uid === book.uid) || book;
  if (b.kind === 'text') return { ...book, ...b };
  if (!b.files?.length) throw new Error('This book is no longer in your cloud folders — scan again in Settings → Cloud storage');
  const wd = b.source === 'wd';
  return {
    ...book,
    ...b,
    tracks: b.files.map((f, i) => ({
      title: f.name.replace(AUDIO_FILE, ''),
      index: i,
      size: f.size || 0,
      ext: (AUDIO_FILE.exec(f.name) || [])[1]?.toLowerCase(), // Dropbox's links carry no file type
      ...(wd ? { url: f.id, headers: davHeaders() } : { resolve: () => dbxLink(f.id) }),
    })),
  };
}
const searchIn = (src) => async (q) => {
  const w = String(q || '').toLowerCase().split(/\s+/).filter(Boolean);
  return (await library(src)).filter((b) => w.every((x) => `${b.title} ${b.author}`.toLowerCase().includes(x)));
};
export const webdavSrc = { search: searchIn('wd'), details, connected: webdavConnected };
export const dropboxSrc = { search: searchIn('dbx'), details, connected: dropboxConnected };
