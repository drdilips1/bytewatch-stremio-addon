// The language an ebook result is in, against the audiobook's. "Follow the audio" and
// "Audiobook + ebook" linked an Italian "Misbehaving" (Anna's Archive: "Italian [it]") to the
// English audiobook (29 Nov). A result that names another language is left out; one that
// names none is kept (most sources don't say).
const NAMES = { en: 'english', hi: 'hindi', de: 'german|deutsch', fr: 'french|français', es: 'spanish|español', it: 'italian|italiano' };

/** The book's language code: Hindi when its title is in Devanagari, else English. */
export const bookLang = (book) => (/[ऀ-ॿ]/.test(`${book?.title || ''}`) ? 'hi' : book?.language || 'en');

/** Whether a result's language (e.g. "English [en]", "it", "Italian") fits the wanted one. */
export function langFits(resultLang, want = 'en') {
  const l = String(resultLang || '').toLowerCase().trim();
  if (!l) return true;
  const code = /\[([a-z]{2,3})\]/.exec(l)?.[1] || (/^[a-z]{2,3}$/.test(l) ? l : '');
  if (code) return code === want || code.startsWith(want);
  return new RegExp(`\\b(${NAMES[want] || want})\\b`).test(l);
}

/**
 * Which ebook source to take first (Audiobook + ebook, and the ebook found by itself for an
 * audiobook): Knaben, then LibGen, then Anna's Archive, then the rest (user, 29 Nov).
 */
export const ebookSourceRank = (name) => {
  const n = String(name || '');
  return /knaben/i.test(n) ? 0 : /lib ?gen/i.test(n) ? 1 : /anna/i.test(n) ? 2 : 3;
};

/**
 * Summaries, study guides and "Guide to …" books that share the real book's title (Instaread,
 * SuperSummary, Shortform…) — never taken as the book's ebook unless the book is one itself.
 * "Get both" linked Instaread's "Guide to Richard H. Thaler's Misbehaving" (29 Nov).
 */
export const COMPANION_WORDS = /\b(summary|summaries|study guide|guide to|workbook|analysis|key takeaways|takeaways|cliff'?s ?notes|sparknotes|quicklet|book review|insights from|conversation starters|lessons from|unofficial|30 minute|in \d+ minutes|expert series|companion|abridged|instaread|bookrags|supersummary|readtrepreneur|bright summaries|quick ?read|worth books|summary station|swift reads|elite summaries|fireread|blinkist|getabstract|shortform)\b/i;
export const isCompanion = (text) => COMPANION_WORDS.test(String(text || ''));
