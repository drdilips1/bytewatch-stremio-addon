// Audiohub Sources — the Cloudflare Worker behind api.audiohubapp.com.
//
// One address for the app's source addons: Knaben (audiobooks and ebooks), AudiobookBay,
// and hosted addon files for LibGen, EXTto and RuTracker (their own workers do the searching). Requests are passed on to the services; links in the answers
// are rewritten to this worker's own address, because some networks block *.workers.dev.
// AudiobookBay goes through the InkShelf proxy first and, if that refuses or finds
// nothing, is searched directly here.
//
// Deploy: Workers & Pages → audiohub → Edit code → replace everything with this file → Deploy.
// Addon links to share: https://api.audiohubapp.com/addons/<name>.json (listed at /health),
// or all of them at once: https://api.audiohubapp.com/addons/all.json
// or just the three to share (AudiobookBay, Knaben audiobooks and ebooks): https://api.audiohubapp.com/addons/starter.json
// or every audiobook one (AudiobookBay, Knaben AudioBooks, EXTto, RuTracker): https://api.audiohubapp.com/addons/audiobooks.json

const HEADERS = {
  "Content-Type": "application/json; charset=utf-8",
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, PUT, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Accept, Authorization, apikey, x-relay-headers",
  "Access-Control-Expose-Headers": "x-relay-version"
};

// ---- Web relay: /relay?url=… — for the web app (listen.audiohubapp.com), which a browser
// can't let call some services directly (they don't allow other sites' pages). Only these
// services; the request (with its own headers, e.g. a TorBox key) is passed on and the
// answer returned. Nothing is stored or logged.
const RELAY_OK = /^(api\.torbox\.app|api\.real-debrid\.com|api\.alldebrid\.com|www\.premiumize\.me|itunes\.apple\.com|openlibrary\.org|archive\.org|gutendex\.com|librivox\.org|standardebooks\.org|api\.hardcover\.app|api\.audible\.[a-z.]+|(www\.)?getstoryshots\.com|([a-z0-9-]+\.)*knaben\.(org|eu|net|cc))$/i;
// Answers kept on Cloudflare (21 Nov: 30,000 relay requests a day, half refused): good ones for
// 12 h (Knaben 1 h), a service's "no" for 1 h — the same question from many phones reaches the
// service once. Never TorBox / Real-Debrid / other account services, never anything that changes.
// Goodreads isn't passed on at all any more: it refuses Cloudflare's addresses every time.
const KEEP_HOURS = [[/^itunes\.apple\.com$/, 12], [/^openlibrary\.org$/, 12], [/^api\.audible\.[a-z.]+$/, 12], [/^api\.hardcover\.app$/, 12], [/^gutendex\.com$/, 12], [/^librivox\.org$/, 12], [/^standardebooks\.org$/, 12], [/^(www\.)?getstoryshots\.com$/, 12], [/(^|\.)knaben\.(org|eu|net|cc)$/, 1]];
export function keepHours(host, method, body = "") {
  const rule = KEEP_HOURS.find(([re]) => re.test(host));
  if (!rule) return 0;
  if (method === "GET") return rule[1];
  // Hardcover is all POSTs: only book searches and lookups, never your shelves (me) or changes.
  if (method === "POST" && /hardcover/.test(host)) return /"query"\s*:\s*"\s*query\b/.test(body) && !/\bme\s*[{(]|mutation/.test(body) ? rule[1] : 0;
  return 0;
}
const refusal = (st) => st === 429 || st === 503 || (st >= 400 && st < 500 && st !== 404);
async function keptKey(target, method, body) {
  const bytes = new TextEncoder().encode(`${method} ${target} ${body || ""}`);
  const hash = [...new Uint8Array(await crypto.subtle.digest("SHA-256", bytes))].map((b) => b.toString(16).padStart(2, "0")).join("");
  return new Request(`https://relay-kept.local/${hash}`);
}
// One address: at most 240 relay requests a minute (per Cloudflare machine; rough, but enough).
const seen = new Map();
export function tooMany(ip, now = Date.now()) {
  if (!ip) return false;
  const s = seen.get(ip);
  if (!s || now - s.from > 60e3) {
    if (seen.size > 5000) seen.clear();
    seen.set(ip, { n: 1, from: now });
    return false;
  }
  return ++s.n > 240;
}

// ---- The New York Times best sellers (/relay?nyt=lists/overview.json). The NYT key lives only
// here, as a secret named NYT_KEY (Cloudflare: this Worker → Settings → Variables and Secrets).
// Answers are kept 6 hours, so NYT is asked rarely. Only best-seller list addresses are passed on.
const NYT_PATH = /^lists\/(overview|names|current\/[a-z0-9-]+)\.json$/;
async function nyt(path, env, ctx) {
  if (!NYT_PATH.test(path)) return reply(JSON.stringify({ error: "Not a best-seller list" }), 400);
  if (!env?.NYT_KEY) return reply(JSON.stringify({ error: "No NYT key on this relay" }), 501);
  const cache = caches.default;
  const kept = new Request(`https://relay-kept.local/nyt/${path}`);
  const hit = await cache.match(kept).catch(() => null);
  if (hit) return reply(await hit.text());
  try {
    const res = await fetch(`https://api.nytimes.com/svc/books/v3/${path}?api-key=${encodeURIComponent(env.NYT_KEY)}`);
    const text = await res.text();
    if (res.ok) ctx.waitUntil(cache.put(kept, new Response(text, { headers: { "Content-Type": "application/json", "Cache-Control": "public, max-age=21600" } })).catch(() => {}));
    return reply(text, res.status);
  } catch (e) {
    return reply(JSON.stringify({ error: `Relay could not reach NYT: ${e?.message || e}` }), 502);
  }
}

async function relay(request, url, ctx) {
  if (tooMany(request.headers.get("cf-connecting-ip"))) return reply(JSON.stringify({ error: "Too many requests from this address — wait a minute" }), 429);
  let target;
  try {
    target = new URL(url.searchParams.get("url") || "");
  } catch {
    return reply(JSON.stringify({ error: "No address" }), 400);
  }
  if (target.protocol !== "https:" || !RELAY_OK.test(target.hostname)) return reply(JSON.stringify({ error: "Not a service this relay passes on" }), 403);
  let method = request.method === "POST" ? "POST" : "GET";
  let headers = {};
  let body = null;
  if (url.searchParams.get("env") === "1") {
    // One POST carrying the real request: { method, headers, body }.
    try {
      const e = JSON.parse(await request.text());
      method = String(e.method || "GET").toUpperCase();
      headers = e.headers || {};
      body = e.body ?? null;
    } catch {
      return reply(JSON.stringify({ error: "Bad request" }), 400);
    }
  } else {
    try {
      headers = JSON.parse(request.headers.get("x-relay-headers") || "{}");
    } catch {}
    const type = request.headers.get("Content-Type");
    if (type) headers["Content-Type"] = type;
    if (method !== "GET") body = await request.text();
  }
  const hours = keepHours(target.hostname, method, typeof body === "string" ? body : "");
  const cache = hours && typeof caches !== "undefined" ? caches.default : null;
  // (Your own token is part of the key: one person's refused token never answers for another.)
  const auth = Object.entries(headers || {}).find(([k]) => /^authorization$/i.test(k))?.[1] || "";
  const key = cache ? await keptKey(target.toString(), method, `${body || ""} ${auth}`) : null;
  const out = new Headers(HEADERS);
  out.set("x-relay-version", "9");
  if (key) {
    const hit = await cache.match(key).catch(() => null);
    if (hit) {
      out.set("Content-Type", hit.headers.get("Content-Type") || "application/json");
      out.set("x-relay-cache", "hit");
      return new Response(hit.body, { status: hit.status, headers: out });
    }
  }
  const up = await fetch(target.toString(), { method, headers, body: method === "GET" || method === "HEAD" ? undefined : body, redirect: "follow" });
  const type = up.headers.get("Content-Type") || "application/octet-stream";
  out.set("Content-Type", type);
  if (key && (up.ok || refusal(up.status)) && /json|xml|text/i.test(type) && Number(up.headers.get("Content-Length") || 0) < 2e6) {
    const text = await up.text();
    if (text.length < 2e6) {
      const put = cache.put(key, new Response(text, { status: up.status, headers: { "Content-Type": type, "Cache-Control": `public, max-age=${up.ok ? hours * 3600 : 3600}` } })).catch(() => {});
      if (ctx && ctx.waitUntil) ctx.waitUntil(put);
    }
    return new Response(text, { status: up.status, headers: out });
  }
  return new Response(up.body, { status: up.status, headers: out });
}

// Your own search workers, reached through this address (some networks block *.workers.dev).
// prefix -> { url, binding }: if a Service binding with that name is set on this Worker
// (Settings → Bindings), it is used — faster, and it avoids Cloudflare refusing
// worker-to-worker calls inside one account (error 1042).
const PASS = {
  libgen: { url: "https://libgenbooks.dilip-aiims.workers.dev", binding: "LIBGEN" },
  extto: { url: "https://extoaudiohub.dilip-aiims.workers.dev", binding: "EXTTO" },
  rutracker: { url: "https://rutracker.dilip-aiims.workers.dev", binding: "RUTRACKER" }
};

// Addon files, installed by pasting https://api.audiohubapp.com/addons/<name>.json in Audiohub.
// The ones in the shared starter list (/addons/starter.json).
const STARTER = ["audiobookbay", "knaben-audiobooks", "knaben-ebooks"];

const ADDONS = {
  "audiobookbay": {
    "schemaVersion": "1.0.0",
    "id": "my-audiobookbay",
    "name": "AudiobookBay",
    "version": "1.0.0",
    "description": "Audiobook search via my Audiohub Worker",
    "icon": "https://audiobookbay.lu/apple-touch-icon.png",
    "provides": [
      "source"
    ],
    "contentType": "audiobook",
    "rateLimit": {
      "requestsPerMinute": 10,
      "retryAfterMs": 6000
    },
    "matching": {
      "algorithm": "fuzzy",
      "threshold": 0.4
    },
    "adapters": {
      "source": {
        "cacheNotifyUrl": "https://api.audiohubapp.com/abb/api/debrid-notify",
        "request": {
          "method": "POST",
          "url": "https://api.audiohubapp.com/abb/api/search",
          "timeout": 30000,
          "headers": {
            "Accept": "application/json",
            "Content-Type": "application/json"
          },
          "body": {
            "title": "{TITLE}",
            "author": "{AUTHOR}",
            "limit": 20
          }
        },
        "response": {
          "type": "json",
          "resultsPath": "results",
          "mapping": {
            "title": "title",
            "author": "author",
            "narrator": "narrator",
            "magnetUrl": "magnetUrl",
            "infoHash": "infoHash",
            "sizeBytes": "sizeBytes",
            "seeders": "seeders",
            "format": "format",
            "language": "language",
            "date": "posted",
            "debridCache": "debridCache"
          }
        }
      }
    }
  },
  "knaben-audiobooks": {
    "schemaVersion": "1.0.0",
    "id": "my-knaben-audiobooks",
    "name": "Knaben AudioBooks",
    "version": "1.0.0",
    "description": "Audiobook torrent search via my Audiohub Worker",
    "icon": "https://knaben.org/favicon.ico",
    "provides": [
      "source"
    ],
    "contentType": "audiobook",
    "matching": {
      "algorithm": "fuzzy",
      "threshold": 0.6
    },
    "adapters": {
      "source": {
        "request": {
          "method": "POST",
          "url": "https://api.audiohubapp.com/knaben/audiobooks",
          "headers": {
            "Content-Type": "application/json"
          },
          "body": {
            "query": "{TITLE}",
            "search_field": "title",
            "size": 50,
            "categories": [
              1003000
            ]
          }
        },
        "response": {
          "type": "json",
          "resultsPath": "hits",
          "mapping": {
            "title": "title",
            "magnetUrl": "magnetUrl",
            "sizeBytes": "bytes",
            "seeders": "seeders",
            "infoHash": "hash"
          }
        }
      }
    }
  },
  "knaben-ebooks": {
    "schemaVersion": "1.0.0",
    "id": "my-knaben-ebooks",
    "name": "Knaben Ebooks",
    "version": "1.0.0",
    "description": "Ebook torrent search via my Audiohub Worker",
    "icon": "https://knaben.org/favicon.ico",
    "provides": [
      "source"
    ],
    "contentType": "ebook",
    "matching": {
      "algorithm": "fuzzy",
      "threshold": 0.6
    },
    "adapters": {
      "source": {
        "request": {
          "method": "POST",
          "url": "https://api.audiohubapp.com/knaben/ebooks",
          "headers": {
            "Content-Type": "application/json"
          },
          "body": {
            "query": "{TITLE}",
            "search_field": "title",
            "size": 50,
            "categories": [
              9001000,
              9000000,
              10000000
            ]
          }
        },
        "response": {
          "type": "json",
          "resultsPath": "hits",
          "mapping": {
            "title": "title",
            "magnetUrl": "magnetUrl",
            "sizeBytes": "bytes",
            "seeders": "seeders",
            "infoHash": "hash"
          }
        }
      }
    }
  },
  "libgen-epub": {
    "schemaVersion": "1.0.0",
    "id": "libgen-english-epub",
    "name": "LibGen English EPUB",
    "version": "10.8.2",
    "description": "English EPUB books from LibGen (several mirrors), with direct EPUB downloads",
    "icon": "https://libgen.gl/favicon.ico",
    "provides": ["source"],
    "contentType": "ebook",
    "adapters": {
      "source": {
        "request": {
          "method": "GET",
          "url": "https://api.audiohubapp.com/libgen/search?q={QUERY}&page=1&pages=2",
          "timeout": 30000,
          "headers": { "Accept": "application/json" }
        },
        "response": {
          "type": "json",
          "resultsPath": "results",
          "mapping": {
            "title": "title",
            "author": "author",
            "url": "downloadUrl",
            "format": "format",
            "language": "language",
            "date": "year",
            "sizeBytes": "sizeBytes",
            "description": "publisher"
          }
        }
      }
    }
  },
  "extto": {
    "schemaVersion": "1.0.0",
    "id": "extto-audiohub",
    "name": "EXTto",
    "version": "1.4.0",
    "description": "Audiobook torrent search via EXTto",
    "icon": "https://extto.org/favicon.ico",
    "provides": ["source"],
    "contentType": "audiobook",
    "rateLimit": { "requestsPerMinute": 10, "retryAfterMs": 6000 },
    "matching": { "algorithm": "fuzzy", "threshold": 0.4 },
    "adapters": {
      "source": {
        "request": {
          "method": "GET",
          "url": "https://api.audiohubapp.com/extto/extto/search?q={QUERY}",
          "timeout": 30000,
          "headers": { "Accept": "application/json" }
        },
        "response": {
          "type": "json",
          "resultsPath": "results",
          "mapping": {
            "title": "title",
            "author": "author",
            "url": "magnetUrl",
            "magnetUrl": "magnetUrl",
            "hash": "hash",
            "infoHash": "hash",
            "format": "format",
            "language": "language",
            "date": "date",
            "sizeBytes": "sizeBytes",
            "cover": "cover",
            "description": "description",
            "debridCache": "debridCache",
            "seeders": "seeders",
            "seeds": "seeds",
            "leechers": "leechers"
          }
        }
      }
    }
  },
  "rutracker-audiobooks": {
    "schemaVersion": "1.0.0",
    "id": "rutracker-english-audiobooks",
    "name": "RuTracker English Audiobooks",
    "version": "1.0.0",
    "description": "English audiobooks on RuTracker: magnets, authors, narrators, sizes and release details",
    "icon": "https://rutracker.org/favicon.ico",
    "provides": ["source"],
    "contentType": "audiobook",
    "adapters": {
      "source": {
        "request": {
          "method": "GET",
          "url": "https://api.audiohubapp.com/rutracker/?q={TITLE}",
          "headers": { "Accept": "application/json" },
          "timeout": 30000
        },
        "response": {
          "type": "json",
          "resultsPath": "results",
          "mapping": {
            "id": "id",
            "title": "title",
            "author": "author",
            "narrator": "narrator",
            "magnetUrl": "magnetUrl",
            "infoHash": "infoHash",
            "sizeBytes": "sizeBytes",
            "seeders": "seeders",
            "format": "format",
            "bitrate": "bitrate",
            "language": "language",
            "source": "source",
            "sourceUrl": "sourceUrl",
            "coverUrl": "coverUrl"
          }
        }
      }
    }
  }
};

// ---- Account sync: /sync/… — each person's app data, ENCRYPTED ON THEIR PHONE with their
// password before it's sent, so this worker only ever keeps scrambled bytes it can't read.
// Stored in a KV namespace bound as SYNC (Workers & Pages → audiohub → Settings → Bindings →
// KV namespace, variable name SYNC). Keys: u:<user> sign-in check, t:<token> → user,
// d:<user> the encrypted copy with its version, r:<ip> sign-in attempts (rate limit).
// <user> is a hash of the email made on the phone: the email itself never reaches here.
const enc = new TextEncoder();
const hex = (buf) => [...new Uint8Array(buf)].map((b) => b.toString(16).padStart(2, "0")).join("");
const sha = async (text) => hex(await crypto.subtle.digest("SHA-256", enc.encode(text)));
const randHex = (n) => hex(crypto.getRandomValues(new Uint8Array(n)));
const jsonReply = (o, status = 200) => reply(JSON.stringify(o), status);
const TOKEN_TTL = 60 * 60 * 24 * 60; // 60 days; the app signs in again by itself when one runs out
async function syncRoute(request, path, env) {
  const kv = env.SYNC;
  if (!kv) return jsonReply({ error: "Sync isn't set up on the server yet (a KV namespace named SYNC)" }, 503);
  const op = path.slice("/sync/".length);
  const body = request.method === "POST" || request.method === "PUT" ? await request.json().catch(() => ({})) : {};
  const user = String(body.user || "");
  const auth = String(body.auth || "");
  const okUser = /^[a-f0-9]{64}$/.test(user) && auth.length >= 32 && auth.length <= 200;
  // Too many wrong passwords from one address: wait a bit (10 tries in 15 minutes).
  const ip = request.headers.get("CF-Connecting-IP") || "?";
  const tooMany = async () => {
    const n = Number(await kv.get("r:" + ip)) || 0;
    return n >= 10;
  };
  const failed = async () => {
    const n = Number(await kv.get("r:" + ip)) || 0;
    await kv.put("r:" + ip, String(n + 1), { expirationTtl: 900 });
  };
  const issue = async () => {
    const token = randHex(32);
    await kv.put("t:" + token, user, { expirationTtl: TOKEN_TTL });
    return token;
  };
  if (op === "signup" && request.method === "POST") {
    if (!okUser) return jsonReply({ error: "Bad request" }, 400);
    if (await kv.get("u:" + user)) return jsonReply({ error: "There's already an account with that email — sign in instead" }, 409);
    const salt = randHex(16);
    await kv.put("u:" + user, JSON.stringify({ salt, hash: await sha(salt + auth), at: Date.now() }));
    return jsonReply({ token: await issue(), version: 0 });
  }
  if (op === "login" && request.method === "POST") {
    if (!okUser) return jsonReply({ error: "Bad request" }, 400);
    if (await tooMany()) return jsonReply({ error: "Too many tries — wait 15 minutes" }, 429);
    const rec = JSON.parse((await kv.get("u:" + user)) || "null");
    if (!rec || (await sha(rec.salt + auth)) !== rec.hash) {
      await failed();
      return jsonReply({ error: rec ? "Wrong password" : "No account with that email — create one first" }, rec ? 401 : 404);
    }
    return jsonReply({ token: await issue() });
  }
  // Everything else needs a sign-in token.
  const token = (request.headers.get("Authorization") || "").replace(/^Bearer\s+/i, "");
  const who = /^[a-f0-9]{64}$/.test(token) ? await kv.get("t:" + token) : null;
  if (!who) return jsonReply({ error: "Signed out" }, 401);
  if (op === "data" && request.method === "GET") {
    const d = JSON.parse((await kv.get("d:" + who)) || "null");
    return jsonReply(d || { version: 0, blob: "" });
  }
  if (op === "data" && request.method === "PUT") {
    const blob = String(body.blob || "");
    if (!blob || blob.length > 20 * 1024 * 1024) return jsonReply({ error: "Nothing to save, or too big" }, 400);
    const cur = JSON.parse((await kv.get("d:" + who)) || "null");
    const version = cur?.version || 0;
    // Another device saved in between: send its copy back to be merged first.
    if (Number(body.base || 0) !== version) return jsonReply({ error: "Changed elsewhere", version, blob: cur?.blob || "" }, 409);
    await kv.put("d:" + who, JSON.stringify({ version: version + 1, blob, at: Date.now() }));
    return jsonReply({ version: version + 1 });
  }
  if (op === "delete" && request.method === "POST") {
    await kv.delete("d:" + who);
    await kv.delete("u:" + who);
    await kv.delete("t:" + token);
    return jsonReply({ ok: true });
  }
  if (op === "logout" && request.method === "POST") {
    await kv.delete("t:" + token);
    return jsonReply({ ok: true });
  }
  return jsonReply({ error: "Not found" }, 404);
}

function reply(body, status = 200) {
  return new Response(body, { status, headers: HEADERS });
}

async function proxy(url, request, method = request.method) {
  const headers = new Headers();
  headers.set("Accept", "application/json");

  const contentType = request.headers.get("Content-Type");
  if (contentType) headers.set("Content-Type", contentType);

  const init = { method, headers };

  if (method !== "GET" && method !== "HEAD") {
    init.body = await request.text();
  }

  const upstream = await fetch(url, init);
  return reply(await upstream.text(), upstream.status);
}

// ---- AudiobookBay, searched directly (used when the InkShelf proxy fails) ----------
const ABB_MIRRORS = ["audiobookbay.lu", "audiobookbay.is", "theaudiobookbay.se", "audiobookbay.fi"];
const UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36";
const TRACKERS = [
  "udp://tracker.opentrackr.org:1337/announce",
  "udp://open.demonii.com:1337/announce",
  "udp://tracker.torrent.eu.org:451/announce",
  "udp://exodus.desync.com:6969/announce",
  "udp://open.stealth.si:80/announce"
];

const decode = (s) =>
  String(s || "")
    .replace(/<[^>]*>/g, "")
    .replace(/&#(\d+);/g, (_, n) => String.fromCharCode(+n))
    .replace(/&#x([0-9a-f]+);/gi, (_, n) => String.fromCharCode(parseInt(n, 16)))
    .replace(/&amp;/g, "&")
    .replace(/&quot;/g, '"')
    .replace(/&#039;|&apos;/g, "'")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&nbsp;/g, " ")
    .replace(/\s+/g, " ")
    .trim();

function toBytes(num, unit) {
  const n = parseFloat(String(num).replace(",", "."));
  if (!n) return 0;
  const u = String(unit || "").toUpperCase();
  const pow = u.startsWith("K") ? 1 : u.startsWith("M") ? 2 : u.startsWith("G") ? 3 : u.startsWith("T") ? 4 : 0;
  return Math.round(n * 1024 ** pow);
}

const page = (url) => fetch(url, { headers: { "User-Agent": UA, Accept: "text/html", "Accept-Language": "en-US,en;q=0.9" } });

// Words of a title, for matching ("The Project Hail Mary!" → project, hail, mary).
const words = (t) => String(t || "").toLowerCase().normalize("NFKD").replace(/[^a-z0-9 ]+/g, " ").split(/\s+/).filter((w) => w.length > 1 && !["the", "a", "an", "of", "and"].includes(w));

async function abbDirect(title, author, limit = 12) {
  // AudiobookBay's search gets confused by author names: search the title, then keep
  // only results that carry most of its words.
  const q = String(title || author || "").trim().toLowerCase();
  const want = words(q);
  const fits = (name) => !want.length || want.filter((w) => words(name).includes(w)).length / want.length >= 0.6;
  let host = "", html = "";
  for (const h of ABB_MIRRORS) {
    try {
      // tt=1: search titles only (the plain search returns collections and near misses).
      const r = await page(`https://${h}/?s=${encodeURIComponent(q).replace(/%20/g, "+")}&tt=1`);
      const t = await r.text();
      if (r.ok && /class="post"|postTitle|Nothing Found|No results/i.test(t)) {
        host = new URL(r.url).host;
        html = t;
        break;
      }
    } catch {}
  }
  if (!html) return [];
  const found = html
    .split(/<div class="post"[^>]*>/)
    .slice(1)
    .map((p) => {
      const a = /class="postTitle"[\s\S]*?<a[^>]+href="([^"]+)"[^>]*>([\s\S]*?)<\/a>/i.exec(p);
      if (!a) return null;
      // "Language: English … Posted: 17 Aug 2024 Format: M4B / Bitrate: ? File Size: 153.12 MBs"
      const info = decode(p);
      const size = /File Size:\s*([\d.,]+)\s*([KMGT]?B)s?/i.exec(info);
      const name = decode(a[2]);
      return {
        title: name,
        author: (/\s-\s([^-]+)$/.exec(name) || [])[1] || "",
        pageUrl: new URL(a[1], `https://${host}/`).href,
        format: (/Format:\s*([^\s/]+)/i.exec(info) || [])[1] || "",
        sizeBytes: size ? toBytes(size[1], size[2]) : 0,
        posted: (/Posted:\s*([0-9]{1,2} [A-Za-z]{3} [0-9]{4})/i.exec(info) || [])[1] || "",
        language: (/Language:\s*([A-Z][a-z]+)/.exec(info) || [])[1] || ""
      };
    })
    .filter((x) => x && fits(x.title))
    .slice(0, limit);
  // Each result's own page has its info hash.
  const withHash = await Promise.all(
    found.map(async (item) => {
      try {
        const t = await (await page(item.pageUrl)).text();
        const hash = (/Info Hash:?\s*<\/td>\s*<td[^>]*>\s*([0-9a-f]{40})/i.exec(t) || /\b([0-9a-f]{40})\b/i.exec(t.split("Info Hash")[1] || "") || [])[1];
        if (!hash) return null;
        const infoHash = hash.toLowerCase();
        const tr = TRACKERS.map((x) => `&tr=${encodeURIComponent(x)}`).join("");
        return { ...item, infoHash, magnetUrl: `magnet:?xt=urn:btih:${infoHash}&dn=${encodeURIComponent(item.title)}${tr}` };
      } catch {
        return null;
      }
    })
  );
  return withHash.filter(Boolean);
}

async function abbSearch(request) {
  const body = await request.text();
  let params = {};
  try {
    params = JSON.parse(body || "{}");
  } catch {}
  // AudiobookBay itself (the third-party helper it used to try first refused every call).
  const results = await abbDirect(params.title || params.query || "", params.author || "", Math.min(Number(params.limit) || 12, 15));
  return reply(JSON.stringify({ success: true, source: "audiobookbay-direct", results }));
}


// ---- Shared quotes: /q/<data> — a page anyone can read, with "Open in Audiohub" ----
// <data> is the quote itself (base64url JSON, made by the app); nothing is stored.
const esc = (v) => String(v || "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]);
const fmtAt = (s) => {
  s = Math.max(0, Math.round(Number(s) || 0));
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), x = s % 60;
  return h ? `${h}:${String(m).padStart(2, "0")}:${String(x).padStart(2, "0")}` : `${m}:${String(x).padStart(2, "0")}`;
};
function readQuote(data) {
  try {
    const b = atob(data.replace(/-/g, "+").replace(/_/g, "/"));
    const d = JSON.parse(new TextDecoder().decode(Uint8Array.from(b, (c) => c.charCodeAt(0))));
    return d && d.t && d.q ? d : null;
  } catch {
    return null;
  }
}
function quotePage(data, origin, d = readQuote(data)) {
  if (!d) return new Response("This shared quote link is broken or has expired.", { status: 404, headers: { "Content-Type": "text/plain; charset=utf-8" } });
  const audio = d.k !== "e";
  const at = audio && d.g != null ? fmtAt(d.g) : "";
  const where = (audio ? (at ? `audiobook at ${at}` : "audiobook") : "ebook") + (d.h ? ` · ${String(d.h).slice(0, 100)}` : "");
  const app = `audiohub://q/${data}`;
  const intent = `intent://q/${data}#Intent;scheme=audiohub;package=app.inkwell.books;end`;
  const short = d.q.length > 140 ? d.q.slice(0, 137).replace(/\s+\S*$/, "") + "…" : d.q;
  const html = `<!doctype html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>“${esc(short)}” — ${esc(d.t)}</title>
<meta property="og:title" content="“${esc(short)}”">
<meta property="og:description" content="${esc(d.t)}${d.a ? " — " + esc(d.a) : ""} · ${esc(where)} · shared from Audiohub">
${d.c ? `<meta property="og:image" content="${esc(d.c)}">` : ""}
<meta name="twitter:card" content="summary">
<link rel="preconnect" href="https://fonts.googleapis.com"><link href="https://fonts.googleapis.com/css2?family=Figtree:wght@400;600;800&family=Fraunces:opsz,wght@9..144,500&display=swap" rel="stylesheet">
<style>
:root{color-scheme:dark}*{box-sizing:border-box}body{margin:0;min-height:100vh;background:radial-gradient(120% 70% at 85% 0%,#4a1d10 0%,#140d09 55%,#0c0a08 100%);color:#f3ede4;font-family:Figtree,system-ui,sans-serif;display:flex;justify-content:center}
main{width:100%;max-width:520px;padding:28px 18px 40px}
.top{display:flex;align-items:center;gap:8px;font-weight:800;color:#f7b267;margin-bottom:20px}
.card{background:rgba(27,24,19,.85);border:1px solid #2f281f;border-radius:24px;padding:26px 22px}
.q{font-family:Fraunces,Georgia,serif;font-weight:500;font-size:22px;line-height:1.45;color:#fff3e6;margin:0}
.note{margin:14px 0 0;padding-left:12px;border-left:3px solid #f7931e;color:#d9c3ae;font-size:15px;line-height:1.5}
.book{display:flex;gap:14px;align-items:center;margin:20px 4px}
.book img{width:64px;height:64px;border-radius:12px;object-fit:cover;box-shadow:0 8px 20px rgba(0,0,0,.5)}
.book b{display:block;font-size:17px}.book small{color:#a59c8d}
.btn{display:flex;justify-content:center;align-items:center;gap:8px;height:54px;border-radius:16px;font-weight:800;font-size:16px;text-decoration:none;margin-top:10px;border:0;width:100%;cursor:pointer;font-family:inherit}
.p{background:linear-gradient(135deg,#f7991c,#ff7a00);color:#1d1000}.s{background:#25211a;color:#f3ede4}
.fine{font-size:13px;color:#857b6c;text-align:center;margin-top:18px;line-height:1.6}.fine a{color:#f7b267}
</style></head><body><main>
<div class="top">◭ Audiohub · shared quote</div>
<div class="card"><p class="q">“${esc(d.q)}”</p>${d.n ? `<p class="note">${esc(d.n)}</p>` : ""}</div>
<div class="book">${d.c ? `<img src="${esc(d.c)}" alt="">` : ""}<div><b>${esc(d.t)}</b><small>${esc(d.a)}${d.a ? " · " : ""}${esc(where)}</small></div></div>
<a class="btn p" id="open" href="${esc(app)}">▶ Open in Audiohub</a>
<button class="btn s" onclick="document.getElementById('open').style.display='none';this.style.display='none'">Just read it</button>
<p class="fine">Opens the book in Audiohub at this ${audio ? "moment" : "passage"}.<br>Don't have Audiohub? <a href="https://github.com/drdilips1/Audiohub">Get it free</a></p>
<p class="fine" id="noapp" style="display:none">Audiohub didn't open — is it installed on this iPhone? <a href="https://github.com/drdilips1/bytewatch-stremio-addon/releases/download/audiohub-ios-source/altstore.json">Add it in SideStore / AltStore</a>.</p>
</main><script>var o=document.getElementById('open');if(/Android/i.test(navigator.userAgent))o.href=${JSON.stringify(intent)};
// iPhone: if the app didn't take over within 2 s, say why instead of leaving Safari's error alone.
if(/iPhone|iPad|iPod/i.test(navigator.userAgent))o.addEventListener('click',function(){setTimeout(function(){if(!document.hidden)document.getElementById('noapp').style.display='block'},2000)});</script></body></html>`;
  return new Response(html, { headers: { "Content-Type": "text/html; charset=utf-8", "Cache-Control": "public, max-age=86400" } });
}

export default {
  async fetch(request, env = {}, ctx) {
    const url = new URL(request.url);
    const path = url.pathname;

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: HEADERS });
    }

    try {
      if (path === "/relay" && url.searchParams.has("nyt")) return await nyt(url.searchParams.get("nyt"), env, ctx);
      if (path === "/relay") return await relay(request, url, ctx);
      if (path.startsWith("/sync/")) return await syncRoute(request, path, env);

      // LibGen / EXTto / RuTracker: /libgen/…, /extto/…, /rutracker/… passed to their workers,
      // with their links in the answer pointing back here.
      const pass = /^\/(libgen|extto|rutracker)(\/.*)?$/.exec(path);
      if (pass) {
        const { url: base, binding } = PASS[pass[1]];
        const target = base + (pass[2] || "/") + url.search;
        const init = { method: request.method, headers: { Accept: request.headers.get("Accept") || "*/*", "Content-Type": request.headers.get("Content-Type") || "" }, redirect: "follow" };
        if (!init.headers["Content-Type"]) delete init.headers["Content-Type"];
        if (request.method !== "GET" && request.method !== "HEAD") init.body = await request.text();
        const svc = env && env[binding];
        const upstream = svc ? await svc.fetch(new Request(target, init)) : await fetch(target, init);
        const type = upstream.headers.get("Content-Type") || "";
        if (/json|text|html|xml/i.test(type)) {
          const text = (await upstream.text()).split(base).join(`${url.origin}/${pass[1]}`);
          const headers = new Headers(HEADERS);
          headers.set("Content-Type", type);
          return new Response(text, { status: upstream.status, headers });
        }
        // Files (EPUBs, torrents): passed through as they are.
        const headers = new Headers(upstream.headers);
        headers.set("Access-Control-Allow-Origin", "*");
        return new Response(upstream.body, { status: upstream.status, headers });
      }

      // Bookracy: the site is gone. Old installs get an empty answer at once (no errors,
      // no waiting) — remove the add-on from the app to stop these calls.
      if (path.startsWith("/bookracy/")) {
        return reply(JSON.stringify({ ok: true, results: [], note: "Bookracy is gone" }));
      }

      // Knaben audiobook and ebook search
      if (
        (path === "/knaben/audiobooks" || path === "/knaben/ebooks") &&
        request.method === "POST"
      ) {
        return await proxy("https://api.knaben.org/v1", request, "POST");
      }

      // AudiobookBay search
      if (path === "/abb/api/search" && request.method === "POST") {
        return await abbSearch(request);
      }

      // AudiobookBay debrid cache notifications
      if (path === "/abb/api/debrid-notify" && request.method === "POST") {
        return reply(JSON.stringify({ ok: true })); // nothing to tell: just say OK
      }

      // Short quote links (the quote kept in the QUOTES KV store, when it's bound):
      // POST /q {quote} -> { id }; GET /q/s/<id> (the page), /q/s/<id>.json (for the app)
      if (path === "/q" && request.method === "POST") {
        if (!env.QUOTES) return reply(JSON.stringify({ error: "Short links aren't set up" }), 501);
        const text = await request.text();
        let d = null;
        try {
          d = JSON.parse(text);
        } catch {}
        if (!d || !d.t || !d.q || text.length > 4000) return reply(JSON.stringify({ error: "Not a quote" }), 400);
        const abc = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
        const id = Array.from(crypto.getRandomValues(new Uint8Array(7)), (b) => abc[b % abc.length]).join("");
        await env.QUOTES.put(id, text);
        return reply(JSON.stringify({ id, url: `${url.origin}/q/s/${id}` }));
      }
      const kept = /^\/q\/s\/([A-Za-z0-9]{5,12})(\.json)?$/.exec(path);
      if (kept && request.method === "GET") {
        const text = env.QUOTES ? await env.QUOTES.get(kept[1]) : null;
        if (kept[2]) return text ? reply(text) : reply(JSON.stringify({ error: "No such quote" }), 404);
        let d = null;
        try {
          d = text && JSON.parse(text);
        } catch {}
        return quotePage(`s/${kept[1]}`, url.origin, d);
      }

      // Shared quotes: /q/<data>
      const shared = /^\/q\/([A-Za-z0-9_-]{8,})$/.exec(path);
      if (shared && request.method === "GET") return quotePage(shared[1], url.origin);

      // Addon files: /addons/audiobookbay.json, /addons/knaben-audiobooks.json, …
      const addon = /^\/addons\/([a-z-]+)(\.json)?$/.exec(path);
      if (addon && request.method === "GET") {
        // All of them with one link: /addons/all.json — a list of the addon links (apps that
        // take addon collections install every one).
        if (addon[1] === "all") {
          return reply(JSON.stringify({ name: "Audiohub addons", addons: Object.keys(ADDONS).map((n) => `${url.origin}/addons/${n}.json`) }, null, 2));
        }
        // The three to share with others: /addons/starter.json (the rest stay at their own links).
        if (addon[1] === "starter") {
          return reply(JSON.stringify({ name: "Audiobook addons", addons: STARTER.map((n) => `${url.origin}/addons/${n}.json`) }, null, 2));
        }
        // Every audiobook addon with one link: /addons/audiobooks.json (ebook ones left out; new
        // audiobook addons join it by themselves).
        if (addon[1] === "audiobooks") {
          const names = Object.keys(ADDONS).filter((n) => ADDONS[n].contentType === "audiobook");
          return reply(JSON.stringify({ name: "Audiobook addons (all)", addons: names.map((n) => `${url.origin}/addons/${n}.json`) }, null, 2));
        }
        const a = ADDONS[addon[1]];
        return a ? reply(JSON.stringify(a, null, 2)) : reply(JSON.stringify({ error: "No such addon", addons: Object.keys(ADDONS) }), 404);
      }

      if (path === "/" || path === "/health") {
        return reply(JSON.stringify({
          name: "Audiohub Sources",
          status: "ok",
          routes: [
            "/knaben/audiobooks",
            "/knaben/ebooks",
            "/libgen/…",
            "/extto/…",
            "/rutracker/…",
            "/abb/api/search",
            "/abb/api/debrid-notify"
          ],
          addons: Object.keys(ADDONS).map((n) => `${url.origin}/addons/${n}.json`),
          lists: [`${url.origin}/addons/all.json`, `${url.origin}/addons/starter.json`, `${url.origin}/addons/audiobooks.json`]
        }));
      }

      return reply(JSON.stringify({ error: "Not found" }), 404);
    } catch (error) {
      return reply(JSON.stringify({
        error: "Upstream request failed",
        message: error instanceof Error ? error.message : "Unknown error"
      }), 502);
    }
  }
};
