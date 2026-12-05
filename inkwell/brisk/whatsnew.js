// "What's new": one card on Home after an update, in plain words, until you close it. Change
// EDITION (and the list) whenever there's something listeners should know about. A fresh install
// doesn't see it (everything is new then).
import { persisted } from '../src/lib/store.js';

export const EDITION = 5;
export const seenEdition = persisted('briskSeenEdition', 0);
export const NEWS = [
  'Your book keeps playing with the screen off: Audibrisk asks once to run in the background (Settings → Playback), and TorBox books move on to the next part by themselves.',
  'Your library: each book in its own tile, with the time left (or Finished) at a glance.',
];
