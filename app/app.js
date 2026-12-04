/* ByteWatch Player — a browser player for Stremio addons and IPTV playlists.
 * No build step: plain ES2020, hls.js from a CDN for HLS streams.
 * All addon/playlist content is untrusted, so every value rendered as HTML goes through esc()
 * and every URL used as a link, image or media source goes through safeUrl(). */
'use strict';

// ---------- small helpers ----------
const $ = (sel, root = document) => root.querySelector(sel);
const view = $('#view');
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const safeUrl = u => (typeof u === 'string' && /^https?:\/\//i.test(u.trim()) ? u.trim() : '');
const fmtTime = s => {
  s = Math.max(0, Math.floor(s || 0));
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), sec = s % 60;
  return (h ? h + ':' + String(m).padStart(2, '0') : m) + ':' + String(sec).padStart(2, '0');
};
const store = {
  get(key, fallback) { try { const v = localStorage.getItem('bw.' + key); return v ? JSON.parse(v) : fallback; } catch { return fallback; } },
  set(key, value) { try { localStorage.setItem('bw.' + key, JSON.stringify(value)); } catch { /* quota: ignore */ } },
};
let toastTimer;
function toast(msg, ms = 2500) {
  const t = $('#toast');
  t.textContent = msg;
  t.classList.remove('hidden');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => t.classList.add('hidden'), ms);
}
async function fetchJSON(url, timeoutMs = 15000) {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), timeoutMs);
  try {
    const res = await fetch(url, { signal: ctrl.signal });
    if (!res.ok) throw new Error('HTTP ' + res.status);
    return await res.json();
  } finally { clearTimeout(timer); }
}
const spinner = () => '<div class="spinner" role="status" aria-label="Loading"></div>';

// ---------- addons ----------
// Inside the Android app, window.BWNative is a bridge to the native side (ExoPlayer, file access, intents).
const NATIVE = window.BWNative || null;
// On the web, the app is served by the ByteWatch addon itself at /app, so its manifest is on this origin.
// The Android app bundles the page, so the ByteWatch server comes from the build config (or the Addons page).
const SELF_MANIFEST = NATIVE ? (NATIVE.serverUrl() ? normalizeManifestUrl(NATIVE.serverUrl()) : null) : location.origin + '/manifest.json';
const DEFAULT_ADDONS = [
  'https://v3-cinemeta.strem.io/manifest.json',     // catalogs, search and metadata
  SELF_MANIFEST,                                     // ByteWatch streams
  'https://opensubtitles-v3.strem.io/manifest.json', // subtitles
].filter(Boolean);

// Text fetch that avoids CORS inside the Android app (IPTV servers rarely send CORS headers).
const nativeCallbacks = {};
let nativeCallbackId = 0;
window.bwNativeCb = (id, ok, text) => { const cb = nativeCallbacks[id]; delete nativeCallbacks[id]; if (cb) ok ? cb.resolve(text) : cb.reject(new Error(text)); };
function fetchText(url) {
  if (NATIVE) return new Promise((resolve, reject) => { const id = ++nativeCallbackId; nativeCallbacks[id] = { resolve, reject }; NATIVE.fetchText(url, id); });
  return fetch(url).then(res => { if (!res.ok) throw new Error('HTTP ' + res.status); return res.text(); });
}

function normalizeManifestUrl(u) {
  u = u.trim().replace(/^stremio:\/\//i, 'https://');
  if (!/^https?:\/\//i.test(u)) u = 'https://' + u;
  if (!/manifest\.json(\?.*)?$/.test(u)) u = u.replace(/\/+$/, '') + '/manifest.json';
  return u;
}
const baseOf = url => url.replace(/\/manifest\.json(\?.*)?$/, '');

let addons = []; // [{url, manifest|null, error|null}]

async function loadAddons() {
  const saved = store.get('addons', null);
  const urls = saved ? saved.map(a => a.url) : DEFAULT_ADDONS;
  const cached = Object.fromEntries((saved || []).map(a => [a.url, a.manifest]));
  addons = urls.map(url => ({ url, manifest: cached[url] || null, error: null }));
  const refresh = Promise.all(addons.map(async a => {
    try { a.manifest = await fetchJSON(a.url, 10000); a.error = null; }
    catch (e) { a.error = e.name === 'AbortError' ? 'timed out' : e.message; }
  })).then(saveAddons);
  // Use cached manifests right away when we have them; otherwise wait for the network.
  if (!addons.every(a => a.manifest)) await refresh;
}
function saveAddons() { store.set('addons', addons.map(a => ({ url: a.url, manifest: a.manifest }))); }

function supports(addon, resource, type, id) {
  const m = addon.manifest;
  if (!m || !Array.isArray(m.resources)) return false;
  return m.resources.some(r => {
    const name = typeof r === 'string' ? r : r && r.name;
    if (name !== resource) return false;
    const types = (typeof r === 'object' && r.types) || m.types || [];
    const prefixes = (typeof r === 'object' && r.idPrefixes) || m.idPrefixes;
    if (type && types.length && !types.includes(type)) return false;
    if (id && Array.isArray(prefixes) && prefixes.length && !prefixes.some(p => id.startsWith(p))) return false;
    return true;
  });
}
const resourceUrl = (addon, resource, type, id, extra) =>
  `${baseOf(addon.url)}/${resource}/${encodeURIComponent(type)}/${encodeURIComponent(id)}${extra ? '/' + extra : ''}.json`;

const extrasOf = c => c.extra || (c.extraSupported || []).map(name => ({ name, isRequired: (c.extraRequired || []).includes(name) }));
const browsableCatalogs = () => addons.flatMap(a => (a.manifest?.catalogs || [])
  .filter(c => !extrasOf(c).some(e => e.isRequired))
  .map(c => ({ addon: a, catalog: c })));
const searchCatalogs = () => addons.flatMap(a => (a.manifest?.catalogs || [])
  .filter(c => extrasOf(c).some(e => e.name === 'search'))
  .map(c => ({ addon: a, catalog: c })));

async function fetchMeta(type, id) {
  const candidates = addons.filter(a => supports(a, 'meta', type, id));
  for (const a of candidates) {
    try {
      const { meta } = await fetchJSON(resourceUrl(a, 'meta', type, id));
      if (meta) return meta;
    } catch { /* try next addon */ }
  }
  return null;
}

// ---------- progress & library ----------
const progress = store.get('progress', {}); // videoId -> {t, d, updated, done, item:{type,id,name,poster}, label}
const library = store.get('library', {});   // metaId -> {type,id,name,poster,added}
const saveProgress = () => store.set('progress', progress);
const saveLibrary = () => store.set('library', library);
const continueList = () => Object.entries(progress)
  .filter(([, p]) => !p.done && p.t > 30 && p.item)
  .sort((a, b) => b[1].updated - a[1].updated)
  .slice(0, 20);

// ---------- cards ----------
function card(item, opts = {}) {
  const poster = safeUrl(item.poster);
  const href = opts.href || `#/detail/${encodeURIComponent(item.type)}/${encodeURIComponent(item.id)}`;
  const pct = opts.progress != null ? Math.min(100, Math.round(opts.progress * 100)) : null;
  return `<a class="card${opts.wide ? ' wide' : ''}" href="${esc(href)}" title="${esc(item.name)}">
    ${poster ? `<img class="poster" loading="lazy" src="${esc(poster)}" alt="${esc(item.name)}">`
             : `<div class="ph">${esc(item.name)}</div>`}
    ${pct != null ? `<div class="progress"><span style="width:${pct}%"></span></div>` : ''}
    <div class="cap">${esc(opts.caption || item.name)}</div></a>`;
}

// ---------- views ----------
async function viewHome() {
  const cont = continueList();
  const cats = browsableCatalogs().slice(0, 10);
  view.innerHTML = `
    ${cont.length ? `<h2>Continue watching</h2><div class="row">${cont.map(([vid, p]) =>
      card(p.item, { href: `#/detail/${encodeURIComponent(p.item.type)}/${encodeURIComponent(p.item.id)}?video=${encodeURIComponent(vid)}`,
        progress: p.d ? p.t / p.d : 0, caption: p.label || p.item.name })).join('')}</div>` : ''}
    ${cats.map((c, i) => `<h2>${esc(c.catalog.name || c.catalog.id)} <span class="badge">${esc(c.catalog.type)}</span></h2>
      <div class="row" id="cat${i}">${spinner()}</div>`).join('')}
    ${!cats.length ? `<div class="empty">No catalogs yet. Add a catalog addon such as Cinemeta on the <a href="#/settings"><u>Addons</u></a> page,
      or play a link directly from <a href="#/iptv"><u>IPTV / URL</u></a>.</div>` : ''}`;
  cats.forEach(async (c, i) => {
    const el = $('#cat' + i);
    try {
      const { metas = [] } = await fetchJSON(resourceUrl(c.addon, 'catalog', c.catalog.type, c.catalog.id));
      if (el) el.innerHTML = metas.length ? metas.slice(0, 40).map(m => card(m)).join('') : '<div class="muted small">Empty</div>';
    } catch (e) { if (el) el.innerHTML = `<div class="muted small">Could not load (${esc(e.message)})</div>`; }
  });
}

async function viewSearch(q) {
  $('#searchInput').value = q;
  const cats = searchCatalogs();
  if (!cats.length) { view.innerHTML = '<div class="empty">None of your addons can search. Add Cinemeta on the Addons page.</div>'; return; }
  view.innerHTML = cats.map((c, i) => `<h2>${esc(c.catalog.name || c.catalog.id)} <span class="badge">${esc(c.catalog.type)}</span>
    <span class="badge">${esc(c.addon.manifest.name)}</span></h2><div class="grid" id="res${i}">${spinner()}</div>`).join('');
  cats.forEach(async (c, i) => {
    const el = $('#res' + i);
    try {
      const { metas = [] } = await fetchJSON(resourceUrl(c.addon, 'catalog', c.catalog.type, c.catalog.id, 'search=' + encodeURIComponent(q)));
      if (el) el.innerHTML = metas.length ? metas.map(m => card(m)).join('') : '<div class="muted small">No results</div>';
    } catch (e) { if (el) el.innerHTML = `<div class="muted small">Search failed (${esc(e.message)})</div>`; }
  });
}

let detailCtx = null; // {type, meta, videos, current}

async function viewDetail(type, id, params) {
  view.innerHTML = spinner();
  const meta = await fetchMeta(type, id) || { id, type, name: id };
  if (location.hash.indexOf(encodeURIComponent(id)) === -1) return; // user navigated away
  const isSeries = Array.isArray(meta.videos) && meta.videos.length > 0 && type !== 'movie';
  const videos = isSeries ? [...meta.videos].sort((a, b) =>
    ((a.season || 0) === 0) - ((b.season || 0) === 0) || (a.season || 0) - (b.season || 0) || (a.episode || 0) - (b.episode || 0)) : [];
  detailCtx = { type, meta, videos, current: null };
  const summary = { type, id, name: meta.name, poster: meta.poster };
  const bg = safeUrl(meta.background);
  const inLib = !!library[id];
  view.innerHTML = `<div class="detail">
    ${bg ? `<div class="bg" style="background-image:url('${esc(bg.replace(/'/g, '%27'))}')"></div>` : ''}
    <div>${safeUrl(meta.poster) ? `<img class="poster" src="${esc(safeUrl(meta.poster))}" alt="">` : ''}</div>
    <div>
      <h1>${esc(meta.name)}</h1>
      <div class="meta-line">
        ${meta.releaseInfo || meta.year ? `<span>${esc(meta.releaseInfo || meta.year)}</span>` : ''}
        ${meta.runtime ? `<span>${esc(meta.runtime)}</span>` : ''}
        ${meta.imdbRating ? `<span>★ ${esc(meta.imdbRating)}</span>` : ''}
        ${Array.isArray(meta.genres) ? `<span>${esc(meta.genres.join(', '))}</span>` : ''}
      </div>
      <p class="desc">${esc(meta.description)}</p>
      <div class="actions">
        <button class="btn" id="libBtn">${inLib ? '✓ In My List' : '＋ My List'}</button>
        ${meta.trailers?.[0]?.source ?
          `<a class="btn" target="_blank" rel="noopener" href="https://www.youtube.com/watch?v=${esc(encodeURIComponent(meta.trailers[0].source))}">Trailer</a>` : ''}
      </div>
      ${isSeries ? '<div class="seasons" id="seasons"></div><div class="episodes" id="episodes"></div>' : ''}
      <h2 id="streamsHead">${isSeries ? 'Pick an episode' : 'Sources'}</h2>
      <div class="streams" id="streams"></div>
    </div></div>`;

  $('#libBtn').onclick = () => {
    if (library[id]) delete library[id]; else library[id] = { ...summary, added: Date.now() };
    saveLibrary();
    $('#libBtn').textContent = library[id] ? '✓ In My List' : '＋ My List';
  };

  if (!isSeries) {
    const videoId = meta.behaviorHints?.defaultVideoId || id;
    detailCtx.current = { id: videoId, label: meta.name };
    loadStreams(type, videoId, meta.name, summary);
    return;
  }
  const seasons = [...new Set(videos.map(v => v.season || 0))];
  const wanted = params.get('video') && videos.find(v => v.id === params.get('video'));
  const showSeason = s => {
    $('#seasons').innerHTML = seasons.map(n => `<button class="btn${n === s ? ' active' : ''}" data-season="${n}">${n === 0 ? 'Specials' : 'Season ' + n}</button>`).join('');
    $('#episodes').innerHTML = videos.filter(v => (v.season || 0) === s).map(v => {
      const p = progress[v.id];
      const thumb = safeUrl(v.thumbnail);
      return `<button class="episode" data-video="${esc(v.id)}">
        ${thumb ? `<img loading="lazy" src="${esc(thumb)}" alt="">` : '<div class="ph"></div>'}
        <div><div class="t">${esc(v.episode ? v.episode + '. ' : '')}${esc(v.name || v.title || 'Episode')}
          ${p?.done ? '<span class="badge">watched</span>' : p?.t > 30 ? `<span class="badge">${fmtTime(p.t)}</span>` : ''}</div>
        <div class="d">${esc(v.overview || v.description || (v.released ? new Date(v.released).toDateString() : ''))}</div></div></button>`;
    }).join('');
  };
  $('#seasons').onclick = e => { const b = e.target.closest('[data-season]'); if (b) showSeason(+b.dataset.season); };
  $('#episodes').onclick = e => { const b = e.target.closest('[data-video]'); if (b) selectEpisode(b.dataset.video); };
  showSeason(wanted ? (wanted.season || 0) : seasons[0]);
  if (wanted) selectEpisode(wanted.id);
}

function episodeLabel(v) {
  return `${detailCtx.meta.name} S${String(v.season || 0).padStart(2, '0')}E${String(v.episode || 0).padStart(2, '0')}${v.name || v.title ? ' · ' + (v.name || v.title) : ''}`;
}

function selectEpisode(videoId, autoplayFrom) {
  const v = detailCtx.videos.find(x => x.id === videoId);
  if (!v) return;
  detailCtx.current = { id: v.id, label: episodeLabel(v) };
  document.querySelectorAll('.episode').forEach(el => el.classList.toggle('active', el.dataset.video === videoId));
  $('#streamsHead').textContent = 'Sources · ' + detailCtx.current.label;
  const m = detailCtx.meta;
  loadStreams(detailCtx.type, v.id, detailCtx.current.label, { type: detailCtx.type, id: m.id, name: m.name, poster: m.poster }, autoplayFrom);
  $('#streamsHead').scrollIntoView({ behavior: 'smooth', block: 'start' });
}

let streamRequest = 0;
function loadStreams(type, videoId, label, item, autoplayFrom) {
  const req = ++streamRequest;
  const box = $('#streams');
  const sources = addons.filter(a => supports(a, 'stream', type, videoId));
  if (!sources.length) {
    box.innerHTML = '<div class="empty">No stream addon covers this title. Add one on the <a href="#/settings"><u>Addons</u></a> page.</div>';
    return;
  }
  box.innerHTML = sources.map((a, i) => `<div id="src${i}"><div class="muted small">${esc(a.manifest.name)}: searching… ${spinner()}</div></div>`).join('');
  let autoplayed = false;
  sources.forEach(async (a, i) => {
    let streams = [], error = null;
    try { ({ streams = [] } = await fetchJSON(resourceUrl(a, 'stream', type, videoId), 90000)); } // scrapers can be slow
    catch (e) { error = e.name === 'AbortError' ? 'timed out' : e.message; }
    if (req !== streamRequest) return;
    const el = $('#src' + i);
    if (!el) return;
    if (error || !streams.length) {
      el.innerHTML = `<div class="muted small">${esc(a.manifest.name)}: ${error ? 'failed (' + esc(error) + ')' : 'no sources found'}</div>`;
      return;
    }
    el.innerHTML = streams.map((s, j) => streamRow(a, s, j)).join('');
    el.onclick = e => {
      const b = e.target.closest('[data-stream]');
      if (b) playStream(streams[+b.dataset.stream], a, { type, videoId, label, item });
    };
    if (autoplayFrom && !autoplayed && a.url === autoplayFrom) {
      const s = streams.find(x => safeUrl(x.url));
      if (s) { autoplayed = true; playStream(s, a, { type, videoId, label, item }); }
    }
  });
}

function streamRow(addon, s, j) {
  const name = s.name || addon.manifest.name;
  const info = s.title || s.description || '';
  let badge = '', disabled = false;
  if (safeUrl(s.url)) {
    if (s.behaviorHints?.notWebReady) badge = '<span class="badge warn">may need external player</span>';
    if (/\.m3u8/i.test(s.url)) badge += '<span class="badge">HLS</span>';
  } else if (s.ytId) badge = '<span class="badge">YouTube</span>';
  else if (safeUrl(s.externalUrl)) badge = '<span class="badge">opens externally</span>';
  else if (s.infoHash) { badge = '<span class="badge warn">torrent: use a debrid-enabled addon for direct links</span>'; disabled = true; }
  else disabled = true;
  return `<button class="stream" data-stream="${j}" ${disabled ? 'disabled' : ''}>
    <div class="src">${esc(name)}</div><div class="info">${esc(info)}${badge}</div></button>`;
}

function playStream(s, addon, ctx) {
  if (s.ytId) { window.open('https://www.youtube.com/watch?v=' + encodeURIComponent(s.ytId), '_blank', 'noopener'); return; }
  if (!safeUrl(s.url) && safeUrl(s.externalUrl)) { window.open(safeUrl(s.externalUrl), '_blank', 'noopener'); return; }
  const url = safeUrl(s.url);
  if (!url) return;
  const next = nextEpisodeOf(ctx.videoId);
  openPlayer({
    url, title: ctx.label, key: ctx.videoId, item: ctx.item,
    notWebReady: !!s.behaviorHints?.notWebReady,
    embeddedSubs: Array.isArray(s.subtitles) ? s.subtitles : [],
    subtitleQuery: { type: ctx.type, id: ctx.videoId },
    next: next ? () => { closePlayer(); selectEpisode(next.id, addon.url); } : null,
  });
}

function nextEpisodeOf(videoId) {
  if (!detailCtx?.videos.length) return null;
  const i = detailCtx.videos.findIndex(v => v.id === videoId);
  const n = detailCtx.videos[i + 1];
  return i >= 0 && n && (n.season || 0) !== 0 ? n : null;
}

function viewLibrary() {
  const items = Object.values(library).sort((a, b) => b.added - a.added);
  const cont = continueList();
  const watched = Object.entries(progress).filter(([, p]) => p.done && p.item).sort((a, b) => b[1].updated - a[1].updated).slice(0, 40);
  view.innerHTML = `
    <h2>My List</h2>
    ${items.length ? `<div class="grid">${items.map(m => card(m)).join('')}</div>` : '<div class="empty">Nothing saved yet. Use “＋ My List” on any title.</div>'}
    ${cont.length ? `<h2>Continue watching</h2><div class="row">${cont.map(([vid, p]) =>
      card(p.item, { href: `#/detail/${encodeURIComponent(p.item.type)}/${encodeURIComponent(p.item.id)}?video=${encodeURIComponent(vid)}`,
        progress: p.d ? p.t / p.d : 0, caption: p.label })).join('')}</div>` : ''}
    ${watched.length ? `<h2>Recently watched</h2><div class="row">${watched.map(([vid, p]) =>
      card(p.item, { href: `#/detail/${encodeURIComponent(p.item.type)}/${encodeURIComponent(p.item.id)}?video=${encodeURIComponent(vid)}`, caption: p.label })).join('')}</div>` : ''}
    ${Object.keys(progress).length ? '<p style="margin-top:1.5rem"><button class="btn danger" id="clearHist">Clear watch history</button></p>' : ''}`;
  const clear = $('#clearHist');
  if (clear) clear.onclick = () => {
    if (!confirm('Clear all watch progress?')) return;
    Object.keys(progress).forEach(k => delete progress[k]);
    saveProgress(); viewLibrary();
  };
}

function viewSettings() {
  view.innerHTML = `
    <h2>Addons</h2>
    <p class="muted small" style="margin-bottom:1rem">ByteWatch Player speaks the Stremio addon protocol. Catalog addons fill the home page and search,
      stream addons provide the sources and subtitle addons provide subtitles. Paste any addon’s manifest URL (or its <code>stremio://</code> link).
      Torrent-only addons need a debrid service configured in the addon itself so it returns direct links.</p>
    ${NATIVE && !addons.some(a => a.manifest?.id === 'org.bytetan.bytewatch') ? `<div class="panel small">To get ByteWatch sources, add your ByteWatch server here,
      for example <code>https://your-app.onrender.com/manifest.json</code>.</div>` : ''}
    <form class="panel field" id="addForm">
      <input id="addUrl" placeholder="https://example.com/manifest.json" required>
      <button class="btn primary">Add addon</button>
    </form>
    <div class="panel" id="addonList"></div>
    <button class="btn" id="resetAddons">Reset to defaults</button>`;
  const render = () => {
    $('#addonList').innerHTML = addons.map((a, i) => {
      const m = a.manifest;
      const res = m ? (m.resources || []).map(r => typeof r === 'string' ? r : r.name).join(', ') : '';
      return `<div class="addon">
        ${safeUrl(m?.logo) ? `<img src="${esc(safeUrl(m.logo))}" alt="">` : '<img src="icon.svg" alt="">'}
        <div class="body"><div><b>${esc(m?.name || 'Unavailable')}</b> ${m?.version ? `<span class="badge">v${esc(m.version)}</span>` : ''}
          ${res ? `<span class="badge">${esc(res)}</span>` : ''} ${a.error ? `<span class="badge warn">${esc(a.error)}</span>` : ''}</div>
          <div class="small muted">${esc(m?.description || '')}</div><div class="url">${esc(a.url)}</div></div>
        <button class="btn ghost" data-up="${i}" title="Move up" ${i === 0 ? 'disabled' : ''}>↑</button>
        <button class="btn danger" data-remove="${i}">Remove</button></div>`;
    }).join('') || '<div class="muted">No addons installed.</div>';
  };
  render();
  $('#addonList').onclick = e => {
    const rm = e.target.closest('[data-remove]'), up = e.target.closest('[data-up]');
    if (rm) addons.splice(+rm.dataset.remove, 1);
    else if (up) { const i = +up.dataset.up; [addons[i - 1], addons[i]] = [addons[i], addons[i - 1]]; }
    else return;
    saveAddons(); render();
  };
  $('#addForm').onsubmit = async e => {
    e.preventDefault();
    const url = normalizeManifestUrl($('#addUrl').value);
    if (addons.some(a => a.url === url)) { toast('Already installed'); return; }
    try {
      const manifest = await fetchJSON(url, 10000);
      if (!manifest.id || !manifest.resources) throw new Error('not a Stremio addon manifest');
      addons.push({ url, manifest, error: null });
      saveAddons(); render(); $('#addUrl').value = '';
      toast('Added ' + manifest.name);
    } catch (err) { toast('Could not add addon: ' + err.message, 4000); }
  };
  $('#resetAddons').onclick = async () => {
    if (!confirm('Replace your addon list with the defaults?')) return;
    localStorage.removeItem('bw.addons');
    await loadAddons(); render();
  };
}

// ---------- IPTV / direct URL ----------
function parseM3U(text) {
  const lines = text.split(/\r?\n/);
  const channels = [];
  let cur = null;
  for (const raw of lines) {
    const line = raw.trim();
    if (!line) continue;
    if (line.startsWith('#EXTINF')) {
      const attr = k => (line.match(new RegExp(k + '="([^"]*)"')) || [])[1] || '';
      cur = { name: line.slice(line.lastIndexOf(',') + 1).trim() || attr('tvg-name'), logo: attr('tvg-logo'), group: attr('group-title') || 'Other' };
    } else if (!line.startsWith('#')) {
      const url = safeUrl(line);
      if (url) channels.push({ ...(cur || { name: url, logo: '', group: 'Other' }), url });
      cur = null;
    }
  }
  return channels;
}

let iptv = { channels: [], group: 'All', filter: '' };
function viewIptv() {
  view.innerHTML = `
    <h2>Play a link</h2>
    <form class="panel field" id="urlForm">
      <input id="directUrl" type="url" placeholder="https://…/video.mp4 or .m3u8" required>
      <button class="btn primary">Play</button>
    </form>
    <h2>IPTV playlist (M3U)</h2>
    <form class="panel field" id="m3uForm">
      <input id="m3uUrl" type="url" placeholder="https://…/playlist.m3u" value="${esc(store.get('iptvUrl', ''))}">
      <button class="btn primary">Load</button>
      <label class="btn">Open file… <input type="file" id="m3uFile" accept=".m3u,.m3u8,audio/x-mpegurl,application/vnd.apple.mpegurl" hidden></label>
    </form>
    <p class="muted small" style="margin:-.4rem 0 1rem">If a playlist URL fails to load, its server probably blocks browser requests (CORS); download it and use “Open file…” instead.</p>
    <div id="iptvBody"></div>`;
  $('#urlForm').onsubmit = e => {
    e.preventDefault();
    const url = safeUrl($('#directUrl').value);
    if (url) openPlayer({ url, title: url.split('/').pop().split('?')[0] || url, key: 'url:' + url });
  };
  $('#m3uForm').onsubmit = async e => {
    e.preventDefault();
    const url = safeUrl($('#m3uUrl').value);
    if (!url) return;
    $('#iptvBody').innerHTML = spinner();
    try {
      const text = await fetchText(url);
      store.set('iptvUrl', url);
      setPlaylist(text);
    } catch (err) { $('#iptvBody').innerHTML = `<div class="empty">Could not load the playlist (${esc(err.message)}).</div>`; }
  };
  $('#m3uFile').onchange = async e => { const f = e.target.files[0]; if (f) setPlaylist(await f.text()); };
  if (iptv.channels.length) renderIptv();
  else { const saved = store.get('iptvText', ''); if (saved) setPlaylist(saved, false); }
}
function setPlaylist(text, persist = true) {
  iptv = { channels: parseM3U(text), group: 'All', filter: '' };
  if (persist && text.length < 2_000_000) store.set('iptvText', text);
  renderIptv();
}
function renderIptv() {
  const body = $('#iptvBody');
  if (!body) return;
  if (!iptv.channels.length) { body.innerHTML = '<div class="empty">No playable channels found in this playlist.</div>'; return; }
  const groups = ['All', ...new Set(iptv.channels.map(c => c.group))];
  body.innerHTML = `
    <div class="field" style="margin-bottom:.5rem"><input id="chFilter" type="search" placeholder="Filter ${iptv.channels.length} channels…" value="${esc(iptv.filter)}"></div>
    <div class="chips">${groups.slice(0, 80).map(g => `<button class="btn${g === iptv.group ? ' active primary' : ''}" data-group="${esc(g)}">${esc(g)}</button>`).join('')}</div>
    <div class="grid" id="chGrid"></div>`;
  const draw = () => {
    const f = iptv.filter.toLowerCase();
    const list = iptv.channels.map((c, i) => [c, i])
      .filter(([c]) => (iptv.group === 'All' || c.group === iptv.group) && (!f || c.name.toLowerCase().includes(f)))
      .slice(0, 400);
    $('#chGrid').innerHTML = list.map(([c, i]) =>
      card({ type: 'tv', id: String(i), name: c.name, poster: c.logo }, { href: '#/iptv?ch=' + i, wide: true })).join('') ||
      '<div class="muted">No matches</div>';
  };
  draw();
  $('#chFilter').oninput = e => { iptv.filter = e.target.value; draw(); };
  body.querySelector('.chips').onclick = e => { const b = e.target.closest('[data-group]'); if (b) { iptv.group = b.dataset.group; renderIptv(); } };
  $('#chGrid').onclick = e => {
    const a = e.target.closest('a.card');
    if (!a) return;
    e.preventDefault();
    const c = iptv.channels[+a.getAttribute('href').split('ch=')[1]];
    if (c) openPlayer({ url: c.url, title: c.name, key: null, live: true });
  };
}

// ---------- player ----------
const video = $('#video');
const playerEl = $('#player');
let hls = null, session = null, saveTick = 0, sleepTimer = null;

function openPlayer(opts) {
  if (NATIVE) { nativePlay(opts); return; }
  session = opts;
  playerEl.classList.remove('hidden');
  playerEl.setAttribute('aria-hidden', 'false');
  document.body.style.overflow = 'hidden';
  history.pushState({ player: true }, '');
  $('#pTitle').textContent = opts.title || '';
  $('#pNext').hidden = !opts.next;
  $('#pMsg').classList.add('hidden');
  $('#pSpeed').value = '1';
  $('#pSleep').value = '0';
  resetSelect('#pQuality', [['-1', 'Auto']]);
  resetSelect('#pAudio', []);
  $('#pAudio').parentElement.hidden = true;
  $('#pQuality').parentElement.hidden = true;
  setupSubtitles(opts);
  startSource(opts.url);
  video.focus();
}

function resetSelect(sel, options) {
  $(sel).innerHTML = options.map(([v, t]) => `<option value="${esc(v)}">${esc(t)}</option>`).join('');
}

function startSource(url) {
  destroyHls();
  video.removeAttribute('src');
  const isHls = /\.m3u8($|\?)|\/hls\/|m3u8/i.test(url);
  if (isHls && window.Hls && Hls.isSupported()) {
    hls = new Hls({ enableWorker: true, lowLatencyMode: !!session?.live });
    hls.on(Hls.Events.MANIFEST_PARSED, (_, data) => {
      if (data.levels.length > 1) {
        resetSelect('#pQuality', [['-1', 'Auto'], ...data.levels.map((l, i) => [String(i), l.height ? l.height + 'p' : Math.round((l.bitrate || 0) / 1000) + ' kbps'])]);
        $('#pQuality').parentElement.hidden = false;
      }
      video.play().catch(() => {});
    });
    hls.on(Hls.Events.AUDIO_TRACKS_UPDATED, (_, data) => {
      if (data.audioTracks.length > 1) {
        resetSelect('#pAudio', data.audioTracks.map((t, i) => [String(i), t.name || t.lang || 'Track ' + (i + 1)]));
        $('#pAudio').value = String(hls.audioTrack);
        $('#pAudio').parentElement.hidden = false;
      }
    });
    hls.on(Hls.Events.ERROR, (_, data) => { if (data.fatal) showPlaybackError(data.details); });
    hls.loadSource(url);
    hls.attachMedia(video);
  } else {
    video.src = url;
    video.play().catch(() => {});
  }
}
function destroyHls() { if (hls) { hls.destroy(); hls = null; } }

function showPlaybackError(detail) {
  const m = $('#pMsg');
  m.innerHTML = `<b>This source won’t play in the browser.</b><br>
    <span class="small muted">The file may use a codec or container your browser can’t decode (MKV, HEVC, AC3…), or the host may block playback from other sites${detail ? ' (' + esc(detail) + ')' : ''}.
    Try another source, or open it in an external player such as VLC or mpv.</span>
    <div class="actions"><button class="btn primary" data-act="external">External player</button><button class="btn" data-act="close">Back to sources</button></div>`;
  m.classList.remove('hidden');
}
$('#pMsg').onclick = e => {
  const act = e.target.closest('[data-act]')?.dataset.act;
  if (act === 'external') openExternal();
  if (act === 'close') closePlayer();
};
video.addEventListener('error', () => { if (!hls && session) showPlaybackError(video.error?.message); });

video.addEventListener('loadedmetadata', () => {
  if (!session?.key || session.live) return;
  const p = progress[session.key];
  if (p && !p.done && p.t > 30 && isFinite(video.duration) && p.t < video.duration - Math.min(60, video.duration * 0.1)) {
    video.currentTime = p.t;
    toast('Resumed at ' + fmtTime(p.t) + ' · press 0 to start over', 4000);
  }
});
video.addEventListener('timeupdate', () => {
  if (!session?.key || session.live || !isFinite(video.duration) || video.duration < 60) return;
  const now = Date.now();
  if (now - saveTick < 5000) return;
  saveTick = now;
  recordProgress(false);
});
video.addEventListener('ended', () => {
  if (session?.key && !session.live) recordProgress(true);
  if (session?.next) toast('Episode finished · press N or “Next ▶” for the next one', 5000);
});
function recordProgress(done) {
  if (!session?.key) return;
  const d = video.duration, t = video.currentTime;
  progress[session.key] = { t, d, updated: Date.now(), done: done || (d && t / d > 0.92), item: session.item || null, label: session.title };
  saveProgress();
}

// subtitles: addon subtitles are usually SRT, which <track> can't read, so convert to WebVTT on demand
let subCandidates = [];
async function setupSubtitles(opts) {
  [...video.querySelectorAll('track')].forEach(t => { if (t.src.startsWith('blob:')) URL.revokeObjectURL(t.src); t.remove(); });
  subCandidates = (opts.embeddedSubs || []).filter(s => safeUrl(s.url));
  renderSubOptions();
  const q = opts.subtitleQuery;
  if (!q) return;
  const subAddons = addons.filter(a => supports(a, 'subtitles', q.type, q.id));
  await Promise.all(subAddons.map(async a => {
    try {
      const { subtitles = [] } = await fetchJSON(resourceUrl(a, 'subtitles', q.type, q.id), 15000);
      if (session !== opts) return;
      subCandidates.push(...subtitles.filter(s => safeUrl(s.url)));
    } catch { /* subtitles are optional */ }
  }));
  if (session === opts) renderSubOptions();
}
function renderSubOptions() {
  const pref = (navigator.language || 'en').slice(0, 2);
  const counts = {};
  const list = subCandidates.slice(0, 150).map((s, i) => {
    const lang = s.lang || 'unknown';
    counts[lang] = (counts[lang] || 0) + 1;
    return { i, lang, label: `${lang} ${counts[lang]}` };
  }).sort((a, b) => (b.lang.startsWith(pref) - a.lang.startsWith(pref)) || a.lang.localeCompare(b.lang));
  resetSelect('#pSubs', [['', subCandidates.length ? 'Off' : 'None found'], ...list.map(o => [String(o.i), o.label])]);
}
function srtToVtt(text) {
  if (/^﻿?WEBVTT/.test(text)) return text;
  return 'WEBVTT\n\n' + text.replace(/﻿/g, '').replace(/\r/g, '').replace(/(\d{2}:\d{2}:\d{2}),(\d{3})/g, '$1.$2');
}
$('#pSubs').onchange = async e => {
  for (const t of video.textTracks) t.mode = 'disabled';
  if (e.target.value === '') return;
  const sub = subCandidates[+e.target.value];
  let track = [...video.querySelectorAll('track')].find(t => t.dataset.idx === e.target.value);
  if (!track) {
    try {
      const res = await fetch(sub.url);
      if (!res.ok) throw new Error('HTTP ' + res.status);
      const blob = new Blob([srtToVtt(await res.text())], { type: 'text/vtt' });
      track = document.createElement('track');
      Object.assign(track, { kind: 'subtitles', label: sub.lang || 'Subtitles', srclang: (sub.lang || 'en').slice(0, 2), src: URL.createObjectURL(blob) });
      track.dataset.idx = e.target.value;
      video.appendChild(track);
    } catch (err) { toast('Could not load subtitle: ' + err.message); return; }
  }
  for (const t of video.textTracks) t.mode = 'disabled';
  track.track.mode = 'showing';
};

$('#pSpeed').onchange = e => { video.playbackRate = +e.target.value; };
$('#pQuality').onchange = e => { if (hls) hls.currentLevel = +e.target.value; };
$('#pAudio').onchange = e => { if (hls) hls.audioTrack = +e.target.value; };
$('#pSleep').onchange = e => {
  clearTimeout(sleepTimer);
  const min = +e.target.value;
  if (min) { sleepTimer = setTimeout(() => { video.pause(); toast('Sleep timer: paused'); $('#pSleep').value = '0'; }, min * 60000); toast(`Pausing in ${min} min`); }
};
$('#pPip').onclick = togglePip;
$('#pCopy').onclick = async () => {
  try { await navigator.clipboard.writeText(session.url); toast('Link copied'); } catch { prompt('Stream link:', session.url); }
};
$('#pExternal').onclick = openExternal;
$('#pNext').onclick = () => session?.next?.();
$('#pBack').onclick = () => closePlayer();

async function togglePip() {
  try {
    if (document.pictureInPictureElement) await document.exitPictureInPicture();
    else await video.requestPictureInPicture();
  } catch { toast('Picture-in-picture is not available here'); }
}

function openExternal() {
  if (!session) return;
  video.pause();
  const url = session.url;
  const ua = navigator.userAgent;
  if (/Android/i.test(ua)) {
    // Android: hand the stream to any installed video player (VLC, MX Player, mpv, Just Player…)
    const u = new URL(url);
    location.href = `intent://${u.host}${u.pathname}${u.search}#Intent;scheme=${u.protocol.replace(':', '')};action=android.intent.action.VIEW;type=video/*;S.title=${encodeURIComponent(session.title || '')};end`;
  } else if (/iPhone|iPad|iPod/i.test(ua)) {
    location.href = 'vlc-x-callback://x-callback-url/stream?url=' + encodeURIComponent(url);
  } else {
    // Desktop: an .m3u file opens in VLC, mpv, IINA, PotPlayer…
    const blob = new Blob([`#EXTM3U\n#EXTINF:-1,${(session.title || 'Stream').replace(/[\r\n]/g, ' ')}\n${url}\n`], { type: 'audio/x-mpegurl' });
    const a = Object.assign(document.createElement('a'), { href: URL.createObjectURL(blob), download: (session.title || 'stream').replace(/[^\w\- .]+/g, '_').slice(0, 80) + '.m3u' });
    a.click();
    setTimeout(() => URL.revokeObjectURL(a.href), 5000);
    toast('Saved a playlist file: open it with VLC or mpv', 4000);
  }
}

function closePlayer(fromPop = false) {
  if (!session) return;
  if (session.key && !session.live && video.currentTime > 0 && isFinite(video.duration)) recordProgress(video.ended);
  session = null;
  clearTimeout(sleepTimer);
  if (document.pictureInPictureElement) document.exitPictureInPicture().catch(() => {});
  if (document.fullscreenElement) document.exitFullscreen().catch(() => {});
  video.pause();
  destroyHls();
  video.removeAttribute('src');
  video.load();
  playerEl.classList.add('hidden');
  playerEl.setAttribute('aria-hidden', 'true');
  document.body.style.overflow = '';
  if (!fromPop && history.state?.player) history.back();
  refreshAfterPlayback();
}
// refresh episode badges / continue-watching rows
function refreshAfterPlayback() {
  if (location.hash.startsWith('#/detail') && detailCtx?.current) {
    const cur = document.querySelector('.episode.active');
    const p = progress[detailCtx.current.id];
    if (cur && p) {
      const t = cur.querySelector('.t');
      t.querySelector('.badge')?.remove();
      t.insertAdjacentHTML('beforeend', p.done ? '<span class="badge">watched</span>' : `<span class="badge">${fmtTime(p.t)}</span>`);
    }
  } else if (location.hash === '' || location.hash === '#/') viewHome();
}
window.addEventListener('popstate', () => { if (session) closePlayer(true); });

// ---------- native player (Android app) ----------
let nativeSession = null;
async function nativePlay(opts) {
  nativeSession = opts;
  toast('Loading…');
  let subs = (opts.embeddedSubs || []).filter(s => safeUrl(s.url));
  const q = opts.subtitleQuery;
  if (q) {
    const lists = await Promise.all(addons.filter(a => supports(a, 'subtitles', q.type, q.id)).map(a =>
      fetchJSON(resourceUrl(a, 'subtitles', q.type, q.id), 6000).then(r => r.subtitles || []).catch(() => [])));
    subs = subs.concat(...lists).filter(s => safeUrl(s.url));
  }
  if (nativeSession !== opts) return;
  const pref = (navigator.language || 'en').slice(0, 2);
  subs.sort((a, b) => ((b.lang || '').startsWith(pref) - (a.lang || '').startsWith(pref)));
  const p = opts.key && progress[opts.key];
  NATIVE.play(JSON.stringify({
    url: opts.url, title: opts.title || '', key: opts.key || '', live: !!opts.live, hasNext: !!opts.next,
    start: p && !p.done && p.t > 30 ? p.t : 0,
    subtitles: subs.slice(0, 40).map(s => ({ url: safeUrl(s.url), lang: s.lang || '' })),
  }));
}
// Called by the native player when it closes: {position, duration (ms), ended, next}
window.bwNativeResult = r => {
  const s = nativeSession;
  nativeSession = null;
  if (!s) return;
  if (s.key && !s.live && r.duration > 0) {
    const t = r.position / 1000, d = r.duration / 1000;
    progress[s.key] = { t, d, updated: Date.now(), done: !!r.ended || t / d > 0.92, item: s.item || null, label: s.title };
    saveProgress();
  }
  refreshAfterPlayback();
  if (r.next && s.next) s.next();
};

document.addEventListener('keydown', e => {
  if (!session || /^(INPUT|SELECT|TEXTAREA)$/.test(e.target.tagName)) return;
  const k = e.key;
  const seek = d => { video.currentTime = Math.max(0, Math.min(video.duration || Infinity, video.currentTime + d)); };
  if (k === ' ' || k === 'k') { if (e.target === video && k === ' ') return; video.paused ? video.play() : video.pause(); }
  else if (k === 'ArrowRight' || k === 'l') { if (e.target === video && k === 'ArrowRight') return; seek(10); }
  else if (k === 'ArrowLeft' || k === 'j') { if (e.target === video && k === 'ArrowLeft') return; seek(-10); }
  else if (k === 'f') document.fullscreenElement ? document.exitFullscreen() : playerEl.requestFullscreen?.();
  else if (k === 'm') video.muted = !video.muted;
  else if (k === 'p') togglePip();
  else if (k === 'n' && session.next) session.next();
  else if (k === '0') video.currentTime = 0;
  else if (k === 'Escape' && !document.fullscreenElement) closePlayer();
  else return;
  e.preventDefault();
});

// ---------- router ----------
async function route() {
  if (session) closePlayer(true);
  const [path, query = ''] = location.hash.replace(/^#/, '').split('?');
  const parts = path.split('/').filter(Boolean).map(decodeURIComponent);
  const params = new URLSearchParams(query);
  document.querySelectorAll('[data-nav]').forEach(a => a.classList.toggle('active', a.dataset.nav === (parts[0] || 'home')));
  window.scrollTo(0, 0);
  try {
    if (parts[0] === 'search' && parts[1]) await viewSearch(parts[1]);
    else if (parts[0] === 'detail' && parts[2]) await viewDetail(parts[1], parts[2], params);
    else if (parts[0] === 'library') viewLibrary();
    else if (parts[0] === 'settings') viewSettings();
    else if (parts[0] === 'iptv') {
      if (!$('#iptvBody')) viewIptv();
      const ch = params.get('ch');
      if (ch != null && iptv.channels[+ch]) openPlayer({ url: iptv.channels[+ch].url, title: iptv.channels[+ch].name, key: null, live: true });
    }
    else await viewHome();
  } catch (e) {
    view.innerHTML = `<div class="empty">Something went wrong: ${esc(e.message)}</div>`;
  }
}

// Broken poster images fall back to a text placeholder (error events don't bubble, so listen in the capture phase).
document.addEventListener('error', e => {
  const img = e.target;
  if (img.tagName === 'IMG' && img.closest('.addon') && !img.src.endsWith('icon.svg')) { img.src = 'icon.svg'; return; }
  if (img.tagName === 'IMG' && img.classList.contains('poster')) {
    const ph = document.createElement('div');
    ph.className = 'ph';
    ph.textContent = img.alt;
    img.replaceWith(ph);
  }
}, true);

$('#searchForm').onsubmit = e => {
  e.preventDefault();
  const q = $('#searchInput').value.trim();
  if (q) location.hash = '#/search/' + encodeURIComponent(q);
};

(async function init() {
  view.innerHTML = spinner();
  await loadAddons();
  window.addEventListener('hashchange', route);
  route();
  if (!NATIVE && 'serviceWorker' in navigator) navigator.serviceWorker.register('sw.js').catch(() => {});
})();
