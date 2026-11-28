import { describe, it, expect } from 'vitest';
import { readLatest, pickLatest, newerVersion, hosted, CLOUDFLARE, GITHUB_PAGES } from '../src/lib/hosting.js';

const CF = 'https://dl.audiohubapp.com/';

describe('app update file (latest.json)', () => {
  it('makes the APK link absolute on the host it came from', () => {
    expect(readLatest({ version: '1.0.270', apk: 'app/Audiohub.apk' }, CF)).toEqual({
      latest: '1.0.270',
      url: 'https://dl.audiohubapp.com/app/Audiohub.apk?v=1.0.270',
      altUrl: '',
    });
  });
  it('ignores a broken or half-written file', () => {
    expect(readLatest(null, CF)).toBe(null);
    expect(readLatest({ version: '1.0.270' }, CF)).toBe(null);
    expect(readLatest({ version: 'dev', apk: 'a.apk' }, CF)).toBe(null);
  });
  it('compares versions as numbers', () => {
    expect(newerVersion('1.0.270', '1.0.99')).toBe(true);
    expect(newerVersion('1.0.99', '1.0.270')).toBe(false);
  });
  it('takes the newest host, so one that was not updated never hides a new build', () => {
    const cf = readLatest({ version: '1.0.271', apk: 'app/Audiohub.apk' }, CF);
    const gh = readLatest({ version: '1.0.264', apk: 'app/Audiohub.apk' }, GITHUB_PAGES);
    expect(pickLatest([gh, cf]).latest).toBe('1.0.271');
    expect(pickLatest([null, gh]).latest).toBe('1.0.264');
    expect(pickLatest([null, null])).toBe(null);
  });
  it('uses the other host as the fallback download when both have the same build', () => {
    const cf = readLatest({ version: '1.0.271', apk: 'app/Audiohub.apk' }, CF);
    const gh = readLatest({ version: '1.0.271', apk: 'app/Audiohub.apk' }, GITHUB_PAGES);
    expect(pickLatest([cf, gh]).altUrl).toBe(gh.url);
  });
});

describe('hosts', () => {
  it('tries Cloudflare first, GitHub second', () => {
    expect(hosted('storyshots.json')).toEqual([CLOUDFLARE + 'storyshots.json', GITHUB_PAGES + 'storyshots.json']);
  });
});
