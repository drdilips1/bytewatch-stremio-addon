// Hardcover progress sync (ported from AudioYam): what goes and when.
import { describe, it, expect } from 'vitest';
import { due, syncable } from '../src/lib/hcsync.js';

describe('Hardcover sync', () => {
  const now = 1e12;
  it('sends a started book, then every 5 % at most each 10 minutes, and the finish once', () => {
    expect(due({ percent: 0.2 }, undefined, now)).toBe(true);
    expect(due({ percent: 0.005 }, undefined, now)).toBe(false);
    expect(due({ percent: 0.23 }, { pct: 0.2, at: now - 20 * 60e3 }, now)).toBe(false);
    expect(due({ percent: 0.26 }, { pct: 0.2, at: now - 5 * 60e3 }, now)).toBe(false);
    expect(due({ percent: 0.26 }, { pct: 0.2, at: now - 11 * 60e3 }, now)).toBe(true);
    expect(due({ finished: true }, { pct: 0.9, at: now }, now)).toBe(true);
    expect(due({ finished: true }, { pct: 1, finished: true, at: 0 }, now)).toBe(false);
  });
  it('books only', () => {
    expect(syncable('ab:1', { book: { title: 'Dune' }, kind: 'text' })).toBe(true);
    expect(syncable('pe:1', { book: { title: 'Episode' } })).toBe(false);
    expect(syncable('cx:1', { book: { title: 'Saga' }, kind: 'comic' })).toBe(false);
    expect(syncable('ab:2', { book: {} })).toBe(false);
  });
});

