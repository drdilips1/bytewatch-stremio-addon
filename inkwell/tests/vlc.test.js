import { describe, it, expect, vi } from 'vitest';

vi.mock('@capacitor/core', () => ({ Capacitor: { getPlatform: () => 'ios', isNativePlatform: () => true, isPluginAvailable: () => false }, registerPlugin: () => ({}) }));

describe('Play in VLC (iPhone, Parable)', () => {
  it('only Parable copies go to VLC', async () => {
    const { playsInVlc } = await import('../src/lib/vlc.js');
    expect(playsInVlc({ source: 'par', uid: 'par:1' })).toBe(true);
    expect(playsInVlc({ uid: 'par:2' })).toBe(true);
    expect(playsInVlc({ source: 'fla', uid: 'fla:x' })).toBe(false);
  });
  it('builds VLC’s stream link with the audio address encoded', async () => {
    const { vlcLink } = await import('../src/lib/vlc.js');
    expect(vlcLink('https://a.xyz/api/audio/12?x=1&y=2')).toBe('vlc-x-callback://x-callback-url/stream?url=https%3A%2F%2Fa.xyz%2Fapi%2Faudio%2F12%3Fx%3D1%26y%3D2');
  });
});
