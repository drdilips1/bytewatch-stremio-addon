// The colour glowing behind the whole page: a book page sets its cover colour here while
// it is open; otherwise the page glows in the colour of the book that is playing.
let cur = null;
const subs = new Set();
export const pageGlow = {
  get: () => cur,
  set(c) {
    if (c === cur) return;
    cur = c;
    subs.forEach((f) => f(c));
  },
  subscribe(f) {
    subs.add(f);
    return () => subs.delete(f);
  },
};
