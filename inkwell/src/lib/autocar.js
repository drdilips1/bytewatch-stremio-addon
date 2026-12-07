// Driving mode by itself: when the car audio you picked (Settings → Playback → Your car)
// connects, driving mode opens; when it goes, driving mode closes.
import { Capacitor, registerPlugin } from '@capacitor/core';
import { settings } from './store.js';
import { nav } from './nav.js';

const ON = Capacitor.getPlatform() === 'android' && Capacitor.isPluginAvailable('InkwellPlayer');
const Native = registerPlugin('InkwellPlayer');

/** Headphones / car audio connected now (names), [] where it can't be told. */
export async function audioOutputs() {
  if (!ON) return [];
  try {
    return (await Native.audioOutputs()).outputs || [];
  } catch {
    return [];
  }
}

const isCar = (name) => (settings.get().carDevices || []).includes(name);

// Closed by you while the car is still connected: not opened again by itself (each time
// the app starts, comes back, or a phone that's always connected — a watch, earbuds
// picked as "my car" — opened it on every start) until that audio goes and comes back.
const SNOOZE = 'inkwell-car-snooze';
const snoozed = () => {
  try {
    return Number(localStorage.getItem(SNOOZE) || 0) > Date.now();
  } catch {
    return false;
  }
};
const snooze = (on) => {
  try {
    if (on) localStorage.setItem(SNOOZE, String(Date.now() + 12 * 3600e3));
    else localStorage.removeItem(SNOOZE);
  } catch {
    /* private storage off: just no memory */
  }
};

let pending = false;
let autoOpened = false;
const open = async () => {
  if (snoozed()) return (pending = false);
  if (document.visibilityState !== 'visible') return (pending = true);
  pending = false;
  if (nav.state().overlay === 'drive') return;
  const { openDrive } = await import('../components/drive-mode.jsx');
  autoOpened = true;
  openDrive();
};

if (ON) {
  let was = nav.state().overlay;
  nav.subscribe((st) => {
    if (was === 'drive' && st.overlay !== 'drive' && autoOpened) {
      autoOpened = false;
      audioOutputs().then((now) => now.some(isCar) && snooze(true));
    }
    was = st.overlay;
  });
  Native.addListener('route', (e) => {
    if (settings.get().autoDrive === false) return;
    if ((e.removed || []).some(isCar)) {
      pending = false;
      snooze(false);
      if (nav.state().overlay === 'drive') nav.closeOverlay();
    }
    if ((e.added || []).some(isCar)) {
      snooze(false);
      open();
    }
  }).catch(() => {});
  // Connected while the app was in the background: driving mode is there when you open it.
  document.addEventListener('visibilitychange', () => pending && document.visibilityState === 'visible' && open());
  // Already in the car when the app starts.
  setTimeout(async () => {
    if (settings.get().autoDrive !== false && (await audioOutputs()).some(isCar)) open();
  }, 2500);
}
