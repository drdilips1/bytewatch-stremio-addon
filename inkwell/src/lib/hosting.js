// Where the app's own downloads come from: app updates (latest.json + the APK), the weekly
// StoryShots list and the speech-recognition models. Cloudflare (dl.audiohubapp.com, filled
// by mac-kit/publish.sh from the Mac) is tried first, GitHub second, so updates keep coming
// when either one is down — as when the GitHub account was locked in Nov 2026.
const clean = (u) => String(u || '').replace(/\/?$/, '/');

export const CLOUDFLARE = clean(import.meta.env?.VITE_DL_BASE || 'https://dl.audiohubapp.com/');
export const GITHUB_PAGES = 'https://drdilips1.github.io/bytewatch-stremio-addon/';
/** In the order to try them. */
export const HOSTS = [CLOUDFLARE, GITHUB_PAGES];

/** The same file on each host: hosted('storyshots.json') → [cloudflare…, github…]. */
export const hosted = (path) => HOSTS.map((h) => new URL(path, h).href);

/**
 * A host's latest.json → what the updater needs, or null when it isn't usable.
 * { "version": "1.0.270", "apk": "app/Audiohub.apk", "github": "https://…/Inkwell-v1.0.270.apk" }
 * The APK link is relative to the host it came from; `?v=` stops a phone reusing an old copy.
 */
export function readLatest(j, host) {
  if (!j || !/^\d+\.\d+\.\d+$/.test(j.version || '') || !j.apk) return null;
  const url = `${new URL(j.apk, host).href}?v=${j.version}`;
  return { latest: j.version, url, altUrl: j.github || '' };
}

const num = (v) => {
  const m = /(\d+)\.(\d+)\.(\d+)/.exec(v || '');
  return m ? +m[1] * 1e8 + +m[2] * 1e4 + +m[3] : 0;
};
/** 1.0.270 is newer than 1.0.99 (numbers, not text). */
export const newerVersion = (a, b) => num(a) > num(b);

/**
 * Both hosts' answers → the newest one, with the other host's APK as the fallback link.
 * A host that wasn't updated (a build published only to Cloudflare) never hides a newer one.
 */
export function pickLatest(answers) {
  const ok = answers.filter(Boolean);
  if (!ok.length) return null;
  const best = ok.reduce((a, b) => (newerVersion(b.latest, a.latest) ? b : a));
  const twin = ok.find((x) => x !== best && x.latest === best.latest);
  return { ...best, altUrl: best.altUrl || twin?.url || '' };
}
