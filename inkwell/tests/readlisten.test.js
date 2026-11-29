import { describe, it, expect } from 'vitest';
import { paragraphFraction } from '../src/lib/readlisten.js';

describe('read → listen from this paragraph', () => {
  it('is the share of the text before the paragraph', () => {
    expect(paragraphFraction([100, 100, 200, 600], 2)).toBeCloseTo(0.2);
    expect(paragraphFraction([100, 100, 200, 600], 3)).toBeCloseTo(0.4);
  });
  it('starts at the beginning for the first paragraph', () => {
    expect(paragraphFraction([50, 50], 0)).toBe(0);
  });
  it('never goes past the end', () => {
    expect(paragraphFraction([10], 5)).toBeLessThan(1);
  });
});

import { paragraphAt } from '../src/lib/readlisten.js';
describe('listen → read: the paragraph the narrator has reached', () => {
  it('finds the paragraph at a share of the text', () => {
    expect(paragraphAt([100, 100, 100, 100], 0)).toBe(0);
    expect(paragraphAt([100, 100, 100, 100], 0.3)).toBe(1);
    expect(paragraphAt([100, 100, 100, 100], 0.99)).toBe(3);
    expect(paragraphAt([100, 300], 0.5)).toBe(1);
    expect(paragraphAt([], 0.5)).toBe(0);
  });
});
