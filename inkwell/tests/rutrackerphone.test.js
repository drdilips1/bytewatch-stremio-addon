// RuTracker searched from the phone when its worker is refused: which addon it stands in for, and
// the author read from a RuTracker title.
import { describe, it, expect } from 'vitest';
import { authorOf, isRutracker } from '../src/sources/rutracker.js';

describe('RuTracker from the phone', () => {
  it('stands in only for the RuTracker addon', () => {
    expect(isRutracker({ manifest: { id: 'rutracker-english-audiobooks' } }, 'https://api.audiohubapp.com/rutracker/?q=x')).toBe(true);
    expect(isRutracker({ manifest: { id: 'knaben-audiobooks' } }, 'https://api.audiohubapp.com/knaben/audio?q=x')).toBe(false);
  });
  it('reads the Latin author', () => {
    expect(authorOf('Weir Andy - Project Hail Mary [2021, MP3]')).toBe('Weir Andy');
    expect(authorOf('Вейр Энди / Weir Andy - The Martian [2014, M4B]')).toBe('Weir Andy');
    expect(authorOf('Just a title')).toBe('');
  });
});
