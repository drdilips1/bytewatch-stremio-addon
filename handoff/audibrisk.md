# Audibrisk (minimal search & play)

- iPhone: build only when the user asks (24 Nov). 26 Nov: user asked an IPA for his wife — built (kit → public repo). Personal worker sources can NOT be built in (public); she adds the links in Settings → Sources — OUT: ios-1.0.6 (26 Nov 03:30 UTC) https://github.com/drdilips1/audibrisk/releases/download/ios-1.0.6/Audibrisk.ipa, in the AltStore/SideStore source
  (no `[build brisk ios]` in commits). Its 24 Nov kit had already gone to the public repo.
- iPhone: private Mac minutes ran out (first run 23 Nov queued 15 min, cancelled, never started),
  so the IPA is built in the PUBLIC repo drdilips1/audibrisk (free Mac runners), source stays
  private. `.github/workflows/brisk-ios.yml` (Linux; Run workflow or `[build brisk ios]`) builds
  dist-brisk with the public-only check, packs the kit (`brisk/ios-kit/make-kit.mjs`: screens,
  capacitor.config, ios-plugins player + files, icon, VERSION, package.json with the same Capacitor
  versions, and `brisk/ios-kit/ios.yml` as the public repo's workflow; fails on banned words) and
  force-pushes it to the public repo's branch `ios-kit`; that repo's workflow (macos-15) makes
  Audibrisk.ipa → pre-release `ios-<version>` (never latest) + AltStore source
  https://github.com/drdilips1/audibrisk/releases/download/altstore/altstore.json. Kit tested on
  Linux (npm install + cap add ios → 6 plugins). Token has Contents + Workflows (user, 23 Nov).
  27 Nov fix: SideStore refused ios-1.0.7 ("mismatch… found 4"): the app's CFBundleVersion was the
  public repo's run number (4) while the source said buildVersion 1.0.7. ios.yml now sets
  CURRENT_PROJECT_VERSION and the source's buildVersion both to the last part of the version.
  Verified: ios-1.0.8 (27 Nov 09:50 UTC) — source 1.0.8 / build 8, app 1.0.8 / build 8. Installs.
  FIRST IPA OK (23 Nov): kit run #2 → public Mac build → release ios-1.0.2
  https://github.com/drdilips1/audibrisk/releases/download/ios-1.0.2/Audibrisk.ipa (1.5 MB) and the
  AltStore source above (both checked 200). This session can't read the public repo's logs (not
  attached) — ask the user to paste errors from github.com/drdilips1/audibrisk/actions. No Save on iPhone (shared downloads are
  Android-only); Settings says updates come through AltStore.
- Daily reminder (27 Nov, user asked): scheduled task "Audibrisk daily reminder" (trig_01PwViGMHj1sRpkXyTc3mper),
  every day 19:37 India time, fresh session, push notification, REPORT ONLY: reads this file +
  RULES.md, lists pending (unreleased / unbuilt / noted / waiting on the user) and suggests 3–5 new
  ideas. Keep the PENDING and NOTED parts of this file current — that's what it reports from.
- GITHUB SAFETY RULES (user, 29 Nov 2026 — account flagged 28 Nov after too many builds; full text
  in RULES.md): (1) ideas any time → note them here / ROADMAP; code + test freely in the session.
  (2) Push at most ONCE A DAY, the day's commits together. (3) No builds unless the user says
  "Build"; the LAST commit of every push has `[skip ci]`. (4) On "Build": one push whose last commit
  has no `[skip ci]` (`[release brisk]`, plus `[build brisk ios]` only if asked); about one build a
  day across ALL apps. (5) Push refused (403 / "flagged" / "reconnect") → tell the user once, keep
  the commits, no retries. (6) Now and then: `git bundle create audibrisk.bundle --all`, verify, send.
  (7) Publish only with Audibrisk's usual signing key; never a new key without asking. (8) No keys,
  passwords or tokens in chat or commits.
- Code: `inkwell/brisk/` (screens.jsx, player.jsx, books.js, logic.js, scenes.jsx, brisk.css, app.jsx),
  config `inkwell/vite.brisk.config.js`, workflow `.github/workflows/brisk-apk.yml`.
  Tests: `inkwell/brisk/brisk.test.js` (runs in `npm test`). The shared eslint config only covers
  `src/`; lint brisk with a temp copy of it that adds `brisk/**/*.{js,jsx}` (clean as of v1.0.6).
- v1.0.23 RELEASED (28 Nov; public publish OK) + iPhone 1.0.13 / build 13 (SideStore source checked): library grid three across (minmax 92px, smaller titles /
  labels); appearance pass the user chose ("Build all" of 6 suggestions): (1) `.b-topfade` fade
  under the status bar once scrolled (app.jsx); (2) coloured placeholder covers (`hueOf(title)` →
  `--h`, mixed with the look's blank colours, light + dark); (3) the book in the player leads
  Continue listening (`nowFirst`, matched by uid or sameBook, prepended if missing); (4) slim Home
  hero while a book is in the player (greeting + listening line only, no headline/scene);
  (5) mini-player progress 4px over a faint track; (6) Copies folded into one line on the book page
  ("12 copies · 3 instant", opens by itself on Find other copies or an error), See All in accent,
  "Searching… / Finding more…" under the search box. What's new EDITION 2.
- v1.0.22 RELEASED + iPhone 1.0.11 (27 Nov, both OK — public APK checked 200; iPhone source 1.0.11 / build 11 = app): (1) parts ordered by book + chapter number when every
  part has one (`partKey`/`orderParts`: "Book 1 - Chapter 08" among "Book I - Chapter 0X" no longer
  first — user's Fellowship of the Ring); applied in ready()/warmed()/phone books; first time a
  started book is reordered its place moves to the same part (`placeInNewOrder`, `briskReordered`).
  (2) Book page follows the player: "Now playing" / "Continue" instead of "Resume" for the book
  that's on (tap opens the player; when paused it carries on).
  (3) Continue card on Home follows the player too (`useNowPlaying`): "● Now playing" + pause
  button for the book that's on (button pauses / carries on; the card opens the player).
- v1.0.21 RELEASED publicly (27 Nov, run 21): https://github.com/drdilips1/audibrisk/releases/latest
  (first public release since v1.0.10; in-app Update now offers it to older installs).
- RELEASE POLICY (27 Nov, user "go"): nobody but the user has Audibrisk yet (wife: iPhone via
  SideStore), so EVERY Android build is a release — use `[release brisk]` (not `[build brisk]`) in
  build commits, so the in-app updater (public repo latest) always has the newest. When the user
  starts sharing it, go back to `[build brisk]` tests + `[release brisk]` only on "release".
- Build: a commit touching `inkwell/brisk/` with `[build brisk]` in the message (no `[skip ci]`).
  Releases `audibrisk-v1.0.N` (pre-releases, private repo — not downloadable by others yet).
- v1.0.5 — calm cream/sage look (lake scene, "Less app. More listening."), Home / Library /
  Downloads tabs, own TorBox/RD cloud first, RAR/ZIP copies skipped, tidied titles.
- v1.0.6 (21 Nov, released: https://github.com/drdilips1/bytewatch-stremio-addon/releases/tag/audibrisk-v1.0.6) — user’s feedback list:
  - Sources: `audio-sources.json` = public worker (sources.booksources.workers.dev) AudiobookBay
    (`public-audiobookbay`) + Knaben AudioBooks (`public-knaben-audiobooks`) + Ink & Echo.
    `retired` ids (my-audiobookbay, my-knaben-audiobooks, extto-audiohub,
    rutracker-english-audiobooks) are dropped from existing installs; bundled manifests replace
    installed ones on every start (`syncSources` in logic.js).
  - LibriVox in search (shared `src/sources/librivox.js`, used read-only), "Free" tag, plays and
    saves with no debrid; listed first when no debrid is connected.
  - Search: Audible relevance + best sellers for the same words, ranked so the word itself in the
    title comes first ("everyday" → The Design of Everyday Things) — `rankResults`.
  - Book page: copies as small boxes (⚡ Instant, or seeds · size · format; no site names), one
    status line that always says where it will play from (phone / your cloud / copies / still
    looking — fixes "no copy found" while your cloud copy plays), % while your service fetches.
  - Not-cached copies: kept as background jobs (`briskJobs`), checked every 20 s, card on Home with
    %, "Ready to play" toast (Android pop-up when the app is in the background). A real
    notification-shade notification needs shared Android code — user said avoid for now (21 Nov).
  - TorBox and Real-Debrid both at once (copy ready on either plays; Library shows both clouds).
  - Folder on this phone (Settings): phone copy plays first, Save hidden when it's on the phone,
    Library → On this phone. Uses shared `src/sources/local.js` read-only.
  - Player: chapter + time left in the whole book (mini and full). 5 s back after any audio
    interruption, even short notification sounds (shared resume.js skips pauses < 1.5 s); never
    doubles the shared rewind (`backAfterInterruption`).
  - Speed: no backdrop blur on tab bar / mini player, lighter cover glow, touch-action
    manipulation, keyboard hides when results are touched (taps no longer lost), Play no longer
    waits for the whole cloud library, covers fixed (a failed cover no longer blocks a later good
    one; missing covers looked up 4 at a time like the book page does — `briskCovers`).
  - Theme dice in the header: sunrise lake, sunset sea, night sky, meadow, mountains (drawn SVG).
- v1.0.7 (22 Nov) — fix: v1.0.6 froze taps for ~15 min on a big cloud library. Cause: cover
  finder looked up every cloud book at once (filled the shared meta lookup queue — 3 slots — that
  opening a book also waits on) and each found cover redrew Home + the whole Library grid. Now:
  covers one at a time, 2.5 s apart, max 24 a session, paused while a book opens, saved in batches
  of 4; Home doesn't redraw for covers; grids show 30 then "Show all"; Play/resume call
  getDetails with `{ fast: true }` (never wait for a lookup); cloud library re-read at most every
  5 min (was on every Home/Library visit after 60 s).
- v1.0.8 (22 Nov, released: https://github.com/drdilips1/bytewatch-stremio-addon/releases/tag/audibrisk-v1.0.8):
  - Light / Dark / Auto (Settings, top). All colours are CSS variables on :root; `data-mode` and
    `data-scene` on <html> (scenes.jsx `watchLook`/`applyLook`); each dice scene tints the colours
    (sunrise sage, sunset terracotta, night indigo, meadow green, mountains slate); dark = warm
    charcoal, scene picture dimmed; status bar follows.
  - Speed: thumbnails ask Audible/Apple for small pictures (`thumb` in logic.js: 120–320 px instead
    of 500); a Library/Continue tap shows a spinner at once and plays (covers pause meanwhile);
    the book already in the player opens straight away; press feedback on every tap.
  - Logo: user chose B — a play button with speed lines. Header `Logo` (screens.jsx) and app
    icon / splash (make-icons.mjs: cream mark on a sage gradient) done.
  - Library / Downloads covers carry a small label saying where the book plays from: TorBox,
    Real-Debrid, Phone, Saved (downloaded here — wins), Free (`placeOf` in logic.js).
  - One screen, no tabs (app.jsx): greeting ("Good morning" by the clock) + "What shall we listen
    to?", search, Continue listening, Your library (`YourLibrary` in screens.jsx: saved + cloud +
    phone books in one grid with labels and filter chips when there's more than one kind).
  - Player: main row Speed · Sleep · More; More sheet = chapters, bookmarks, bookmark this moment,
    skip silence, volume boost (shared `player.setAudio`, kept per book).
  - Settings → Sources (folded): switch built-in/own sources off (`briskSourcesOff`, passed as
    `only` to shared searchSources), paste a link to add your own (shared addons.install;
    catalogue-only addons removed again), Remove for your own.
  - AllDebrid and Premiumize as extra services (shared moredebrid.js), behind "AllDebrid or
    Premiumize?" in Settings; labels AllDebrid / Premiumize.
  - Not done (need shared Android code — ask first): overnight downloads on Wi-Fi + charging;
    check Android Auto shows Audibrisk's library.
- Next (committed, not built): Skip credits switch in the player's More menu (settings.skipCredits,
  on by default since first start; shared player skips chapters titled Opening/End Credits,
  Publisher's intro… once, with a toast).
- Next (committed, not built): Ink & Echo shown as "Deep Search" (name/description only; id
  `inkandecho-v2-bestsearch-audiobook` kept so installs update by themselves). The old `client=ie_bbb06…` was
  the user's own (a fresh build gave a different one), so Deep Search now uses the user's new public
  link (provider.json v1.0.7, `client=ie_50d19612…`, made in a private window for public use).
  Checked live 22 Nov: Deep Search, AudiobookBay and Knaben all answer. (Audiohub+'s built-in
  Ink & Echo files in shared src/ still carry the old personal id — not touched, Audiohub+ window.)
  This repo's cloud environment now allows inkandecho-builder.pages.dev and
  sources.booksources.workers.dev.
- Public-safe build (22 Nov, built OK as v1.0.9 test: https://github.com/drdilips1/bytewatch-stremio-addon/releases/tag/audibrisk-v1.0.9 — stripped Android code compiled) — `inkwell/vite.brisk.config.js` plugin
  `audibrisk-public-only`: Mobilism, Libby, Anna's, Bookshare, qbit/tracker, cfsync/sync,
  quoteshare, source-results, libby cards, Tracker screen, storyshots → generated stand-ins (same
  export names, do nothing); built-in source JSONs → public worker versions; small text edits
  (sourceaddons specials, http.js Libby/OverDrive relay hosts, report/transcript links →
  drdilips1/audibrisk); relay + Supabase env blanked (no personal relay for public users); hashed
  chunk names; the build FAILS if any banned word is left (myanonamouse, mam_id, mobilism,
  libbyapp, overdrive, annas-archive, bookshare, audiohubapp, drdilipgreat,
  bytewatch-stremio-addon). Android side: `brisk/rebrand.mjs` (CI copy only) empties
  trackerSearch/trackerGrab/trackerFetch/bookshareGet(→siteBookGet)/qbitSend and blanks site names
  (`brisk/publicjava.mjs`, tested), and fails if any is left. javac syntax check: no new errors.
- In-app update (A, the user's go-ahead): `brisk/update.js` reads the PUBLIC repo
  drdilips1/audibrisk (releases/latest), downloads in the app with % via the shared InkwellUpdate
  plugin, asks once for "install unknown apps", installs; Settings row Check → Update now.
  Workflow: `[build brisk]` = private test pre-release as before; `[release brisk]` = also publish
  `v1.0.N` (latest) in drdilips1/audibrisk — needs secret AUDIBRISK_PUBLIC_TOKEN (else a warning).
  Public repo drdilips1/audibrisk and secret AUDIBRISK_PUBLIC_TOKEN set up by the user (22 Nov).
- In v1.0.10: free LibriVox books inside the top 10 (3rd and 7th, rest at the
  end; all first without debrid) — `mixFree`; Deep Search follows the connected service
  (`deepSearchFor`: Real-Debrid when it's yours and TorBox isn't connected, else TorBox; Ink & Echo
  knows only these two — its builder gives TorBox for AllDebrid/Premiumize), re-set on
  connect/disconnect. Checked live: the Real-Debrid search answers.
- v1.0.10 (22 Nov) — FIRST PUBLIC RELEASE: run 10 built and published to drdilips1/audibrisk
  (tag v1.0.10, latest). Public link https://github.com/drdilips1/audibrisk/releases/latest — APK
  download checked (200, 18 MB). Installs on v1.0.9 or older must install it by hand once (they
  looked at the private repo); from v1.0.10 on, Settings → Update now. Reddit post text given to
  the user (r/RealDebrid, r/TorBox, r/Piracy; check each sub's rules).
- Next (committed, not built): when a copy won't play (e.g. RD "HTTP 503 — hoster_unavailable"):
  player shows "Try another copy" under the error → book page with `fresh` (searches copies even
  when the book already has one); long-press a library cover / Continue card → Play · Find other
  copies · Book page (`holdProps`/`HoldSheet` in screens.jsx); book page always offers "Find other
  copies"; picking a copy carries your place over (`play(..., { percent })` → shared playBook percent).
- Next (committed, not built): mini player shows × instead of back-15 when nothing is playing →
  shared `player.stop()` (saves place, clears the book; it stays under Continue listening).
- Next (committed, not built): automatic fallback — `watchFailures` (books.js, started in main.jsx)
  watches the player; when a cloud copy (tb/rd/ad/pm) errors, it finds the copies again (catalogue
  book via `links` when known), and plays the next one that gets ready (`rescueOrder`: not tried,
  instant first, ≤4; same RD/TB id = skipped), carrying the percent. Toasts "trying another…" /
  "Playing another copy"; only if none works the error stays (with "Try another copy"). Not
  testable here without a real failing copy — check on the phone.
- v1.0.11 (22 Nov, built OK, private test: https://github.com/drdilips1/bytewatch-stremio-addon/releases/tag/audibrisk-v1.0.11) — user's "1 to 4":
  - Ready before you tap: `prewarm`/`warmed` (books.js) fetch the playable details of the first
    Continue book (Home, after 2.5 s) and of an open book page with a known copy; prepare/resume
    use them (10 min). NOT done: download-ahead while listening (needs shared native player buffer
    change — ask the user/Audiohub+ window first).
  - What worked: `briskHealth` (copies/sources ok/fail counts, uid → copy); `rank` adds
    `healthBonus`; failures noted in ready() and when a playing copy errors.
  - Endings: `watchEndings` → `upNext` (next in series via Audible: seriesOf/nextInSeries) shown on
    Home and in the player (`UpNext`): Get ready · Play. "Get ready" on book pages (`getReady` =
    prepare without playing; pending → background job with %).
  - Chapter names for "Track 01…" multi-file copies: Audnexus chapters by the catalogue ASIN
    (`briskChapters` cache) → `applyChapters` (same count → file names; else time marks when
    lengths match within 8%); applied before play (≤1.2 s wait) or later via player.patchBook.
  - Ready to play now: `findReadyNow` daily (20 s after start, slow, pauses while busy): Audible
    best sellers whose copies are instant on your service (TorBox mostly — RD has no instant
    flags) → row on Home (≥2 books), tap plays.
  - Also in this build: automatic copy fallback, Try another copy, long-press menu, × on the strip.
- v1.0.14 (24 Nov, built OK as Android private test — run 14, https://github.com/drdilips1/bytewatch-stremio-addon/releases/tag/audibrisk-v1.0.14 ; called "v1.0.12" in the README line; iPhone left out — user: "Audible rating and my fixes, then build; see you
  Saturday"): Audible rating (`fmtRating`) on results and the book page (no Goodreads: slow and
  blocked); search shows Audible's results as soon as they come (`searchBooks(term, onFirst)`,
  250 ms wait), "In your library" matches first (`libraryMatches`, `MineInSearch`); covers for
  cloud books from the catalogue book they were played as (`linkCover`), cover look-ups up to 60 a
  session and each retried after a day (`briskCoverTried`); long-press → "Find cover"
  (`CoverSheet`, shared searchCovers → setFix). NOT done: iPhone downloads (needs a new shared
  Swift plugin — can't compile/test it here or read the public repo's logs).
- Redesign IN PROGRESS (26 Nov, not built). User: no Ivory (light = the warm cream look, now with
  champagne), keep the scenes and add more, champagne everywhere. DONE steps 1–2: tokens renamed
  --b-sage → --b-acc/--b-acc2 + --b-on-acc; dark = Midnight; per-scene colour tints removed;
  champagne gradient on play buttons / chips / segments / progress; Now Playing glow from the cover
  colour (champagne when no cover), 26px artwork, glowing progress, halo play button; frosted mini
  player; reduced-motion respected. Scenes +4: autumn, dunes, aurora, blossom (9 in all).
  DONE steps 3–5 (26 Nov): Continue card bigger (serif title, 100px cover); Your library: sort
  (Recent / Title / Author / Series — `sortBooks`) and grid/list switch, kept in `briskLibView`;
  Settings grouped (Appearance / Listening services / Folder on this phone / About) with uppercase
  champagne headings; sheets with a handle and a soft spring; pages ease in, covers fade in on
  load, small vibration on the big play button. Not built yet. Earlier plan: Two themes: Ivory (#F5F3EE / white / #202630 / accent #9C8055) as the
  default, Midnight (#0B1018 / #151E2B / #F4F2ED / champagne #D6BD91) for dark; champagne play
  button with glow, ambient cover-colour light on Now Playing, thin glowing progress, Continue
  hero card, glass only on the small floating mini player. Keep: one screen (no bottom tabs /
  Library tab / Discover), no blur on scrolling surfaces (v1.0.7 taps), no queue (Audibrisk has
  none), haptics via navigator.vibrate. Files: brisk/brisk.css (tokens + all surfaces),
  scenes.jsx (themes: Ivory/Midnight + Auto; scenes become optional), player.jsx (Now Playing +
  mini), screens.jsx (Home hero, library grid/list + sort, settings groups), app.jsx (page
  transitions). Open questions to the user: Ivory default?; keep the dice scenes?; sage → champagne.
- v1.0.15 BUILT OK (26 Nov, run 15, private test: https://github.com/drdilips1/bytewatch-stremio-addon/releases/tag/audibrisk-v1.0.15 — Android only): the redesign (steps 1–5) + "What's new"
  card (`brisk/whatsnew.js`: EDITION 1 + NEWS list, `briskSeenEdition`; fresh installs marked seen
  in main.jsx — bump EDITION for future news) + Settings → About → "Report a problem"
  (`reportUrl` in logic.js → github.com/drdilips1/audibrisk/issues/new, pre-filled with version,
  platform, service names, book, last error — never keys; reporters need a GitHub login).
- v1.0.16 (26 Nov, BUILT OK — run 16, https://github.com/drdilips1/bytewatch-stremio-addon/releases/tag/audibrisk-v1.0.16 — Android only — user "build 1 to 6"): Dream mode (`dreamOn` /
  `briskDream` in player.jsx: while the sleep timer runs the player turns warm and dim; switch in
  the sleep sheet), bookmark notes (NoteSheet after "Bookmark this moment" → shared
  renameBookmark), Want to listen (`briskWant`, book page ♡ + long-press) and Finished (from
  progress) as library chips, speeds 0.5–3×, listening line under the greeting (shared stats
  summary → `listeningLine`), Back up / Restore in Settings → About (`makeBackup`/`readBackup`,
  BACKUP_KEYS — never debrid keys; restore writes, waits 3.5 s for pending saves, writes again,
  reloads). Also in it: the full-look dice.
- (Built in v1.0.16) the dice changes the WHOLE look again (user: like AudioYam).
  `data-look` on <html> (scenes.jsx applyLook) = the scene, unless Settings → "The dice changes:
  Picture" (`briskDiceAll`). Per look: accent pair + on-accent, light bg tint (light mode only:
  `:root:not([data-mode='dark'])[data-look]`), Midnight tint (dark), heading font for both:
  sunrise champagne/serif, sunset terracotta/serif, night indigo/sans-light, meadow sage/serif,
  mountains slate/condensed, autumn rust/serif, dunes sand/sans 500, aurora teal/sans-light,
  blossom rose/serif italic (Android system fonts only). Champagne on cream deepened to #94703c.
- v1.0.18 + iPhone 1.0.7 (27 Nov, BOTH BUILT OK — Android run 18 https://github.com/drdilips1/bytewatch-stremio-addon/releases/tag/audibrisk-v1.0.18 ; iPhone https://github.com/drdilips1/audibrisk/releases/download/ios-1.0.7/Audibrisk.ipa ; dream list 1–5): Continue card line
  (`ContNote`: `awayText` "Back after 9 days — you were 42% in · your note…" after ≥7 days, else
  `finishText` from shared finishGuess "Finish by Thursday"); player: "Welcome back after N weeks"
  (shared state.awayDays ≥14) and a late-night (22–4 h) "☾ Sleep in 30 min?" chip (`Bedtime`, ×
  hides 8 h); book page: author / narrator tappable → `PeoplePage` (route `people`, audible
  byAuthor / byNarrator); `SeriesStrip` (audible.series, ✓ finished via sameBook, this one ringed).
  NOT done: #6 "save the next few hours" — shared applyLocal treats a saved book as complete
  (would hide the unsaved parts); needs a shared downloads change — ask first.
- v1.0.20 (27 Nov, BUILT OK — run 20, https://github.com/drdilips1/bytewatch-stremio-addon/releases/tag/audibrisk-v1.0.20 , Android only): books TorBox / RD saved under their torrent id
  ("f02291ff3ffb…", user screenshot) get a real name — `fixCodeNames` (books.js, from refreshCloud
  and Your library): catalogue book it was played as (`links`), else `nameFromParts` (what the
  file names share, numbers stripped) + shared meta lookup for author/cover; saved with shared
  setFix (so the player, search and covers use it too); one at a time, ≤20 a run. `withCover`
  shows fixed titles. Not covered yet: title/author swapped by the shared name splitter ("Neil
  Gaiman, Dirk Maggs 2020 / The Sandman") — the noted Find-cover rename would fix it by hand.
- Fix (26 Nov, committed, not built): place and speed lost after hours ("from 0", book page Play).
  Cause: Real-Debrid re-adds the copy under a NEW id when the old one won't serve (expired /
  hoster unavailable) → no saved place/speed for that id. Now `earlierPlace` (logic.js) finds the
  latest unfinished place of the same book (`sameBook`: title + author surname) under another id
  and `play()` / `resume()` pass its percent; `carryPrefs` copies speed/boost (bookPrefs) to the
  new id (also in the auto-rescue). Also fixed: Your library was hidden with no debrid even with
  Want to listen / Finished books. Cross-app / cross-phone sync still an open question (options
  1–3 given to the user: opt-in own-server sync, Audibrisk-only sync, or Back up / Restore).
- Personal sources (26 Nov): the user's EXTto / RuTracker stay OFF the public bundle (personal
  worker; the build bans audiohubapp). The user adds them on their own phone via Settings → Sources
  → paste: https://api.audiohubapp.com/addons/extto.json and …/addons/rutracker-audiobooks.json.
  `syncSources` now drops retired ids only for the app's own copies (no url), so pasted ones stay.
  Also (26 Nov, user asked): the personal worker `inkwell/workers/audiohub.js` (shared with
  Audiohub+) serves /addons/audiobooks.json — every audiobook addon on it (ABB, Knaben AudioBooks,
  EXTto, RuTracker; contentType audiobook, new ones join by themselves). Needs a redeploy (paste).
- NOTED (29 Nov): iTunes Search as another automatic cover source (free, no key; good square
  audiobook covers where Audible misses, e.g. torrent books with odd names) — offered, waiting.
- NOTED, not built (24 Nov, user "just note"):
  - Covers for badly named books (26 Nov, user "note down"). Auto finder (shared meta lookup:
    queryFor tidies, `plausible` needs ≥60% of the hit's title words in the name) gives nothing for
    glued words ("AtomicHabits"), codes ("HP7"), misspellings, author-only folders, other
    languages. Plan: (1) Find cover gets an editable search box, prefilled with the tidied name;
    (2) picking a cover can also fix the shown title + author (setFix title/author, used by
    withCover/search); (3) smarter auto guesses in Audibrisk before giving up — split
    "Author - Title", split glued CamelCase, drop "Book 3 –"/codes, title alone — still requiring
    a sensible match (never a wrong cover).
  - iPhone: Save / download for offline (needs a shared iOS downloads plugin — shared native code).
  - ChatGPT list — already in: one-tap resume, copy fallback keeping place, theme dice, chapters,
    continuity across files, sleep fade (shared player fades out). Worth doing: search your own
    library first (cloud/phone), shake to extend sleep, a small private "your listening" card
    (shared stats exist), playback-reliability check (resume after restart, expired links,
    file-to-file joins, Bluetooth/lock screen). Needs shared native: download-ahead cache, widget.
    Don't add: AI recommendations, podcasts, social, profiles, cloud accounts, discovery feeds.
  - Personality: user's/ChatGPT's "D" (elegant outside, capable engine) — keep the surface as
    plain as "C" (search, play, resume); extras only via long-press / More.
- Not Audibrisk (noted for Audiohub+): user asks for Mobilism as an in-app username/password login
  that re-logs in by itself when the site logs out, opening the website only if that fails.
- v1.0.24 + iPhone 1.0.14 / build 14 RELEASED (4 Dec, runs #24 / #14 OK; public APK, IPA and SideStore source checked).
- NOTED (5 Dec, user's ChatGPT plan "D: minimalist luxury outside, pro playback engine inside"):
  a playback-reliability cycle before new features: (1) audit the engine (2) zero lost progress
  (3) debrid links renewed + resume at the same second (4) background never stops (5) watchdog /
  seamless file changes / few quiet retries then a clear message (6) torture tests (12 h file,
  overnight, 20 file changes, expired link, force-stop, phone restart) + metrics; polish later
  (per-book speed, extend sleep from the lock screen, haptics). Audit first, report, wait for OK.
  Much exists already (shared): Media3 foreground service, lock screen / Bluetooth, next 3 parts
  queued in Android's player, 20-min link refresh, stuck-buffering reopen, place saved on pause +
  ticks, auto-rewind. Engine = shared android/ + src/lib/player.js → fixes need a warning.
- OPEN BUG (4 Dec, user): v1.0.24 Android, a TorBox book stops a few minutes after the screen goes off, with
  no message; battery setting "Optimized". New since v1.0.23 (first build with the shared Audiohub+
  screen-off code: MainActivity away() → InkwellPlayerPlugin ticks every 3 s instead of 0.5 s, html[data-away]).
  Ruled out: Brisk B1–B3 (failure swap / next part use player.subscribe, not usePlayer). Suspects:
  the page's JS throttled / frozen after ~5 min hidden, so queueAhead (TorBox links for the next 3
  parts, player.js ~753) or advanced() doesn't run; or Android freezing the app (Optimized).
  5 Dec: user tested battery "Unrestricted" → it KEEPS PLAYING. So Android puts the app to sleep.
  Nothing in the code asks for it yet (no REQUEST_IGNORE_BATTERY_OPTIMIZATIONS anywhere). Plan (shared
  android/, warn first): manifest permission + a player-plugin method isBatteryFree / askBatteryFree
  (Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS); Audibrisk asks once, the first time a
  cloud book plays (calm sheet: "Keep playing with the screen off?"), plus a Settings row. Also
  find in the audit why v1.0.23 didn't need it (3 s away ticks?). User said OK to the audit (5 Dec):
  next window = playback audit (report only) + this fix. If that fixes it: Audibrisk asks for
  "ignore battery optimisation" once (shared native?) and/or keep 0.5 s ticks for Brisk. Fix needs
  shared android/ code → warn the user first (Audiohub+ uses it).
- iPHONE BUILD RULE (user, 5 Dec — don't get the GitHub account flagged again): iPhone builds are
  batched — ONE iPhone build per 4–5 Android builds, carrying everything since. "Build" alone = Android
  only (`[release brisk]`, never `[build brisk ios]`). When 4–5 Android builds have gone out since the
  last iPhone build, ask "Build iPhone too?" with the next Build; only on his yes add `[build brisk ios]`.
  Counter: last iPhone build = 1.0.23 (matches Android v1.0.32, 10 Dec). Android builds since then: 0.
- DONE 6 Dec (committed + pushed, NOT built): book page "About this book" — useBookExtra (screens.jsx)
  fetches missing description / narrator / length / year / series / rating when the page opens
  (au: → audible.details, others → shared meta lookup, one per page, kept for the session); only
  fills gaps. Sample: handoff/samples/brisk-book-about.png (faked Audible reply; Audible is blocked here).
- DONE 6 Dec (committed + pushed, NOT built): Home — search moved ABOVE the greeting + big picture
  (user kept the large scene; samples A/B/C in handoff/samples/brisk-home-*.png were superseded by
  this). Ready-to-play-now tiles open the BOOK PAGE (details, rating, Play) instead of playing, and
  show ★ rating · count (findReadyNow keeps rating / ratings / year). Night scene: moon reflection
  as soft glints (was a grey block). Library / Continue taps still play at once (hold → menu → Book page).
- DONE 5 Dec (committed + pushed, NOT built; user's screenshot): (1) "Ready to play now" row boxed like
  the library (.b-row-item, same frame). (2) A tap on a Ready book was slow: it was kept as a bare
  catalogue book, so play() searched every source again. findReadyNow now keeps up to 3 ready
  copies per book (`copies`), resume() plays with them (falls back to the usual search if none
  opens); lists saved without copies are scanned again once. (3) playIt opens the player at once:
  books.js `opening` { book, status } → player.jsx Opening view (cover, title, spinner + status from
  prepare's onStatus) until playBook takes over; on error it closes (if nothing else plays) + toast.
  What's new EDITION 6. Checked in the browser (seeded Ready list): boxes OK, tap → player at once,
  "Opening on TorBox…" → "Adding to TorBox…" (no search).
- v1.0.26 + iPhone 1.0.16 / build 16 RELEASED (5 Dec, runs #26 / #16 OK; public APK + IPA checked 200; SideStore source 1.0.16 / build 16).
- DONE 5 Dec: boxed library tiles, user picked sample C
  (handoff/samples/brisk-covers-*.png): brisk.css `.b-grid .b-tile` frame (light line + shadow,
  dark glow, no glow on iPhone), rows same height, cover at top; gold `.b-tile-det` line from
  logic.js tileDetail(progress) — "6h 10m left" / "Finished", nothing for unstarted books.
  What's new EDITION 5 (repeats the screen-off line, since v1.0.25 may not have been opened yet).
- v1.0.25 RELEASED (5 Dec, run #25 OK; public APK checked 200; no iPhone build — nothing changed there). WAITING: user tests screen-off playback.
- DONE 5 Dec (user "Build 1 & 2 and only for Audibrisk"): fix options 1 + 2.
  (1) brisk/power.js + brisk/android-java/BriskPowerPlugin.java (Audibrisk-only plugin "BriskPower":
  isFree / askFree / openAppSettings), copied in and registered by rebrand.mjs, which also adds
  REQUEST_IGNORE_BATTERY_OPTIMIZATIONS to the manifest. One-time sheet "Keep playing with the
  screen off?" (app.jsx KeepPlaying) the first time a streamed book plays while battery is
  Optimized; Settings → Playback row (Allow / Change). (2) rebrand.mjs patches InkwellPlayerPlugin's
  link resolver (publicjava.mjs torboxResolver) so torbox:// parts get a fresh link natively
  (CarTorbox); power.js sends the TorBox key (setCarTorbox) and turns on player.setNativeQueue
  { address: torboxAddress, ahead: 40 }. Shared JS touched but changes nothing for other apps:
  player.js setNativeQueue (opt-in, default off) and debrid.js tracks carry tb {kind,param,id,fileId}
  (finished downloads only). Shared android/ untouched. What's new EDITION 4. Java checked with
  stub classes only (no Android SDK here). To test after Build: Optimized battery, a TorBox book,
  screen off for 30+ min.
- AUDIT 5 Dec (report only, no code changed). Likely cause of the screen-off stop: Android 12+ won't
  let an app restart its foreground (playing) service from the background unless battery is
  "Unrestricted". Media3 drops the service out of the foreground whenever the player is ENDED or IDLE
  (after an error). That happens when (a) the queue runs out: only the next 3 parts are queued
  (player.js AHEAD = 3), and queueAhead / ended() / recover() need the page's JS to fetch fresh
  TorBox links; or (b) a network error makes the player go IDLE. JS then calls load() from the
  background, Media3's startForeground is refused (Optimized), the app counts as cached, and
  Android freezes it: silence, no message. Unrestricted is an official exemption, which fits the test.
  Why 1.0.23 seemed fine (not proven, no logs): 1.0.24 brought in about 420 lines of shared player code,
  not just the 3 s away ticks. New: 12 s stall watchdog that re-fetches the link and reloads the part
  (player.js waiting()); away ticks 0.5 s → 3 s (fewer bridge calls into the page, so the page's timers
  idle more); html[data-away]; speech-pause decode on resume. The ticks don't stop audio themselves.
  More likely, the page answers more slowly when hidden, so short TorBox parts use up the 3 queued
  ones before JS refills the queue.
  Fix options: (1) battery exemption ask (planned, shared android/); (2) shared native: queue TorBox
  parts as torbox:// addresses resolved natively (CarTorbox.resolve already does it for the car), so
  part changes never need JS; (3) keep the service in the foreground through a part change / short
  error (Media3 option or a short grace period); (4) queue more than 3 parts. Ask user before 2–4.
- DONE 4 Dec (committed, NOT pushed / built; user "build whatever you recommended"): B1 brisk.css
  html[data-away] pauses animations + hides .b-book-bg blur + mini-player backdrop blur; B2 books.js
  job check ~60 s while !seenNow() (20 s when seen); B3 player.jsx usePlayer skips redraws while
  away, catches up on data-away / visibilitychange. F3 + F4 already exist in the shared player
  (catchUp on resume, end-of-chapter sleep + fadeOutAndPause) — nothing to do. Also fixed the
  public-only build failure: shared src/lib/hosting.js (Audiohub+ c3d33b6) put dl.audiohubapp.com +
  the private repo's Pages link in; vite.brisk.config.js EDITS now swaps them for audibrisk links.
- SUGGESTED (4 Dec):
  Battery (Audibrisk already gets the shared screen-off fixes: MainActivity sets html[data-away],
  shared player reports its place every 3 s while away): (B1) brisk.css: pause animations +
  drop the blurred book background / mini-player backdrop blur under html[data-away] (copy of
  src/styles.css rule); (B2) books.js job check: 20 s → 60 s while away / hidden, back to 20 s on
  return; (B3) player.jsx: skip setS re-renders while away (no one sees them); (B4) a "Battery saver"
  switch: no blur, no scenes, no glow — plain colours (AudioYam's light-look switches).
  Features: (F1) iTunes covers (still waiting); (F2) Find cover with an editable search box (noted
  26 Nov); (F3) auto-rewind by time away (Audiohub+ catchUpFor: short / a day / longer);
  (F4) sleep timer "end of chapter" with a 30 s fade (AudioYam idea); (F5) shake to extend sleep
  (Audiohub+ has it, Android); (F6) search your own phone/cloud books first; (F7) small private
  "your listening" card (hours this week, streak) from shared stats; (F8) friendlier network errors
  (Audiohub+ formaterror.js explainNetError).
- FIXED 6 Dec (after v1.0.28): Ready row still missing — the cut-off 1.0.27 scan left a 1-book list stamped
  "today", so no rescan for 24 h and the row (needs ≥2) stayed hidden. Now: a row under 4 books is
  rescanned after 1 h, and the row shows with even 1 book. Built as v1.0.29 (RELEASED).
- DONE 6 Dec (v1.0.28, RELEASED): taps flipped (user agreed to my split): Ready to play now tap → plays at once
  (hold → Book page); library tap → playIt only if partway (tapPlays in logic.js), else book page.
  Continue card + search results still play. EDITION 7.
- FIXED 6 Dec (after v1.0.27): Ready to play now vanished after a tap. The daily rescan (forced once on
  1.0.27 as old lists had no kept copies) replaced the row with its first find (1 book → hidden) and then
  paused while playing. Now the old row stays until the new one is as long or the scan ends; an Audible
  failure or <2 finds keeps the old row. Unbuilt.
- DONE 6 Dec (unbuilt): "Skip intro & credits" switch in Settings → Playback (settings.skipCredits, on by
  default, same as the player sheet's switch, now also named so). Playback heading shows on iPhone too.
- WAITING 15 Dec: Premiumize library showed only finished transfers (cleared on premiumize.me → empty
  library though books are in My files; Reddit report via the AudioYam session). Fix ready, NOT applied:
  handoff/patches/premiumize-myfiles.patch (shared inkwell/src/sources/moredebrid.js: transfers + My
  files root, one level deeper, CD/Disc/Part rule, dedupe; + tests; all 465 tests pass). Shared with
  Audiohub+, Hearth, Duet — asked the user: apply shared + build Audibrisk, or Audibrisk-only?
  Apply with: git apply handoff/patches/premiumize-myfiles.patch
- DONE 10 Dec (v1.0.32 RELEASED, user "remove Deep Search from public build"): audio-sources.json now only
  AudiobookBay + Knaben (public worker); Deep Search manifest kept in brisk/deep-search.json (tests
  only). Installs that already have it keep it (not retired; installSources still sets its service).
  vite.brisk.config EDITS drop Audiohub's Ink & Echo suggestions from sourceaddons.js, so no
  inkandecho address / client id is in the public bundle. iPhone 1.0.23 (10 Dec) matches — AltStore source 1.0.23, IPA 200.
- 10 Dec: user confirmed SCREEN-OFF PLAYBACK WORKS (v1.0.25+ fix). User plans to post Audibrisk on
  r/TorBoxApp himself ("made for TorBox", independent; no README/growth push — word of mouth only).
- DONE 10 Dec (v1.0.31 + iPhone 1.0.21 / build 21 RELEASED — public APK + IPA 200, AltStore source 1.0.21; user "short tour on first run" + "build iPhone to match"): tour.jsx —
  4 cards (search/tap; debrid + ⚡ Instant + LibriVox; shelf + hold a cover; player + screen off),
  Skip / Next / Start listening; fresh installs only (briskTourSeen default true, main.jsx sets false
  when !briskV); Settings → About → Show the tour. Samples handoff/samples/brisk-tour-*.png.
- DONE 6 Dec (v1.0.30 RELEASED, user "Build 1 to 4" + Skip intro switch):
  (1) findReadyNow: non-fiction only (logic isNonfiction: Audible category ladders, any fiction
  category excludes), woven (logic weave) from best sellers / popular today (18 mo) / all time
  (≥4.3★, ≥2000 ratings) / new & trending (6 mo) of audible.pool for 6 subjects; kind 'nonfiction-1'
  forces one rescan; up to 10 books. (2) Find cover: editable search box (prefilled with
  logic nameGuesses for messy names), "Use its title & author too" (on for messy names) → setFix
  title/author + patchBook if playing. fillCovers tries up to 3 nameGuesses after a miss (still
  `plausible`-checked). (3) iTunes was ALREADY an automatic source (shared meta lookup order:
  Audible, Apple audiobook, Google, Open Library, Apple ebook) — the guesses now reach it too.
  (4) Reliability, Audibrisk-only: watchConnection — offline error → one plain toast; back online →
  fresh links + same spot by itself. Not done (shared/native, needs a phone): Android saving the
  native place if the app is killed while the page is asleep; torture tests. NB F3/F4 in the
  ideas list already existed (catch-up rewind, end-of-chapter sleep fade).
- (was NOTED) Ready to play now should be
  NON-FICTION ONLY, drawn from: best sellers, popular today, popular all time, new & trending
  (Audible non-fiction lists/categories; mix + dedupe, still only books instant on the service, skip
  yours). Replaces the current all-genre bestsellers source in books.js findReadyNow.
- SUGGESTED 6 Dec (user asked for new ideas; waiting for his pick; I recommended 1 + 2):
  (1) "New from your authors" weekly row — Audible new releases by authors you finished / are on,
  only instant ones (findReadyNow-style check), same tiles + book page; (2) shake to add 10 min to
  the sleep timer (shared native setShakeWatch exists; Android); (3) save ahead on Wi-Fi while
  charging — next ~2 h of the current book; (4) private Sunday "your week" card (hours, finished,
  next in series; no streaks); (5) Ready-to-play-now mixed with bestsellers from genres you finish;
  (6) friendlier network errors (Audiohub+ formaterror.js explainNetError); (7) battery-saver switch
  (plain colours, no blur / scene).
- Pending / ideas: optional "Add your own source link" under Settings (recommended: keep built-in
  sources, offer adding one as an advanced option); public release link; notification-shade alert (on hold — user said avoid for now).

## GitHub safety (account flagged 28 Nov 2026 — always follow)
1. Ideas any time: note them (ROADMAP / this file); code and test changes freely in the session.
2. Push (save to GitHub) at most once a day — all the day's commits together.
3. No builds unless the user says "Build". The last commit of every push has `[skip ci]` in its
   message (GitHub only reads the newest one), so nothing builds.
4. On "Build": one push whose last commit has no `[skip ci]`. At most about one build a day across
   all apps together.
5. A refused push (403, "flagged", "reconnect"): tell the user once, keep the commits, don't retry.
6. Back up now and then: `git bundle create <app>.bundle --all`, check with `git bundle verify`, send
   it to the user.
7. Signing: publish only apps signed with the app's usual key; never sign with a new or different key
   without asking the user first (a different key won't install over the existing app).
8. Never put keys, passwords or tokens in chat or in commits.
