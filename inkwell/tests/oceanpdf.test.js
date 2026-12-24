import { describe, it, expect } from 'vitest';
import { cleanHits, oceanTitle } from '../src/lib/oceanpdf.js';

describe('OceanofPDF results', () => {
  it('cleans titles and reads formats', () => {
    expect(oceanTitle('[PDF] [EPUB] Project Hail Mary &#8211; Deluxe Download')).toBe('Project Hail Mary – Deluxe');
    const [h] = cleanHits([{ id: 1, title: '[PDF] [EPUB] Dune Download', url: 'https://www.oceanofpdf.com/x/', cover: 'https://oceanofpdf.com/c.jpg', author: 'Frank Herbert' }]);
    expect(h).toMatchObject({ title: 'Dune', formats: ['PDF', 'EPUB'], author: 'Frank Herbert', cover: 'https://oceanofpdf.com/c.jpg' });
  });
  it('drops links to other sites and bad covers', () => {
    const out = cleanHits([
      { title: 'A', url: 'https://evil.example/oceanofpdf.com' },
      { title: 'B', url: 'http://oceanofpdf.com/b' },
      { title: 'C', url: 'https://oceanofpdf.com/c', cover: 'javascript:alert(1)' },
    ]);
    expect(out.map((x) => x.title)).toEqual(['C']);
    expect(out[0].cover).toBe('');
  });
  it('copes with nothing', () => {
    expect(cleanHits(null)).toEqual([]);
  });
});

import { oceanMatches, mainOceanTitle } from '../src/lib/oceanpdf.js';
describe('OceanofPDF copies of a book', () => {
  const items = [
    { url: 'https://oceanofpdf.com/1', title: 'Project Hail Mary', author: 'Andy Weir' },
    { url: 'https://oceanofpdf.com/2', title: 'Project Hail Mary', author: 'Someone Else' },
    { url: 'https://oceanofpdf.com/authors/andy-weir/3/', title: 'The Martian', author: '' },
    { url: 'https://oceanofpdf.com/authors/dorthe-nors/5/', title: '[PDF] [EPUB] Range Download', author: '' },
    { url: 'https://oceanofpdf.com/6', title: 'Live Range', author: '' },
    { url: 'https://oceanofpdf.com/4', title: 'Hail', author: '' },
  ];
  it('matches the main title and the author', () => {
    expect(oceanMatches('Project Hail Mary: A Novel', 'Andy Weir', items).map((x) => x.url)).toEqual(['https://oceanofpdf.com/1']);
    expect(oceanMatches('The Martian', 'Andy Weir', items).map((x) => x.url)).toEqual(['https://oceanofpdf.com/authors/andy-weir/3/']);
    expect(oceanMatches('Range', 'David Epstein', items)).toEqual([]);
    expect(oceanMatches('Range', 'Dorthe Nors', items).map((x) => x.url)).toEqual(['https://oceanofpdf.com/authors/dorthe-nors/5/']);
  });
  it('main title drops subtitles', () => {
    expect(mainOceanTitle('Dune (Dune Chronicles, Book 1)')).toBe('Dune');
    expect(mainOceanTitle('Atomic Habits: An Easy Way')).toBe('Atomic Habits');
  });
});

import { oceanFileBook } from '../src/lib/oceanpdf.js';
describe('OceanofPDF downloaded file', () => {
  const drb = (r, file, b) => ({ title: b.title, ebookFile: file, ebookUrl: r.link });
  it('makes a reader book from an EPUB', () => {
    const b = oceanFileBook({ path: '/data/x/ocean/Friends.epub', name: 'Friends.epub', format: 'EPUB', title: 'Friends, Lovers, and the Big Terrible Thing', size: '1234' }, drb);
    expect(b.title).toBe('Friends, Lovers, and the Big Terrible Thing');
    expect(b.ebookFile).toMatchObject({ format: 'EPUB', size: 1234, name: 'Friends.epub' });
  });
  it('refuses anything else', () => {
    expect(oceanFileBook({ path: '/x.bin', format: 'BIN' }, drb)).toBe(null);
  });
});

import { oceanFormatsOf, oceanKey } from '../src/lib/oceanpdf.js';
describe('OceanofPDF rows', () => {
  it('one row per format, EPUB first; both when unknown', () => {
    expect(oceanFormatsOf({ formats: ['PDF', 'EPUB'] })).toEqual(['EPUB', 'PDF']);
    expect(oceanFormatsOf({ formats: ['PDF'] })).toEqual(['PDF']);
    expect(oceanFormatsOf({ formats: [] })).toEqual(['EPUB', 'PDF']);
  });
  it('keys a saved copy by page and format', () => {
    expect(oceanKey({ url: 'https://oceanofpdf.com/a/' }, 'epub')).toBe('https://oceanofpdf.com/a/#EPUB');
  });
});

import { oceanSearched, quietSearch } from '../src/lib/oceanpdf.js';
describe('OceanofPDF hidden search', () => {
  it('does nothing outside a private Android build', async () => {
    quietSearch('dune');
    await new Promise((r) => setTimeout(r, 1700));
    expect(oceanSearched.get().dune).toBeUndefined();
  });
});

import { surnameOf } from '../src/lib/oceanpdf.js';
describe('OceanofPDF author', () => {
  it('surname either way round', () => {
    expect(surnameOf('David Epstein')).toBe('epstein');
    expect(surnameOf('Epstein, David')).toBe('epstein');
    expect(surnameOf('Neil Gaiman & Terry Pratchett')).toBe('gaiman');
  });
  it('finds Range by David Epstein, not the other Ranges', () => {
    const items = [
      { url: 'https://oceanofpdf.com/authors/david-epstein/pdf-epub-range-download/', title: 'Range: Why Generalists Triumph in a Specialized World', author: 'David Epstein' },
      { url: 'https://oceanofpdf.com/authors/dorthe-nors/pdf-epub-range-download/', title: 'Range', author: '' },
      { url: 'https://oceanofpdf.com/x/', title: 'Live Range', author: '' },
    ];
    expect(oceanMatches('Range', 'Epstein, David', items).map((x) => x.author)).toEqual(['David Epstein']);
  });
});
