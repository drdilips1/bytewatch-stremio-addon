// RuTracker English Audiobooks — the rutracker worker (rutracker.dilip-aiims.workers.dev), reached
// through api.audiohubapp.com/rutracker/.
//
// 1.5.0 (27 Dec): one login, kept. 1.4.0 logged in to RuTracker before EVERY search; RuTracker
// then refused the login (HTTP 403 — a captcha on the account, or Cloudflare's addresses blocked),
// and every search failed. Now:
//   1. RUTRACKER_COOKIE (optional secret): your own browser's login cookie (bb_session=…), copied
//      from rutracker.org after you log in there yourself. Used first; no login from here at all.
//   2. Otherwise the session from the last login, kept (KV binding SESSION if there is one, else
//      Cloudflare's cache) for 7 days and reused.
//   3. A login only when neither works, and once more if RuTracker says the kept session ended.
// A refused login says why (captcha / wrong password / refused) instead of "no session cookies".

const VERSION = "1.5.0";
const SOURCE = "RuTracker English Audiobooks";
const BASE_URL = "https://rutracker.org/forum";
const FORUM_ID = "1501";
const MAX_RESULTS = 30;
const TOPIC_BATCH_SIZE = 5;
const SESSION_DAYS = 7;
const SESSION_KEY = "https://rutracker-session.internal/v1";

const HEADERS = {
  "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/130.0 Safari/537.36",
  "Accept-Language": "en-US,en;q=0.9",
  "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
};

function corsHeaders() {
  return {
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Methods": "GET, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type",
    "Content-Type": "application/json; charset=utf-8"
  };
}

function json(data, status = 200) {
  return new Response(JSON.stringify(data, null, 2), {
    status,
    headers: corsHeaders()
  });
}

async function readHTML(response) {
  const bytes = new Uint8Array(await response.arrayBuffer());
  const contentType = response.headers.get("content-type") || "";
  const charset = contentType.match(/charset\s*=\s*["']?([^;"'\s]+)/i);
  const encoding = charset ? charset[1].toLowerCase() : "windows-1251";

  try {
    return new TextDecoder(encoding).decode(bytes);
  } catch {
    return new TextDecoder("windows-1251").decode(bytes);
  }
}

function decodeHTML(value = "") {
  return value
    .replace(/&amp;/gi, "&")
    .replace(/&quot;/gi, '"')
    .replace(/&#39;|&apos;/gi, "'")
    .replace(/&nbsp;|&#160;/gi, " ")
    .replace(/&lt;/gi, "<")
    .replace(/&gt;/gi, ">")
    .replace(/&#(\d+);/g, (_, n) => String.fromCodePoint(Number(n)))
    .replace(/&#x([0-9a-f]+);/gi, (_, n) => String.fromCodePoint(parseInt(n, 16)));
}

function cleanText(value = "") {
  return decodeHTML(value.replace(/<[^>]*>/g, " "))
    .replace(/[\u00a0\s]+/g, " ")
    .trim();
}

function getCookies(response) {
  let cookies = [];

  if (typeof response.headers.getSetCookie === "function") {
    cookies = response.headers.getSetCookie();
  } else {
    const cookie = response.headers.get("set-cookie");
    if (cookie) cookies = [cookie];
  }

  return cookies
    .map(cookie => cookie.split(";")[0])
    .filter(Boolean);
}

function mergeCookies(oldCookies, response) {
  const map = new Map();

  for (const cookie of [...oldCookies, ...getCookies(response)]) {
    const index = cookie.indexOf("=");
    if (index < 0) continue;

    const name = cookie.slice(0, index);
    map.set(name, cookie);
  }

  return [...map.values()];
}

// ---- the kept session ------------------------------------------------------------------------

/** Your browser's cookie from the RUTRACKER_COOKIE secret: "bb_session=…" (or just its value, or a whole Cookie header). */
function cookieFromSecret(env) {
  const raw = String(env.RUTRACKER_COOKIE || "").trim().replace(/^cookie:\s*/i, "");
  if (!raw) return null;
  const parts = raw.includes("=") ? raw.split(/;\s*/).filter(p => p.includes("=")) : [`bb_session=${raw}`];
  return parts.length ? parts : null;
}

async function loadKept(env) {
  try {
    if (env.SESSION) {
      const v = await env.SESSION.get("rutracker");
      return v ? JSON.parse(v) : null;
    }
    const hit = await caches.default.match(SESSION_KEY);
    return hit ? await hit.json() : null;
  } catch {
    return null;
  }
}

async function saveKept(env, cookies) {
  const data = JSON.stringify(cookies);
  const ttl = SESSION_DAYS * 86400;
  try {
    if (env.SESSION) return await env.SESSION.put("rutracker", data, { expirationTtl: ttl });
    await caches.default.put(SESSION_KEY, new Response(data, { headers: { "Content-Type": "application/json", "Cache-Control": `max-age=${ttl}` } }));
  } catch {}
}

async function forgetKept(env) {
  try {
    if (env.SESSION) return await env.SESSION.delete("rutracker");
    await caches.default.delete(SESSION_KEY);
  } catch {}
}

/** A session to search with: { cookies, from: "secret" | "kept" | "login" }. */
async function session(env) {
  const own = cookieFromSecret(env);
  if (own) return { cookies: own, from: "secret" };
  const kept = await loadKept(env);
  if (Array.isArray(kept) && kept.length) return { cookies: kept, from: "kept" };
  const cookies = await login(env);
  await saveKept(env, cookies);
  return { cookies, from: "login" };
}

async function login(env) {
  if (!env.RUTRACKER_USER || !env.RUTRACKER_PASS) {
    throw new Error("Missing RUTRACKER_USER or RUTRACKER_PASS secret (or set RUTRACKER_COOKIE).");
  }

  const body = new URLSearchParams({
    login_username: env.RUTRACKER_USER,
    login_password: env.RUTRACKER_PASS,
    login: "Вход",
    redirect: "index.php"
  });

  const response = await fetch(`${BASE_URL}/login.php`, {
    method: "POST",
    headers: {
      ...HEADERS,
      "Content-Type": "application/x-www-form-urlencoded",
      "Referer": `${BASE_URL}/login.php`
    },
    body,
    redirect: "manual"
  });

  const cookies = mergeCookies([], response);

  if (!cookies.some(c => /^bb_session=/i.test(c))) {
    // Why it was refused, from the page RuTracker sent back.
    let page = "";
    try {
      page = await readHTML(response);
    } catch {}
    const why = /cap_sid|cap_code|captcha/i.test(page)
      ? "RuTracker wants a captcha for this account — log in once on rutracker.org yourself, or set the RUTRACKER_COOKIE secret"
      : /неверн|wrong|incorrect|invalid/i.test(page)
        ? "RuTracker says the user name or password is wrong"
        : `RuTracker refused the login (HTTP ${response.status}) — set the RUTRACKER_COOKIE secret from your browser`;
    throw new Error(why + ".");
  }

  return cookies;
}

/** RuTracker's answer is its login page: the session isn't valid (any more). */
class SignedOut extends Error {}

async function searchRuTracker(query, cookies) {
  const body = new URLSearchParams();
  body.append("f[]", FORUM_ID);
  body.append("nm", query);
  body.append("o", "10");
  body.append("s", "2");

  const response = await fetch(`${BASE_URL}/tracker.php`, {
    method: "POST",
    headers: {
      ...HEADERS,
      "Content-Type": "application/x-www-form-urlencoded",
      "Cookie": cookies.join("; "),
      "Referer": `${BASE_URL}/tracker.php`
    },
    body,
    redirect: "follow"
  });

  if (!response.ok) {
    throw new Error(`RuTracker search failed: HTTP ${response.status}`);
  }

  const html = await readHTML(response);

  if (
    /login_username|login_password/i.test(html) &&
    !/viewtopic\.php\?t=/i.test(html)
  ) {
    throw new SignedOut("RuTracker session expired or authentication failed.");
  }

  return html;
}

// Parses a size string using binary units.
function parseSize(text) {
  if (!text) return 0;

  const match = text.match(
    /([\d][\d\s.,]*)\s*(KiB|MiB|GiB|TiB|KB|MB|GB|TB|байт|байта|байтов|B)/i
  );

  if (!match) return 0;

  let numberText = match[1].trim().replace(/\s/g, "");

  if (numberText.includes(",") && !numberText.includes(".")) {
    numberText = numberText.replace(",", ".");
  } else {
    numberText = numberText.replace(/,/g, "");
  }

  const value = Number(numberText);

  if (!Number.isFinite(value) || value <= 0) return 0;

  const unit = match[2].toUpperCase();

  const multipliers = {
    B: 1,
    "БАЙТ": 1,
    "БАЙТА": 1,
    "БАЙТОВ": 1,
    KIB: 1024,
    KB: 1024,
    MIB: 1024 ** 2,
    MB: 1024 ** 2,
    GIB: 1024 ** 3,
    GB: 1024 ** 3,
    TIB: 1024 ** 4,
    TB: 1024 ** 4
  };

  return Math.round(value * multipliers[unit]);
}

// Extracts size ONLY from the verified RuTracker topic statistics table.
function extractSize(html) {
  if (!html) return 0;

  const statsTable = html.match(
    /<table\b[^>]*\bid=["']t-tor-stats["'][^>]*>([\s\S]*?)<\/table>/i
  );

  if (!statsTable) return 0;

  const cell = statsTable[1].match(
    /<td\b[^>]*class=["'][^"']*\bborderless\b[^"']*\bbCenter\b[^"']*\bpad_8\b[^"']*["'][^>]*>([\s\S]*?)<\/td>/i
  );

  if (!cell) return 0;

  const cellText = cleanText(cell[1]);

  const labelledSize = cellText.match(
    /(?:Размер|Size)\s*:\s*([\d][\d\s.,]*)\s*(KiB|MiB|GiB|TiB|KB|MB|GB|TB|байт|байта|байтов|B)\b/i
  );

  if (!labelledSize) return 0;

  return parseSize(`${labelledSize[1]} ${labelledSize[2]}`);
}

function extractSeeders(row, cells) {
  const match = row.match(
    /class=["'][^"']*(?:seed|seeders)[^"']*["'][^>]*>\s*([\d,]+)/i
  );

  if (match) {
    return Number(match[1].replace(/,/g, ""));
  }

  const numbers = cells
    .map(value => value.replace(/[,\s]/g, ""))
    .filter(value => /^\d+$/.test(value))
    .map(Number);

  return numbers.length ? numbers[numbers.length - 1] : 0;
}

function extractRows(html) {
  const rows = html.match(/<tr\b[\s\S]*?<\/tr>/gi) || [];
  const results = [];

  for (const row of rows) {
    const links = [...row.matchAll(
      /<a\b[^>]*href=["']([^"']*viewtopic\.php\?t=(\d+)[^"']*)["'][^>]*>([\s\S]*?)<\/a>/gi
    )];

    if (!links.length) continue;

    const link = links.find(item =>
      /t-title|topic|torTopic/i.test(item[1] + item[3])
    ) || links[0];

    const title = cleanText(link[3]);
    const topicId = link[2];

    if (
      !title ||
      results.some(item => item.topicId === topicId)
    ) {
      continue;
    }

    const cells = [...row.matchAll(
      /<td\b[^>]*>([\s\S]*?)<\/td>/gi
    )].map(item => cleanText(item[1]));

    const magnetMatch = row.match(/magnet:[^"'<> ]+/i);

    results.push({
      topicId,
      title,
      sourceUrl: `${BASE_URL}/viewtopic.php?t=${topicId}`,
      magnetUrl: magnetMatch ? decodeHTML(magnetMatch[0]) : "",
      seeders: extractSeeders(row, cells),
      sizeBytes: 0
    });
  }

  return results.slice(0, MAX_RESULTS);
}

function extractMagnet(html) {
  const match = html.match(/href=["'](magnet:[^"']+)["']/i);
  return match ? decodeHTML(match[1]) : "";
}

function extractInfoHash(magnet) {
  const match = magnet.match(
    /xt=urn:btih:([a-f0-9]{40}|[a-z2-7]{32})/i
  );

  return match ? match[1].toUpperCase() : "";
}

// Prefer the English/Latin author when both English and Russian are present.
function extractAuthor(title) {
  let value = title
    .replace(/^\[[^\]]{1,40}\]\s*/, "")
    .trim();

  const separators = [
    /\s+-\s+/,
    /\s+–\s+/,
    /\s+—\s+/
  ];

  let candidate = "";

  for (const separator of separators) {
    const parts = value.split(separator);

    if (parts.length > 1) {
      candidate = parts[0].trim();
      break;
    }
  }

  // Handle titles where a Russian author is followed directly by an English title.
  if (!candidate) {
    const transition = value.match(
      /^(.+?[\u0400-\u04FF])\s+(?=[A-Z][a-z])/u
    );

    if (transition) {
      candidate = transition[1].trim();
    }
  }

  if (!candidate) return "";

  candidate = candidate
    .replace(/\[[^\]]*\]/g, "")
    .replace(/\([^)]*\)/g, "")
    .trim();

  if (candidate.includes("/")) {
    const parts = candidate.split("/").map(part => part.trim());
    const latinPart = parts.find(part => /[A-Za-z]/.test(part));

    if (latinPart) candidate = latinPart;
  }

  // If the author is written "Rowling Joanne", retain the source spelling.
  // The narrator normalizer below handles known reversed narrator names.
  return candidate.replace(/\s+/g, " ").trim();
}

const NARRATOR_ALIASES = {
  "Stephen Fry": ["Stephen Fry", "Fry Stephen"],
  "Jim Dale": ["Jim Dale", "Dale Jim"],
  "Eneasz Brodski": ["Eneasz Brodski", "Brodski Eneasz"],
  "Daniel Fers": ["Daniel Fers", "Fers Daniel"],
  "Ryan Dalusung": ["Ryan Dalusung", "Dalusung Ryan"],
  "Jim Broadbent": ["Jim Broadbent", "Broadbent Jim"],
  "Michael Gambon": ["Michael Gambon", "Gambon Michael"],
  "Rob Inglis": ["Rob Inglis", "Inglis Rob"],
  "Andy Serkis": ["Andy Serkis", "Serkis Andy"],
  "Martin Freeman": ["Martin Freeman", "Freeman Martin"],
  "Steven Pacey": ["Steven Pacey", "Pacey Steven"],
  "Simon Vance": ["Simon Vance", "Vance Simon"],
  "Richard Armitage": ["Richard Armitage", "Armitage Richard"],
  "Neil Gaiman": ["Neil Gaiman", "Gaiman Neil"],
  "Frank Muller": ["Frank Muller", "Muller Frank"],
  "Michael Kramer": ["Michael Kramer", "Kramer Michael"],
  "Katherine Kellgren": ["Katherine Kellgren", "Kellgren Katherine"],
  "Davina Porter": ["Davina Porter", "Porter Davina"],
  "Bahni Turpin": ["Bahni Turpin", "Turpin Bahni"],
  "Ray Porter": ["Ray Porter", "Porter Ray"]
};

function normalizeNarrator(value) {
  const normalized = value
    .replace(/\s+/g, " ")
    .replace(/[()[\]]/g, "")
    .trim();

  for (const [canonical, aliases] of Object.entries(NARRATOR_ALIASES)) {
    if (aliases.some(alias =>
      alias.toLowerCase() === normalized.toLowerCase()
    )) {
      return canonical;
    }
  }

  return normalized;
}

function extractNarrator(title) {
  for (const [canonical, aliases] of Object.entries(NARRATOR_ALIASES)) {
    for (const alias of aliases) {
      const escaped = alias.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");

      if (new RegExp(`\\b${escaped}\\b`, "i").test(title)) {
        return canonical;
      }
    }
  }

  const explicit = title.match(
    /(?:Narrated by|Read by|Narrator|Читает)\s*[:\-]?\s*([A-Z][A-Za-z.' -]{2,50})/i
  );

  if (explicit) {
    return normalizeNarrator(explicit[1]);
  }

  const bracket = title.match(/\[([^\]]+)\]/g) || [];

  for (const item of bracket) {
    const content = item.slice(1, -1);

    if (
      /\b(?:19|20)\d{2}\b/.test(content) ||
      /\b(?:MP3|FLAC|M4B|AAC|kbps)\b/i.test(content)
    ) {
      const names = content.split(/[,;]/);

      for (const name of names) {
        const candidate = name.trim();

        if (
          /^[A-Z][a-z]+(?:\s+[A-Z][a-z]+){1,3}$/.test(candidate) &&
          !/^(?:MP3|FLAC|English|Russian)$/i.test(candidate)
        ) {
          return normalizeNarrator(candidate);
        }
      }
    }
  }

  return "";
}

function extractFormat(title) {
  const match = title.match(
    /\b(MP3|FLAC|M4B|M4A|AAC|OGG|OPUS|WAV|WMA)\b/i
  );

  return match ? match[1].toUpperCase() : "audiobook";
}

function extractMetadata(title) {
  const author = extractAuthor(title);
  const narrator = extractNarrator(title);
  const format = extractFormat(title);
  const bitrateMatch = title.match(/\b(\d{2,3})\s*kbps\b/i);

  return {
    author,
    narrator,
    format,
    bitrate: bitrateMatch ? `${bitrateMatch[1]} kbps` : ""
  };
}

// Extract a likely book-cover image from topic-page image tags.
// Intentionally ignores forum UI images, avatars, icons and trackers.
function extractCover(html) {
  if (!html) return "";

  const imageTags = [...html.matchAll(/<img\b[^>]*>/gi)];
  const candidates = [];

  for (const match of imageTags) {
    const tag = match[0];

    const srcMatch =
      tag.match(/\bdata-src=["']([^"']+)["']/i) ||
      tag.match(/\bdata-original=["']([^"']+)["']/i) ||
      tag.match(/\bsrc=["']([^"']+)["']/i);

    if (!srcMatch) continue;

    let src = decodeHTML(srcMatch[1]).trim();

    if (!src || /^(?:data:|blob:|javascript:)/i.test(src)) continue;

    if (src.startsWith("//")) {
      src = `https:${src}`;
    } else if (src.startsWith("/")) {
      src = `https://rutracker.org${src}`;
    } else if (!/^https?:\/\//i.test(src)) {
      continue;
    }

    const descriptor = `${tag} ${src}`.toLowerCase();

    if (
      /avatar|userpic|smiley|smilies|emoji|icon|button|logo|flag|tracker|spacer|pixel|banner/i.test(descriptor)
    ) {
      continue;
    }

    if (
      /rutracker\.org\/forum\/(?:images|styles|templates)\//i.test(src)
    ) {
      continue;
    }

    const widthMatch = tag.match(/\bwidth=["']?(\d+)/i);
    const heightMatch = tag.match(/\bheight=["']?(\d+)/i);

    const width = widthMatch ? Number(widthMatch[1]) : 0;
    const height = heightMatch ? Number(heightMatch[1]) : 0;

    if ((width && width < 90) || (height && height < 90)) {
      continue;
    }

    // Prefer actual book-cover image formats over unknown resources.
    const hasImageExtension = /\.(?:jpe?g|png|webp)(?:[?#]|$)/i.test(src);
    const hasImageHint = /cover|book|audiobook|image/i.test(descriptor);

    candidates.push({
      src,
      score: (hasImageExtension ? 2 : 0) + (hasImageHint ? 3 : 0) +
        ((width >= 120 || height >= 120) ? 1 : 0)
    });
  }

  candidates.sort((a, b) => b.score - a.score);

  return candidates.length ? candidates[0].src : "";
}

async function getTopicDetails(item, cookies) {
  try {
    const response = await fetch(item.sourceUrl, {
      headers: {
        ...HEADERS,
        "Cookie": cookies.join("; "),
        "Referer": `${BASE_URL}/tracker.php`
      }
    });

    if (!response.ok) return null;

    const html = await readHTML(response);

    const magnetUrl = extractMagnet(html) || item.magnetUrl;

    if (!magnetUrl) return null;

    const infoHash = extractInfoHash(magnetUrl);
    const metadata = extractMetadata(item.title);

    // Preserve the verified size extraction.
    const sizeBytes = extractSize(html);

    // A blank cover is preferable to returning a forum icon or avatar.
    const coverUrl = extractCover(html);

    return {
      id: infoHash || item.topicId,
      title: item.title,
      author: metadata.author,
      narrator: metadata.narrator,
      language: "English",
      format: metadata.format,
      bitrate: metadata.bitrate,
      sizeBytes,
      seeders: item.seeders,
      infoHash,
      magnetUrl,
      source: SOURCE,
      sourceUrl: item.sourceUrl,
      coverUrl
    };
  } catch {
    return null;
  }
}

async function processInBatches(items, cookies) {
  const results = [];

  for (let i = 0; i < items.length; i += TOPIC_BATCH_SIZE) {
    const batch = items.slice(i, i + TOPIC_BATCH_SIZE);

    const resolved = await Promise.all(
      batch.map(item => getTopicDetails(item, cookies))
    );

    results.push(...resolved.filter(Boolean));
  }

  return results;
}

/** Search with the kept session; if RuTracker says it ended, one fresh login and once more. */
async function searchWithSession(env, query) {
  let s = await session(env);
  let html;
  try {
    html = await searchRuTracker(query, s.cookies);
  } catch (e) {
    if (!(e instanceof SignedOut)) throw e;
    if (s.from === "secret") {
      throw new Error("Your RUTRACKER_COOKIE has ended — log in on rutracker.org again and copy the new bb_session.");
    }
    await forgetKept(env);
    if (s.from === "login") throw e; // a brand-new login that doesn't work: no loop
    const cookies = await login(env);
    await saveKept(env, cookies);
    s = { cookies, from: "login" };
    html = await searchRuTracker(query, s.cookies);
  }
  return { html, cookies: s.cookies, from: s.from };
}

export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") {
      return new Response(null, { headers: corsHeaders() });
    }

    const url = new URL(request.url);

    if (url.pathname === "/health") {
      const kept = await loadKept(env);
      return json({
        status: "ok",
        source: SOURCE,
        version: VERSION,
        forumId: FORUM_ID,
        maxResults: MAX_RESULTS,
        session: cookieFromSecret(env) ? "your browser cookie (RUTRACKER_COOKIE)" : Array.isArray(kept) && kept.length ? "kept from the last login" : "none yet (logs in at the next search)"
      });
    }

    const query = (url.searchParams.get("q") || "").trim();

    if (!query) {
      return json({
        source: SOURCE,
        version: VERSION,
        message: "Add a search query using ?q=Harry%20Potter",
        maxResults: MAX_RESULTS
      });
    }

    if (query.length > 150) {
      return json({ error: "Search query is too long." }, 400);
    }

    try {
      const { html, cookies, from } = await searchWithSession(env, query);
      const rows = extractRows(html);
      const results = await processInBatches(rows, cookies);

      return json({
        source: SOURCE,
        version: VERSION,
        query,
        forumId: FORUM_ID,
        session: from,
        count: results.length,
        results
      });
    } catch (error) {
      return json({
        source: SOURCE,
        version: VERSION,
        error: error.message || "Unknown error"
      }, 500);
    }
  }
};
