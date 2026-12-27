import { describe, it, expect, vi } from 'vitest';
vi.mock('../src/lib/ai.js', () => ({ askAi: vi.fn(), askAiImage: vi.fn(), aiReady: () => false, canSeeImages: () => false, parseJson: JSON.parse }));
vi.mock('../src/lib/http.js', () => ({ getJson: vi.fn(), getText: vi.fn(), qs: () => '' }));
vi.mock('../src/lib/store.js', () => ({ persisted: (k, v) => ({ get: () => v, set: () => {} }), library: { get: () => ({}) }, progress: { get: () => ({}) } }));
vi.mock('../src/lib/downloads.js', () => ({ downloads: { get: () => ({}) } }));
vi.mock('../src/sources/local.js', () => ({ localCfg: { get: () => ({}) } }));
const { booksInList, bookForQuote, pagesOf, booksInText, pageBooks, linkTitle } = await import('../src/lib/findbooks.js');
const http = await import('../src/lib/http.js');

describe('find books in a pasted list', () => {
  it('reads numbered lines with "by" or a dash, drops repeats', () => {
    const got = booksInList('1. The Salt Orchard by Mira Okafor\n2) Lanterns of Vell – Ana Reyes\n• Quiet Engines\n3. The Salt Orchard by Mira Okafor');
    expect(got).toEqual([
      { title: 'The Salt Orchard', author: 'Mira Okafor' },
      { title: 'Lanterns of Vell', author: 'Ana Reyes' },
      { title: 'Quiet Engines', author: '' },
    ]);
  });
});

describe('which book a page is from', () => {
  it('finds it by the words on the page, skipping summaries and study guides', async () => {
    http.getJson.mockResolvedValueOnce({ items: [{ volumeInfo: { title: 'Summary of The Salt Orchard', authors: ['Quick Reads'] } }, { volumeInfo: { title: 'The Salt Orchard', authors: ['Mira Okafor'] } }] });
    expect(await bookForQuote('and the orchard lay white under the salt wind as the boats came in')).toEqual({ title: 'The Salt Orchard', author: 'Mira Okafor' });
  });
  it('null when nothing is found', async () => {
    http.getJson.mockResolvedValue({ items: [] });
    expect(await bookForQuote('a few words that are in no book at all here')).toBe(null);
  });
});

describe('how many pages the book has', () => {
  it('the middle of the editions listed, ignoring other books and tiny ones', async () => {
    http.getJson.mockResolvedValueOnce({ items: [{ volumeInfo: { title: 'Right Thing, Right Now', pageCount: 288 } }, { volumeInfo: { title: 'Right Thing, Right Now (Large Print)', pageCount: 410 } }, { volumeInfo: { title: 'Right Thing, Right Now', pageCount: 304 } }, { volumeInfo: { title: 'Ego Is the Enemy', pageCount: 256 } }, { volumeInfo: { title: 'Right Thing, Right Now', pageCount: 12 } }] });
    expect(await pagesOf('Right Thing, Right Now', 'Ryan Holiday')).toBe(304);
  });
});

describe('a shared link (without AI)', () => {
  it('never gives back the link itself as a book', async () => {
    http.getText.mockResolvedValueOnce('<html><head><title>Best books</title></head><body><p>Our picks</p><li>Dune by Frank Herbert</li></body></html>');
    const r = await booksInText('Look at this https://example.com/best-books');
    expect(r.books.map((b) => b.title)).toEqual(['Dune']);
    expect(booksInList('https://example.com/x\nDune by Frank Herbert').map((b) => b.title)).toEqual(['Dune']);
  });
  it("reads the page's own book data (schema.org, og:title)", () => {
    const ld = '<script type="application/ld+json">{"@type":"Book","name":"Atomic Habits","author":{"@type":"Person","name":"James Clear"}}</script>';
    expect(pageBooks(ld)).toEqual([{ title: 'Atomic Habits', author: 'James Clear' }]);
    expect(pageBooks('<meta property="og:title" content="Dune by Frank Herbert | Goodreads">')).toEqual([{ title: 'Dune', author: 'Frank Herbert' }]);
  });
  it("a page that won't open: the words shared with it, else the link's own name", async () => {
    http.getText.mockRejectedValueOnce(new Error('HTTP 403'));
    expect((await booksInText('Educated by Tara Westover https://x.com/p/1')).books).toEqual([{ title: 'Educated', author: 'Tara Westover' }]);
    http.getText.mockRejectedValueOnce(new Error('HTTP 403'));
    expect((await booksInText('https://www.amazon.com/Atomic-Habits-James-Clear/dp/0735211299')).books[0].title).toBe('Atomic Habits James Clear');
    expect(linkTitle('https://www.goodreads.com/book/show/44767458-dune')).toBe('dune');
  });
});
