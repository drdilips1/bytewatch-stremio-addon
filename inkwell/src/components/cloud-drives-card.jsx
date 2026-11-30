// Settings → Your books → Cloud storage: connect WebDAV (Nextcloud, Synology, pCloud…) or
// Dropbox, choose the folders with your books, scan them. Kept on this phone only.
import { useState } from 'preact/hooks';
import { Icon } from './icons.jsx';
import { toast } from './common.jsx';
import { useStore } from '../lib/store.js';
import { openExternal } from '../sources/summaries.js';
import * as cd from '../sources/clouddrive.js';

/** Browse folders and tick the ones with books: list(path) → [{ url|id, name, dir }]. */
function FolderPicker({ root, list, picked, onDone, onCancel, idOf }) {
  const [path, setPath] = useState([{ id: root, name: 'Top' }]);
  const [items, setItems] = useState(null);
  const [sel, setSel] = useState(picked || []);
  const [err, setErr] = useState('');
  const here = path[path.length - 1];
  const load = (p) => {
    setItems(null);
    setErr('');
    list(p.id)
      .then((l) => setItems(l.filter((e) => e.dir)))
      .catch((e) => setErr(e.message));
  };
  useState(() => load(here));
  const go = (p) => {
    const next = [...path, p];
    setPath(next);
    load(p);
  };
  const back = (i) => {
    const next = path.slice(0, i + 1);
    setPath(next);
    load(next[next.length - 1]);
  };
  const toggle = (id) => setSel((s) => (s.includes(id) ? s.filter((x) => x !== id) : [...s, id]));
  return (
    <div class="drive-picker">
      <p class="drive-crumb">
        {path.map((p, i) => (
          <button class="link-btn" onClick={() => back(i)}>
            {i ? ' › ' : ''}
            {p.name}
          </button>
        ))}
      </p>
      {err && <p class="row-note bad">{err}</p>}
      {!items && !err && (
        <p class="muted">
          <span class="spinner small" /> Opening…
        </p>
      )}
      {items?.length === 0 && <p class="muted small">No folders here.</p>}
      {items?.map((e) => {
        const id = idOf(e);
        return (
          <div class="drive-folder">
            <button class={'drive-check' + (sel.includes(id) ? ' on' : '')} aria-label={`Use ${e.name}`} onClick={() => toggle(id)}>
              {sel.includes(id) && <Icon name="check" size={14} />}
            </button>
            <button class="drive-name" onClick={() => go({ id, name: e.name })}>
              <Icon name="folder" size={16} /> {e.name} <Icon name="chevron" size={14} />
            </button>
          </div>
        );
      })}
      <div class="btn-row">
        <button class="btn ghost" onClick={onCancel}>
          Cancel
        </button>
        <button class="btn primary" disabled={!sel.length} onClick={() => onDone(sel)}>
          Use {sel.length || ''} folder{sel.length === 1 ? '' : 's'}
        </button>
      </div>
    </div>
  );
}

function Connected({ src, name, cfg, list, root, idOf }) {
  const [picking, setPicking] = useState(false);
  const [busy, setBusy] = useState('');
  const scanNow = async () => {
    setBusy('Scanning…');
    try {
      const books = await cd.scan(src, (t) => setBusy(t));
      const audio = books.filter((b) => b.kind !== 'text').length;
      toast(`${name}: ${audio} audiobook${audio === 1 ? '' : 's'}${books.length > audio ? ` and ${books.length - audio} ebook${books.length - audio === 1 ? '' : 's'}` : ''} — in Library`);
    } catch (e) {
      toast(e.message);
    }
    setBusy('');
  };
  if (picking)
    return (
      <FolderPicker
        root={root}
        list={list}
        idOf={idOf}
        picked={cfg.folders}
        onCancel={() => setPicking(false)}
        onDone={(sel) => {
          cd.setFolders(src, sel);
          setPicking(false);
          scanNow();
        }}
      />
    );
  const audio = (cfg.books || []).filter((b) => b.kind !== 'text').length;
  return (
    <>
      <div class="set-row">
        <div>
          <b>{name}</b>
          <small>
            {cfg.folders.length ? `${cfg.folders.length} folder${cfg.folders.length === 1 ? '' : 's'} · ${audio} audiobook${audio === 1 ? '' : 's'}` : 'Connected — choose the folders with your books'}
            {busy ? ` · ${busy}` : ''}
          </small>
        </div>
        <button class="pill small" onClick={() => setPicking(true)}>
          Folders
        </button>
        {cfg.folders.length > 0 && (
          <button class="pill small" disabled={!!busy} onClick={scanNow}>
            {busy ? <span class="spinner small" /> : 'Scan'}
          </button>
        )}
        <button class="icon-btn" aria-label={`Disconnect ${name}`} onClick={() => confirm(`Disconnect ${name}? Its books leave Library (nothing is deleted there).`) && cd.disconnect(src)}>
          <Icon name="trash" size={18} />
        </button>
      </div>
    </>
  );
}

export function CloudDrivesCard() {
  const d = useStore(cd.drives);
  const [wd, setWd] = useState(null); // { url, user, pass } while connecting
  const [key, setKey] = useState(d.dropbox?.key || cd.DROPBOX_APP_KEY);
  const [code, setCode] = useState('');
  const [busy, setBusy] = useState('');
  const run = (k, fn) => async () => {
    setBusy(k);
    try {
      await fn();
    } catch (e) {
      toast(e.message);
    }
    setBusy('');
  };
  return (
    <div class="drives-card">
      <p class="muted small">Audiobooks and ebooks in your own cloud, streamed — nothing to copy. A folder of audio files is one book; EPUB and PDF open in the reader. Kept on this phone only.</p>

      {d.webdav ? (
        <Connected src="wd" name="WebDAV" cfg={d.webdav} root={d.webdav.url} list={(u) => cd.davList(u)} idOf={(e) => e.url} />
      ) : wd ? (
        <form class="set-form" onSubmit={(e) => (e.preventDefault(), run('wd', async () => (await cd.connectWebdav(wd), setWd(null), toast('WebDAV connected — choose your folders')))())}>
          <input placeholder="WebDAV address (e.g. https://cloud.example.com/remote.php/dav/files/you/)" value={wd.url} onInput={(e) => setWd({ ...wd, url: e.currentTarget.value })} inputMode="url" autoCapitalize="off" />
          <input placeholder="User name" value={wd.user} onInput={(e) => setWd({ ...wd, user: e.currentTarget.value })} autoCapitalize="off" />
          <input type="password" placeholder="App password (kept on this phone)" value={wd.pass} onInput={(e) => setWd({ ...wd, pass: e.currentTarget.value })} />
          <div class="btn-row">
            <button type="button" class="btn ghost" onClick={() => setWd(null)}>
              Cancel
            </button>
            <button class="btn primary" disabled={busy === 'wd' || !wd.url.trim()}>
              {busy === 'wd' ? <span class="spinner small" /> : 'Check and connect'}
            </button>
          </div>
        </form>
      ) : (
        <div class="set-row">
          <div>
            <b>WebDAV</b>
            <small>Nextcloud, ownCloud, Synology, pCloud, Koofr, Box…</small>
          </div>
          <button class="pill small" onClick={() => setWd({ url: '', user: '', pass: '' })}>
            Connect
          </button>
        </div>
      )}

      {d.dropbox?.refresh ? (
        <Connected src="dbx" name="Dropbox" cfg={d.dropbox} root="" list={(p) => cd.dbxList(p)} idOf={(e) => e.id} />
      ) : d.dropboxPending ? (
        <form class="set-form" onSubmit={(e) => (e.preventDefault(), run('dbx', async () => (await cd.dropboxFinish(code), setCode(''), toast('Dropbox connected — choose your folders')))())}>
          <p class="muted small">Allow access on the Dropbox page, then paste the code it shows here.</p>
          <input placeholder="Code from Dropbox" value={code} onInput={(e) => setCode(e.currentTarget.value)} autoCapitalize="off" />
          <div class="btn-row">
            <button type="button" class="btn ghost" onClick={() => cd.drives.set((x) => ({ ...x, dropboxPending: null }))}>
              Cancel
            </button>
            <button class="btn primary" disabled={busy === 'dbx' || !code.trim()}>
              {busy === 'dbx' ? <span class="spinner small" /> : 'Connect'}
            </button>
          </div>
        </form>
      ) : (
        <div class="set-row">
          <div>
            <b>Dropbox</b>
            <small>Sign in with Dropbox</small>
          </div>
          {!cd.DROPBOX_APP_KEY && <input class="drive-key" placeholder="App key" value={key} onInput={(e) => setKey(e.currentTarget.value)} autoCapitalize="off" />}
          <button class="pill small" disabled={!key.trim()} onClick={run('dbxs', async () => openExternal(await cd.dropboxSignInUrl(key)))}>
            Sign in
          </button>
        </div>
      )}
    </div>
  );
}
