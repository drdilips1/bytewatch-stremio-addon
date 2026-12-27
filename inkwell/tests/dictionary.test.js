import { describe, it, expect } from 'vitest';
import { cleanWord, readEntries } from '../src/lib/dictionary.js';

describe('dictionary', () => {
  it('cleans the selected word', () => {
    expect(cleanWord('“Serendipity,”')).toBe('Serendipity');
    expect(cleanWord('(ephemeral).')).toBe('ephemeral');
    expect(cleanWord("dog's")).toBe('dog');
    expect(cleanWord("Gatsby's")).toBe('Gatsby');
  });
  it('reads Wiktionary, wanted language first, HTML stripped', () => {
    const json = {
      fr: [{ partOfSpeech: 'Noun', language: 'French', definitions: [{ definition: 'chat' }] }],
      en: [
        { partOfSpeech: 'Adjective', language: 'English', definitions: [{ definition: 'Lasting a <b>short</b> time.', examples: ['an <i>ephemeral</i> joy'] }, { definition: '' }] },
      ],
    };
    const r = readEntries(json, 'en');
    expect(r[0]).toEqual({ language: 'English', pos: 'Adjective', defs: [{ text: 'Lasting a short time.', example: 'an ephemeral joy' }] });
    expect(r[1].language).toBe('French');
    expect(readEntries(json, 'fr')[0].language).toBe('French');
    expect(readEntries(null)).toEqual([]);
  });
});

describe('dictionary pointers', () => {
  it('marks meanings that only point at another word', async () => {
    const { readEntries } = await import('../src/lib/dictionary.js');
    const [e] = readEntries({ en: [{ partOfSpeech: 'Noun', language: 'English', definitions: [{ definition: 'The state of being <a rel="mw:WikiLink" href="/wiki/interdependent" title="interdependent">interdependent</a>.' }, { definition: 'A <a href="/wiki/mutual">mutual</a> reliance between things.' }] }] });
    expect(e.defs[0].ref).toBe('interdependent');
    expect(e.defs[1].ref).toBeUndefined();
  });
});
