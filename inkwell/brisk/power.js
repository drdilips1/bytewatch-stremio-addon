// Keep playing with the screen off (Android). With the battery on "Optimized", Android won't let
// Audibrisk pick its player back up from the background (after a part ends or a short network
// hiccup), so a book stopped a few minutes after the screen went off (user, 4–5 Dec).
//  - Ask once, the first time a streamed book plays, to leave the app's battery alone (plus a
//    Settings row). Needs Audibrisk's own Android plugin (BriskPower, added by rebrand.mjs).
//  - TorBox books: the phone's player gets torbox:// addresses for the next parts and fetches
//    their links itself, so moving on to the next part never waits for the app's page.
import { Capacitor, registerPlugin } from '@capacitor/core';
import { persisted } from '../src/lib/store.js';
import * as player from '../src/lib/player.js';
import { debrid } from '../src/lib/store.js';
import { offerKeepPlaying, torboxAddress } from './logic.js';

const Power = registerPlugin('BriskPower');
const Native = registerPlugin('InkwellPlayer');
export const powerAvailable = Capacitor.getPlatform() === 'android' && Capacitor.isPluginAvailable('BriskPower');

// free: battery left alone (null = not known yet); asked: the one-time question was shown;
// offer: show the question now.
export const power = persisted('briskPower', { asked: false });
export const powerNow = memo({ free: null, offer: false });

// A store kept in memory only (same shape as persisted: get / set / subscribe).
function memo(value) {
  const subs = new Set();
  return {
    get: () => value,
    set(next) {
      value = typeof next === 'function' ? next(value) : next;
      subs.forEach((f) => f(value));
    },
    subscribe: (f) => (subs.add(f), () => subs.delete(f)),
  };
}

export async function checkPower() {
  if (!powerAvailable) return null;
  const r = await Power.isFree().catch(() => null);
  if (r) powerNow.set((p) => ({ ...p, free: !!r.free, ...(r.free ? { offer: false } : {}) }));
  return r;
}

export async function askPower() {
  power.set((p) => ({ ...p, asked: true }));
  powerNow.set((p) => ({ ...p, offer: false }));
  await Power.askFree().catch(() => {});
  // Android shows its question over the app; the answer is read when the app is back.
}

export const openPowerSettings = () => Power.openAppSettings().catch(() => {});

export function notNow() {
  power.set((p) => ({ ...p, asked: true }));
  powerNow.set((p) => ({ ...p, offer: false }));
}

const shouldOffer = (s) => offerKeepPlaying(s, { available: powerAvailable, free: powerNow.get().free, asked: power.get().asked });

if (powerAvailable) {
  checkPower().then((r) => {
    if (!r?.torboxQueue) return;
    // The player fetches TorBox links itself: it needs the key (kept in the app's private storage).
    let sent = null;
    const sendKey = () => {
      const key = String(debrid.get().torbox || '').trim(); // as debrid.js's torboxKey()
      if (key === sent) return;
      sent = key;
      Native.setCarTorbox({ key }).catch(() => {});
    };
    sendKey();
    debrid.subscribe(sendKey);
    player.setNativeQueue({ address: (t, b) => (sent ? torboxAddress(t, b) : null), ahead: 40 });
  });
  document.addEventListener('visibilitychange', () => document.visibilityState === 'visible' && checkPower());
  player.subscribe((s) => {
    if (!powerNow.get().offer && shouldOffer(s)) powerNow.set((p) => ({ ...p, offer: true }));
  });
}
