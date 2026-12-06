// "What's new": one card on Home after an update, in plain words, until you close it. Change
// EDITION (and the list) whenever there's something listeners should know about. A fresh install
// doesn't see it (everything is new then).
import { persisted } from '../src/lib/store.js';

export const EDITION = 6;
export const seenEdition = persisted('briskSeenEdition', 0);
export const NEWS = [
  'Search sits at the top of Home, with the picture below it.',
  '“Ready to play now” books open their page first — rating, details, Play — and show their stars on the tile.',
  'Every book page shows what the book is about, who reads it, how long it is and its rating.',
  'Tap a book you’re listening to and the player opens at once, saying what it’s doing while it gets ready.',
];
