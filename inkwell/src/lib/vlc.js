// iPhone: Parable's audiobooks are Ogg Opus, which the iPhone's own player can't play. They're handed
// to the free VLC app instead (owner, 31 Dec: "Play in VLC"). If VLC isn't installed the iPhone
// stays in the app, so after a moment the App Store's VLC page opens.
import { Capacitor } from '@capacitor/core';

const IOS = Capacitor.getPlatform() === 'ios';
const VLC_STORE = 'https://apps.apple.com/app/vlc-media-player/id650377962';

/** True when this copy plays in VLC rather than in the app (Parable on iPhone). */
export const playsInVlc = (book) => IOS && (book?.source === 'par' || String(book?.uid || '').startsWith('par:'));

/** VLC's address for a stream (x-callback: VLC opens and plays it at once). */
export const vlcLink = (url) => `vlc-x-callback://x-callback-url/stream?url=${encodeURIComponent(url)}`;

/** Open this book's audio in VLC. `details` has tracks, or getDetails fetches them. */
export async function playInVlc(book, getDetails, say = () => {}) {
  const d = book?.tracks?.[0]?.url ? book : await getDetails(book);
  const url = d?.tracks?.[0]?.url;
  if (!url) throw new Error('No audio for this book');
  say('Opening in VLC…');
  // The full player was opened for the tap: nothing plays in it, so it closes.
  import('./nav.js').then(({ nav }) => nav.state().overlay === 'player' && nav.closeOverlay()).catch(() => {});
  let left = false;
  const away = () => document.visibilityState === 'hidden' && (left = true);
  document.addEventListener('visibilitychange', away);
  window.location.href = vlcLink(url);
  setTimeout(() => {
    document.removeEventListener('visibilitychange', away);
    if (left) return;
    say('VLC isn’t installed — get it free from the App Store, then tap Play again', 6000);
    import('../sources/summaries.js').then((m) => m.openExternal(VLC_STORE)).catch(() => {});
  }, 1800);
}
