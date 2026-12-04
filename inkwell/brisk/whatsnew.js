// "What's new": one card on Home after an update, in plain words, until you close it. Change
// EDITION (and the list) whenever there's something listeners should know about. A fresh install
// doesn't see it (everything is new then).
import { persisted } from '../src/lib/store.js';

export const EDITION = 3;
export const seenEdition = persisted('briskSeenEdition', 0);
export const NEWS = [
  'Kinder to your battery: with the screen off, Audibrisk stops its animations and blurs and checks on downloads less often.',
];
