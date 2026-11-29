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
