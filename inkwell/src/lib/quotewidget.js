// The home-screen quote widget (Android): your highlights handed to the phone, which shows a
// new one each day; tapping it opens the book at that passage (app.inkwell.books://quote/uid/id).
import { Capacitor, registerPlugin } from '@capacitor/core';
import { highlights } from './store.js';

const ON = Capacitor.getPlatform() === 'android' && Capacitor.isPluginAvailable('InkwellPlayer');
const Native = registerPlugin('InkwellPlayer');

/** Up to 200 quotes, oldest first (a new highlight joins the end), short enough for a widget. */
export function widgetQuotes(all = highlights.get()) {
  return Object.entries(all || {})
    .flatMap(([uid, list]) => (list || []).map((h) => ({ uid, h })))
    .filter(({ h }) => h?.text && h.text.length >= 12)
    .sort((a, b) => (a.h.at || 0) - (b.h.at || 0))
    .slice(-200)
    .map(({ uid, h }) => ({ t: h.text.length > 260 ? h.text.slice(0, 257).replace(/\s+\S*$/, '') + '…' : h.text, title: h.book?.title || '', author: h.book?.author || '', uid, id: h.id }));
}

let last = '';
let timer = null;
function send() {
  const q = widgetQuotes();
  const key = JSON.stringify(q);
  if (key === last) return;
  last = key;
  Native.setQuotes({ quotes: q }).catch(() => {});
}
if (ON) {
  setTimeout(send, 8000);
  highlights.subscribe(() => (clearTimeout(timer), (timer = setTimeout(send, 3000))));
}

/** The highlight a widget tap points at: { book, at } or null. */
export function quoteTarget(url) {
  const m = /^app\.inkwell\.books:\/\/quote\/([^/]+)\/([^/?#]+)/.exec(url || '');
  if (!m) return null;
  const h = (highlights.get()[decodeURIComponent(m[1])] || []).find((x) => x.id === decodeURIComponent(m[2]));
  return h?.book ? { book: h.book, at: h.parts?.[0]?.a ?? null } : null;
}
