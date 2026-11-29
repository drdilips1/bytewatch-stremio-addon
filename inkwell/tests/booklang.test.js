import { describe, it, expect } from 'vitest';
import { langFits, bookLang } from '../src/lib/booklang.js';

describe('ebook language for an audiobook', () => {
  it('keeps English and unmarked results for an English book, drops other languages', () => {
    expect(langFits('English [en]', 'en')).toBe(true);
    expect(langFits('', 'en')).toBe(true);
    expect(langFits('Italian [it]', 'en')).toBe(false);
    expect(langFits('it', 'en')).toBe(false);
    expect(langFits('German', 'en')).toBe(false);
    expect(langFits('English, Spanish', 'en')).toBe(true);
  });
  it('Devanagari titles are Hindi', () => {
    expect(bookLang({ title: 'गोदान' })).toBe('hi');
    expect(bookLang({ title: 'Misbehaving' })).toBe('en');
  });
});

import { ebookSourceRank } from '../src/lib/booklang.js';
describe('which ebook source first', () => {
  it('Knaben, then LibGen, then Anna’s Archive, then the rest', () => {
    const names = ["Anna's Archive", 'Mobilism', 'LibGen English EPUB', 'Knaben Ebooks'];
    expect([...names].sort((a, b) => ebookSourceRank(a) - ebookSourceRank(b))).toEqual(['Knaben Ebooks', 'LibGen English EPUB', "Anna's Archive", 'Mobilism']);
  });
});

import { isCompanion } from '../src/lib/booklang.js';
describe('summaries and guides are not the book', () => {
  it("knows Instaread's guide and the like", () => {
    expect(isCompanion("Guide to Richard H. Thaler's Misbehaving by Instaread")).toBe(true);
    expect(isCompanion('Misbehaving: The Making of Behavioral Economics')).toBe(false);
    expect(isCompanion('Summary of Atomic Habits')).toBe(true);
  });
});
