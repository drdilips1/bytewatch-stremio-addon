// "What's new": one card on Home after an update, in plain words, until you close it. Change
// EDITION (and the list) whenever there's something listeners should know about. A fresh install
// doesn't see it (everything is new then).
import { persisted } from '../src/lib/store.js';

export const EDITION = 7;
export const seenEdition = persisted('briskSeenEdition', 0);
export const NEWS = [
  '“Ready to play now”: tap a cover and it starts at once. Hold a cover to see its page and rating.',
  'Your library: tap a book you’re partway through and it carries on; tap one you haven’t started to see its page first.',
  '“Ready to play now” stays on Home while it refreshes, instead of disappearing.',
]
