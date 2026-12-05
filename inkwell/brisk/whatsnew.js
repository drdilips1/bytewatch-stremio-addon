// "What's new": one card on Home after an update, in plain words, until you close it. Change
// EDITION (and the list) whenever there's something listeners should know about. A fresh install
// doesn't see it (everything is new then).
import { persisted } from '../src/lib/store.js';

export const EDITION = 6;
export const seenEdition = persisted('briskSeenEdition', 0);
export const NEWS = [
  'Tap a book and the player opens at once, saying what it’s doing while the book gets ready.',
  '“Ready to play now” books start straight away — no new search — and sit in their own tiles like your library.',
];
