// A source whose request neither ends nor fails no longer keeps a book's search (and its
// "Looking…") going for ever: after SOURCE_DEADLINE it counts as not answering.
import { describe, it, expect, vi } from 'vitest';
const mem = (v) => {
  let val = v;
  return { get: () => val, set: (x) => (val = typeof x === 'function' ? x(val) : x), patch: (p) => (val = { ...val, ...p }), subscribe: () => () => {} };
};
const addon = { kind: 'source', manifest: { id: 'hang', name: 'Hangs', adapters: { source: { request: { method: 'GET', url: 'https://hang.example/s?q={QUERY}' }, response: { results: 'results', fields: { title: 'title' } } } } } };
vi.mock('@capacitor/core', () => ({ Capacitor: { getPlatform: () => 'web', isNativePlatform: () => false, isPluginAvailable: () => false }, registerPlugin: () => ({}) }));
vi.mock('../src/lib/http.js', () => ({ getJson: () => new Promise(() => {}), sendJson: () => new Promise(() => {}), getText: () => new Promise(() => {}), qs: () => '' }));
vi.mock('../src/lib/store.js', () => ({ addons: mem([addon]), persisted: (k, v) => mem(v), library: mem({}), settings: mem({}) }));
vi.mock('../src/lib/report.js', () => ({ logError: () => {}, redact: (s) => s }));
vi.mock('../src/sources/debrid.js', () => ({ infoHash: () => '', torboxCached: async () => new Set() }));

describe('a source that never answers', () => {
  it('stops the search after the deadline, saying it did not answer', async () => {
    vi.useFakeTimers();
    const { searchSources, SOURCE_DEADLINE } = await import('../src/sources/sourceaddons.js');
    const said = [];
    let finished = false;
    searchSources({ title: 'Dracula', author: 'Bram Stoker' }, (name, results, error) => said.push([name, results.length, error?.message])).then(() => (finished = true));
    await vi.advanceTimersByTimeAsync(SOURCE_DEADLINE - 1000);
    expect(finished).toBe(false);
    await vi.advanceTimersByTimeAsync(2000);
    expect(finished).toBe(true);
    expect(said.at(-1)).toEqual(['Hangs', 0, "didn't answer in time"]);
    vi.useRealTimers();
  });
});
