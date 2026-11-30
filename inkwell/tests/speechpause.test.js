import { test } from 'node:test';
import assert from 'node:assert/strict';
import { quietGaps, pauseBefore } from '../src/lib/speechpause.js';

// 20 ms steps: speech (-18 dB) with breaths (-55 dB) where `q` says.
const make = (secs, quiet, start = 100) => {
  const db = [];
  for (let i = 0; i < secs * 50; i++) {
    const t = i / 50;
    db.push(quiet.some(([a, b]) => t >= a && t < b) ? -55 : -18 + ((i * 7) % 5));
  }
  return { start, step: 0.02, db };
};

test('finds the breaths between sentences', () => {
  const g = quietGaps(make(10, [[2, 2.4], [6, 6.1], [7, 7.5]]));
  assert.equal(g.length, 2); // the 0.1 s one is too short
  assert.ok(Math.abs(g[0].from - 102) < 0.03 && Math.abs(g[0].to - 102.4) < 0.03);
});

test('starts just before the voice after the last breath', () => {
  const lv = make(10, [[2, 2.4], [7, 7.5]]);
  assert.equal(pauseBefore(lv, 109), 107.42);
  assert.equal(pauseBefore(lv, 107.2), 107); // inside the gap: its start
  assert.equal(pauseBefore(lv, 104), 102.32);
});

test('never goes back further than asked', () => {
  const lv = make(10, [[2, 2.4]]);
  assert.equal(pauseBefore(lv, 109, { back: 4 }), null);
  assert.equal(pauseBefore(lv, 105, { back: 4 }), 102.32);
});

test('music or a flat recording: no change', () => {
  assert.equal(pauseBefore({ start: 0, step: 0.02, db: Array(500).fill(-20) }, 9), null);
  assert.equal(pauseBefore({ start: 0, step: 0.02, db: [] }, 9), null);
});
