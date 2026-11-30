// Read → listen: from the paragraph you're on in the ebook to the same point in its audiobook.
// The ebook's text and the narration run in step, so the share of the text before the paragraph
// is about the share of the audiobook before it (front matter and credits make it a little off;
// "Follow the audio" then puts the text exactly where the narrator is).

/** How far into the text paragraph `i` starts, 0–1, from the paragraphs' lengths in characters. */
export function paragraphFraction(lengths, i) {
  const list = (lengths || []).map((n) => Math.max(0, n || 0));
  const total = list.reduce((a, b) => a + b, 0);
  if (!total || i <= 0) return 0;
  const before = list.slice(0, Math.min(i, list.length)).reduce((a, b) => a + b, 0);
  return Math.min(0.995, before / total);
}

/** Listen → read: the paragraph that's `frac` (0–1) of the way through the text. */
export function paragraphAt(lengths, frac) {
  const list = (lengths || []).map((n) => Math.max(0, n || 0));
  const total = list.reduce((a, b) => a + b, 0);
  if (!total || !(frac > 0)) return 0;
  const want = Math.min(1, frac) * total;
  let at = 0;
  for (let i = 0; i < list.length; i++) {
    if (at + list[i] > want) return i;
    at += list[i];
  }
  return list.length - 1;
}

// Short words before a full stop that don't end a sentence ("Mr. Darcy", "e.g. this").
const ABBR = /(?:^|\s)(?:mr|mrs|ms|dr|st|prof|sr|jr|vs|etc|e\.g|i\.e|no|vol|ch|fig|p|pp|[a-z])\.$/i;

/**
 * Follow the audio: [start, end) of the sentence that holds word `k` (counted by whitespace)
 * of a paragraph's text, or null when there's no such word.
 */
export function sentenceAround(text, k) {
  const s = String(text || '');
  if (!(k >= 0)) return null;
  const re = /\S+/g;
  let m;
  let n = 0;
  let pos = -1;
  while ((m = re.exec(s))) if (n++ === Math.floor(k)) (pos = m.index), (n = Infinity);
  if (pos < 0) return null;
  // Sentence ends: . ! ? … then closing quotes / brackets, then a space (or the end).
  const ends = [];
  const end = /[.!?…]+["'”’)\]]*(?=\s|$)/g;
  while ((m = end.exec(s))) if (!ABBR.test(s.slice(Math.max(0, m.index - 6), m.index + 1))) ends.push(m.index + m[0].length);
  let start = 0;
  let stop = s.length;
  for (const e of ends) {
    if (e <= pos) start = e;
    else {
      stop = e;
      break;
    }
  }
  while (start < stop && /\s/.test(s[start])) start++;
  return start < stop ? [start, stop] : null;
}
