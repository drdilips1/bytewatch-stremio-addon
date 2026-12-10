// "What's new": one card on Home after an update, in plain words, until you close it. Change
// EDITION (and the list) whenever there's something listeners should know about. A fresh install
// doesn't see it (everything is new then).
import { persisted } from '../src/lib/store.js';

export const EDITION = 8;
export const seenEdition = persisted('briskSeenEdition', 0);
export const NEWS = [
  '“Ready to play now” is non-fiction only: today’s best sellers, all-time favourites, and new and trending books.',
  'Find cover has a search box you can change, and can also fix a messy book name with the title and author you pick.',
  'Books with messy file names get their covers found more often.',
  'Lost the internet? Your book carries on by itself, at the same second, once you’re back online.',
  'Settings has a Skip intro & credits switch.',
  'New to Audibrisk? A short tour on first open — Settings → About → Show the tour plays it again.',
]
