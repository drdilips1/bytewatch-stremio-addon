# Audibrisk

Search any audiobook and play it: streamed through your TorBox or Real-Debrid, or saved for offline.
Covers and details come by themselves (Audible's catalogue). Settings: TorBox, Real-Debrid,
AllDebrid, Premiumize (any or all), a folder on the phone, and a folded Sources list. Free LibriVox books play without any key.

- Screens and look: `brisk/` — one screen (greeting, search, Continue listening, Your library),
  book page, player (Speed · Sleep · More), settings sheet; light / dark / auto and a scene dice. Player engine, downloads and debrid code are Audiohub's own (`src/`).
- Sources: `brisk/audio-sources.json` — AudiobookBay and Knaben AudioBooks from the public worker
  (sources.booksources.workers.dev) and Deep Search (Ink & Echo's search, renamed; id unchanged). Kept in step on every start;
  ids under `retired` are removed from existing installs by themselves. Plus LibriVox (free).
- Play picks the best copy: ready-to-stream on your debrid first, then M4B, then seeds.
  The book page shows the copies as small boxes (Instant, or seeds · size · format) to pick by hand.
- Build: a commit with `[build brisk]` in its message → a private test pre-release `audibrisk-v…`.
  `[release brisk]` also publishes it in the public repo drdilips1/audibrisk (in-app updates read
  that; needs the AUDIBRISK_PUBLIC_TOKEN secret).
- Public-safe: `vite.brisk.config.js` leaves out Audiohub+-only code (Mobilism, Libby, Anna's,
  Bookshare, tracker, personal sync/relay) and fails the build if any of it is left;
  `rebrand.mjs` + `publicjava.mjs` do the same for the Android side in CI.
- Icons / splash: `node brisk/make-icons.mjs` → `brisk/android-res/`.
- Pure rules in `brisk/logic.js`, tested by `brisk/brisk.test.js` (part of `npm test`).
- v1.0.9: first public-safe build (stripped code, in-app updates from drdilips1/audibrisk).
- v1.0.10: first public release (drdilips1/audibrisk) — free books in the top 10, Deep Search follows your service.
- v1.0.11: ready before you tap, what worked ranks first, next in series + Get ready, chapter names for multi-file copies, Ready to play now.
- iPhone: built in the public repo drdilips1/audibrisk from a kit (brisk/ios-kit), AltStore source on its Releases page.
- v1.0.12: Audible ratings, faster search with your own books first, catalogue covers for cloud books, Find cover.
- v1.0.15: the premium redesign (champagne, Midnight, new Now Playing, nine scenes, library sort/list), What's new card, Report a problem.
- v1.0.16: dice changes the whole look, Dream mode, bookmark notes, Want to listen / Finished, 0.5–3× speeds, listening line, Back up / Restore.
- iPhone 26 Nov: build for the user's wife (redesign + all features of v1.0.16).
- v1.0.17 + iPhone: finish line, welcome back, bedtime offer, tappable names, series strip, place kept across new Real-Debrid ids.
- iPhone: build number now matches the SideStore source (SideStore refused 1.0.7: app said build 4, source said 1.0.7).
- v1.0.19: real names for books saved under a torrent id.
- v1.0.21: first release since v1.0.10 — everything since (redesign, Dream mode, names, place kept…).
- v1.0.22 + iPhone: chapter order fixed for unevenly named files, Now playing on the book page and the Continue card.
- Screen-off playback (5 Dec): asks once to run in the background (BriskPower, added by rebrand.mjs); TorBox parts queued as torbox:// and fetched by the phone's player.
- Boxed library tiles with time left / Finished (5 Dec, sample C).
- v1.0.27 (6 Dec): player opens at once, Ready to play now tiles open the book page with ratings, About this book, search above the picture.
- v1.0.28 (6 Dec): Ready to play now plays on tap; library taps play only books partway through; Ready row kept while it refreshes.
- v1.0.29 (6 Dec): Ready to play now shows with one book and refills within the hour.
- v1.0.30 (6 Dec): non-fiction Ready row, Find cover search box + name fix, cover guesses, back-online resume, Skip intro switch.
- v1.0.31 + iPhone (10 Dec): first-run tour; iPhone brought up to date.
- v1.0.32 (10 Dec): Deep Search no longer built in (AudiobookBay + Knaben only); existing installs keep it.
- iPhone (10 Dec): rebuilt to match v1.0.32 (Deep Search no longer built in).
