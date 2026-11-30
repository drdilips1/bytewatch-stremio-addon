// Cloud storage as a place your books live: WebDAV (Nextcloud, ownCloud, Synology, pCloud, Koofr,
// Box…) and Dropbox. You pick folders; each folder of audio files becomes a book that streams
// from there, EPUB / PDF files open in the reader (user, 30 Nov). Addresses, passwords and the
// Dropbox sign-in stay on this phone (not synced).
import { Capacitor, registerPlugin } from '@capacitor/core';
import { persisted } from '../lib/store.js';
import { parsePropfind, groupBooks, AUDIO_FILE } from '../lib/clouddrive-core.js';

const Web = registerPlugin('InkwellWeb');
const ANDROID = Capacitor.getPlatform() === 'android';

// webdavs: [{ id, name, url, user, pass, folders: [url], books, scannedAt }] — as many addresses as
//   you like (TorBox, Nextcloud, a NAS…; user, 30 Nov). The old single `webdav` moves in as the first.
// dropbox: { key, refresh, access, expires, folders: [path], books, scannedAt }; dropboxPending: { key, verifier }
export const drives = persisted('cloudDrives', { webdavs: [], dropbox: null, dropboxPending: null });
{
  const d = drives.get();
  if (d.webdav || !Array.isArray(d.webdavs)) {
    const old = d.webdav ? [{ id: 'w1', name: /torbox\.app/i.test(d.webdav.url) ? 'TorBox' : 'WebDAV', ...d.webdav, books: (d.webdav.books || []).map((b) => ({ ...b, server: 'w1' })) }] : [];
    drives.set((x) => ({ ...x, webdavs: [...old, ...(Array.isArray(x.webdavs) ? x.webdavs : [])], webdav: null }));
  }
}
export const webdavs = () => drives.get().webdavs || [];
export const webdavOf = (id) => webdavs().find((w) => w.id === id);
// Quick picks when adding an address: the address filled in where it's always the same.
export const WEBDAV_PRESETS = [
  { name: 'TorBox', url: 'https://webdav.torbox.app/', user: 'Your TorBox e-mail', pass: 'Your TorBox password' },
  { name: 'Nextcloud', url: '', hint: 'https://your-cloud/remote.php/dav/files/USERNAME/', user: 'User name', pass: 'App password' },
  { name: 'Synology', url: '', hint: 'https://your-nas:5006/', user: 'User name', pass: 'Password' },
  { name: 'Other', url: '', hint: 'WebDAV address', user: 'User name', pass: 'Password' },
];
// The app's Dropbox app key (public, PKCE — no secret). Settings asks for one until it's set here.
export const DROPBOX_APP_KEY = '';

const b64 = (s) => btoa(unescape(encodeURIComponent(s)));
const basic = (user, pass) => ({ Authorization: 'Basic ' + b64(`${user}:${pass}`) });
/** The sign-in for a WebDAV book (or address id): its own server's. */
export const davHeaders = (of) => {
  const id = typeof of === 'string' ? of : of?.server;
  const at = typeof of === 'object' && of ? String(of.file || of.files?.[0]?.id || '') : '';
  const w = webdavOf(id) || (at && webdavs().find((x) => at.startsWith(x.url))) || webdavs()[0];
  return w ? basic(w.user, w.pass) : {};
};
export const webdavConnected = () => webdavs().length > 0;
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
/** Add a WebDAV address (checked first). Returns its id. */
export async function connectWebdav({ url, user, pass, name }) {
  let u = String(url || '').trim();
  if (!/^https?:\/\//i.test(u)) u = 'https://' + u;
  if (!u.endsWith('/')) u += '/';
  if (webdavs().some((w) => w.url === u && w.user === user)) throw new Error('That address is already added');
  await davList(u, basic(user, pass)); // must answer as a WebDAV folder
  const id = 'w' + Date.now().toString(36);
  const label = String(name || '').trim() || (/torbox\.app/i.test(u) ? 'TorBox' : new URL(u).hostname.replace(/^www\./, ''));
  drives.set((d) => ({ ...d, webdavs: [...(d.webdavs || []), { id, name: label, url: u, user, pass, folders: [], books: [], scannedAt: 0 }] }));
  return id;
}
export const renameWebdav = (id, name) => drives.set((d) => ({ ...d, webdavs: d.webdavs.map((w) => (w.id === id ? { ...w, name: String(name).trim().slice(0, 40) || w.name } : w)) }));
async function walkDav(root, auth) {
  const files = [];
  const name = (u) => decodeURIComponent(new URL(u).pathname.replace(/\/+$/, '').split('/').pop() || '');
  const queue = [{ url: root, name: name(root), parent: '', parentName: '', depth: 0 }];
  for (let n = 0; queue.length && n < 500; n++) {
    const f = queue.shift();
    for (const e of await davList(f.url, auth)) {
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
// A drive's settings: Dropbox, or one WebDAV address (`id`).
const cfgOf = (src, id) => (src === 'wd' ? webdavOf(id) : drives.get().dropbox);
const update = (src, id, patch) =>
  drives.set((d) => (src === 'wd' ? { ...d, webdavs: d.webdavs.map((w) => (w.id === id ? { ...w, ...patch } : w)) } : { ...d, dropbox: { ...d.dropbox, ...patch } }));
/** Folders you picked → their books, kept until the next scan. */
export async function scan(src, onStatus = () => {}, id) {
  const cfg = cfgOf(src, id);
  if (!cfg) throw new Error('Not connected');
  if (!cfg.folders.length) throw new Error('Choose the folders with your books first');
  const files = [];
  for (const f of cfg.folders) {
    onStatus(`Looking in ${decodeURIComponent(String(f).replace(/\/+$/, '').split('/').pop() || f)}…`);
    files.push(...(src === 'wd' ? await walkDav(f, basic(cfg.user, cfg.pass)) : await walkDbx(f)));
  }
  const books = groupBooks(files, src).map((b) => (src === 'wd' ? { ...b, server: id } : b));
  update(src, id, { books, scannedAt: Date.now() });
  return books;
}
export const setFolders = (src, folders, id) => update(src, id, { folders });
export const disconnect = (src, id) => drives.set((d) => (src === 'wd' ? { ...d, webdavs: d.webdavs.filter((w) => w.id !== id) } : { ...d, dropbox: null }));
/** A drive's books: Dropbox, every WebDAV address, or one (`id`). */
export const library = async (src, id) => (src === 'wd' ? (id ? webdavOf(id)?.books || [] : webdavs().flatMap((w) => w.books || [])) : drives.get().dropbox?.books || []);
const allBooks = () => [...webdavs().flatMap((w) => w.books || []), ...(drives.get().dropbox?.books || [])];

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
      ...(wd ? { url: f.id, headers: davHeaders(b) } : { resolve: () => dbxLink(f.id) }),
    })),
  };
}
const searchIn = (src) => async (q) => {
  const w = String(q || '').toLowerCase().split(/\s+/).filter(Boolean);
  return (await library(src)).filter((b) => w.every((x) => `${b.title} ${b.author}`.toLowerCase().includes(x)));
};
export const webdavSrc = { search: searchIn('wd'), details, connected: webdavConnected };
export const dropboxSrc = { search: searchIn('dbx'), details, connected: dropboxConnected };
