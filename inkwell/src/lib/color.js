import { hashHue } from './format.js';

const memo = new Map();

// Extract a vivid average colour from a cover image. Falls back to a title-derived hue
// when the image can't be read (no CORS, missing cover, ...).
export function coverColor(src, seed = '', retry = null) {
  const fallback = `hsl(${hashHue(seed || src || '')} 78% 48%)`;
  if (!src) return Promise.resolve(fallback);
  if (memo.has(src)) return memo.get(src);
  const p = new Promise((resolve) => {
    const img = new Image();
    img.crossOrigin = 'anonymous';
    img.decoding = 'async';
    // Unreadable (a cover host without CORS): `retry` fetches the picture another way once.
    const done = (c) => {
      if (c || !retry) return resolve(c || fallback);
      const again = retry;
      retry = null;
      again()
        .then((data) => (data && data !== src ? coverColor(data, seed) : fallback))
        .catch(() => fallback)
        .then(resolve);
    };
    img.onload = () => {
      try {
        const c = document.createElement('canvas');
        const n = 24;
        c.width = c.height = n;
        const ctx = c.getContext('2d', { willReadFrequently: true });
        ctx.drawImage(img, 0, 0, n, n);
        const d = ctx.getImageData(0, 0, n, n).data;
        // The cover's main colour, not an average (orange + blue averaged to grey-brown):
        // pixels are grouped by hue, weighted by how colourful they are, and the biggest
        // group wins. A cover with almost no colour falls back to the plain average.
        const bins = Array.from({ length: 18 }, () => ({ r: 0, g: 0, b: 0, w: 0 }));
        let r = 0, g = 0, b = 0, w = 0;
        for (let i = 0; i < d.length; i += 4) {
          const R = d[i], G = d[i + 1], B = d[i + 2];
          const max = Math.max(R, G, B), min = Math.min(R, G, B);
          const sat = max ? (max - min) / max : 0;
          const weight = 0.15 + sat * sat * 3 * (max > 40 && max < 245 ? 1 : 0.2);
          r += R * weight; g += G * weight; b += B * weight; w += weight;
          if (sat < 0.25 || max < 40) continue;
          const dd = max - min;
          let h = max === R ? ((G - B) / dd) % 6 : max === G ? (B - R) / dd + 2 : (R - G) / dd + 4;
          h = ((h * 60) + 360) % 360;
          const bin = bins[Math.floor(h / 20) % 18];
          const bw = sat * sat * (max / 255);
          bin.r += R * bw; bin.g += G * bw; bin.b += B * bw; bin.w += bw;
        }
        const top = bins.reduce((a, x) => (x.w > a.w ? x : a), bins[0]);
        if (top.w > 1.5) {
          r = top.r; g = top.g; b = top.b; w = top.w;
        }
        done(vivid(r / w, g / w, b / w));
      } catch {
        done(null);
      }
    };
    img.onerror = () => done(null);
    setTimeout(() => done(null), 6000);
    img.src = src;
  });
  memo.set(src, p);
  return p;
}

function vivid(r, g, b) {
  r /= 255; g /= 255; b /= 255;
  const max = Math.max(r, g, b), min = Math.min(r, g, b);
  let h = 0;
  const l = (max + min) / 2;
  const d = max - min;
  let s = d ? d / (1 - Math.abs(2 * l - 1)) : 0;
  if (d) {
    if (max === r) h = ((g - b) / d) % 6;
    else if (max === g) h = (b - r) / d + 2;
    else h = (r - g) / d + 4;
  }
  h = Math.round(h * 60 + 360) % 360;
  // Rich and bright, not washed out: a grey-ish cover still gives a deep, saturated colour.
  s = Math.min(1, Math.max(0.62, s * 1.6));
  const L = Math.min(0.56, Math.max(0.4, l));
  return `hsl(${h} ${Math.round(s * 100)}% ${Math.round(L * 100)}%)`;
}
