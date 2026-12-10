// Audibrisk: search a book, then play it — streamed through your TorBox or Real-Debrid, or saved
// for offline. Covers and details come by themselves; the only setting is your debrid key.
import { render } from 'preact';
import './brisk.css';
import { aiOff } from '../src/lib/ai.js';
import { settings } from '../src/lib/store.js';
import { installSources, startWatching, watchFailures, watchEndings, findReadyNow, watchConnection } from './books.js';
import { App } from './app.jsx';
import { watchLook } from './scenes.jsx';
import { EDITION, seenEdition } from './whatsnew.js';
import { tourSeen } from './tour.jsx';
import { Capacitor } from '@capacitor/core';
import { StatusBar, Style } from '@capacitor/status-bar';

try {
  aiOff.set(true);
  const s = settings.get();
  if (!s.briskV) {
    settings.set({ ...s, briskV: 1, voiceOff: true, skipCredits: true });
    seenEdition.set(EDITION); // a fresh install: everything is new, no "What's new" card
    tourSeen.set(false); // …and a short tour instead
  }
} catch {}
installSources();
startWatching(); // books your service was still getting ready when you closed the app
watchFailures(); // a copy that won't play: the next one plays by itself
watchConnection(); // no internet: said plainly, and it carries on by itself once you're back online
watchEndings(); // a finished book: the next one of its series
setTimeout(() => findReadyNow().catch(() => {}), 20000); // popular books ready on your service (daily, quietly)
// Light or dark, and the scene's colours; the status bar follows (dark icons on light, light on dark).
watchLook((dark) => {
  if (Capacitor.isNativePlatform()) StatusBar.setStyle({ style: dark ? Style.Dark : Style.Light }).catch(() => {});
});

render(<App />, document.getElementById('app'));
