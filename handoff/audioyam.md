# AudioYam (public)

- Code: `drdilips1/Audiohub` (clone to `/home/user/audiohub`), work on branch `work`.
- Subreddit: r/audiohubapp (https://www.reddit.com/r/audiohubapp/) — in Settings → Issues & support (report.jsx
  SupportLinks) and the README on `work` since 22 Nov; put it in Reddit posts.
- Release: push `work` → `main` publishes Android `v1.0.N` (in-app update) and the web app; push to
  `test` builds a test APK only. iPhone: `.github/workflows/ios.yml` — **manual only** since 21 Nov
  (Actions → AudioYam iPhone app → Run workflow; each run publishes `ios-N` and updates the AltStore
  source `releases/download/ios-source/altstore.json`).
  Every AltStore-destination build also uploads to the fixed release `ios-latest`
  (releases/download/ios-latest/AudioYam.ipa — the link to give iPhone users; live since iPhone build 8, 23 Nov,
  from `work` 9d9d1a0 — build 8 also has the bookmark / highlight deletion fixes). It used to start on any push touching ios.yml;
  run 2 started that way on 21 Nov and was cancelled during install (nothing published).
- Latest released (22 Nov, "release"): Android v1.0.42 + web + iPhone ios-5 from `main` 87bb711 — cloud EPUBs
  (ad/pm/dl/en) open, Goodreads CSV-only with steps, reports skip "already registered". No new What's new card.
  On `work` after it (not released): subreddit link in Settings / README (998a5be).
- Before that: (21 Nov, user said "build and release"): Android v1.0.39 + web app from `main` ed4b61f
  (= `work`), iPhone ios-4 (run 4, AltStore source updated). Everything in the "On `work`" notes below is in it.
  Reddit post text for 1.0.39 given to the user (incl. public addon pack sources.booksources.workers.dev/addons/all.json).
- Earlier: Android v1.0.36; iPhone ios-1.
- Built 21 Nov (user said "build"): iPhone `ios-3` from 26aa8e2 (run 3; files + player + transcribe plugins in;
  AltStore source updated) — not tried on a device yet. Android test APK from dea8d92 (run 38, release
  `test-build` / AudioYam-test.apk, not an update); run 37 failed: shareImage was in InkwellWebPlugin twice
  (AudioYam already had it lower down — only mailFile was missing). Not on `main`: Android v1.0.37 / web
  only when the user says release.
- On `work`, not released yet (17 Nov): quiet logo (theme colour), instant play, glow fade, duplicate-send fix,
  banner title fit, Goodreads messages, iPhone build.
- On `work`, not released yet (21 Nov, commits 547800a + 8c459ed) — port of Audiohub+ 678ea9e → 3f408eb:
  - iPhone own files: `ios-plugins/files` (InkwellLocal) + Info.plist UIFileSharingEnabled /
    LSSupportsOpeningDocumentsInPlace in ios.yml → Files app → On My iPhone → AudioYam; Library folder
    button / Settings → Your files on this phone: Add folder / audiobooks, Add EPUB / PDF, Rescan.
  - iPhone native player `ios-plugins/player` (InkwellPlayer, AVQueuePlayer) in ios.yml — not yet tried on
    a device; if it misbehaves, drop it from the two lines in ios.yml (falls back to web-view audio).
  - Android Auto screen off (onStop wake, setSkips, setCarLoading); AllDebrid / Premiumize / Debrid-Link
    (`moredebrid.js`); Usenet (Easynews + Newznab → TorBox, `usenet.js`, `usenet-results.jsx`); Real-Debrid
    downloads grouped on every device (`rdgroups.js`); Send to Kindle any SMTP (`smtp.js`; GmailSender.java +
    mailFile/shareImage added to InkwellWebPlugin — AudioYam's JS already called them, the Java was missing);
    Delete a book (+ cloud); newest first, a row per service on Home; Settings search; source boxes; book page
    audio files beside ebook files, ♡ by 👍/👎; long-press Play for catalogue books (playScene, no getplay.js);
    addon lists merge across devices (`addonmerge.js`); addon "Your details" headers + errors/partial shown;
    Get the ebook for Live text: best 3 per source with covers; iPhone lighter (html.ios); What's new `nov-2026g`.
  - Left out (private or not on AudioYam): Libby, Mobilism, Anna's, Bookshare, Book Hunt (worker, KEEP id,
    in-app-only filter, forum `downloads`), MAM / getplay.js, Knaben ebook torrents via debrid (needs
    unported onDownloadProgress / stopAutoEbook), spine shelf, ebookfile test (Mobilism). (Find books / Found added later, see below.)
  - Scrubbed: the user's first name / e-mail prefix in comments (Home.jsx, format.js — format.js was
    already public before). Still in the repo from before (old data clean-ups, ask before removing):
    `main.jsx` removes `inkwell:libby*` keys; `addons.js` RETIRED regex names Anna's Archive. The generic
    "your own tracker site" setting (Tracker.jsx, qbit.js) is old and not MAM-specific.
  - Checked: npm test (98), lint, vite build. Android Java not compiled here (no SDK) — first test APK
    (push to `test`) will tell.
- On `work`, not released yet (21 Nov, 05c2251): Find books (`lib/findbooks.js`, `screens/FindBooks.jsx`,
  route `find`, Discover camera button, Library ⋯ → Find books, Library → Found shelves + Edit) — cover / barcode /
  shelf / page photo, screenshot, pasted link or list; Android share-in of text / images (manifest SEND
  text/plain + image/*, InkwellLocalPlugin takeBook). `lib/getplay.js` is AudioYam's own (your copies →
  debrid sources → Audiobookshelf; no MAM / home-server step), also used by press and hold → Play.
  tests/findbooks.test.js. Photos need a Gemini / Claude key; barcode reader is Android's (none on iPhone).
- On `work`, not released yet (21 Nov): Cloudflare traffic fix from Audiohub+ 05a5761 — `lib/backoff.js`
  (tested), `lib/answers.js`, http.js waitFor/noteAnswer (localStorage `inkwell:backoff`), Goodreads out of
  RELAY_HOSTS / RELAY_ALLOWED and never sent from the web app, ratings.js refusals kept, hardcover.js gql kept
  24 h; `relay/index.ts` v9 (exports keepHours for tests/backoff.test.js; the shared workers/audiohub.js is not
  in AudioYam). People who host their own relay need to redeploy it for v9.
- What's new `nov-2026g` (user's choice, 9fda872, after the test builds): cloud services + Usenet, Send to Kindle,
  own audiobooks on iPhone, Find books, Delete a book, Android Auto, iPhone player, Settings search. "Fewer
  wasted requests" card dropped; no cards for the card frame, logo, instant play etc.
- On `work`, not released (22 Nov, Reddit report): EPUBs from Premiumize / AllDebrid / Debrid-Link / Easynews opened
  blank at 0% — `isCloudEbook` (epub.js) only knew tb|rd|src|loc, so they went to the Gutenberg loader. Now
  tb|rd|ad|pm|dl|en|src|loc; tests/ebookroute.test.js. Same bug in Audiohub+ (told that window).
- On `work`, not released (22 Nov, 81262d6): Goodreads Connect "refused" for public profiles — ported from Audiohub+
  8eed093: BROWSER_HEADERS (http.js) on Goodreads RSS / search / auto_complete / book page, request opts.force for
  Sync. Left out: the hidden-browser fallback (AudioYam has no pageVisit). Not checked against Goodreads live.
- On `work`, not released (22 Nov): Goodreads refusal shows Goodreads' HTTP code and logs each shelf's answer
  (5b025bc) — the user sees "Goodreads refused" on their own public profile in 1.0.39; next step depends on the
  code (403 → hidden browser like Audiohub+, 404 → needs the RSS key). Report a problem skips Capacitor's
  "plugin already registered" warnings (ef21df5).
- 22 Nov: user's own public profile gives HTTP 404 on list_rss without key (test APK 1.0.40). Fix on `work`
  d4985d9: on an all-404 sync without key, `findKey` reads the key from review/list/<id>?shelf=read
  (`keyFromShelfPage`, tests/goodreadskey.test.js), saves it and retries; logs "Goodreads key" / "Goodreads sync".
  Test APK 1.0.41 (run 41) built — waiting for the user's result. Next release will be 1.0.42.
- 22 Nov result: Goodreads RSS feeds are gone (every list_rss 404, the shelf page has no RSS link, even on the
  website). User decided: CSV only. Settings → Goodreads now shows the 4 export steps (Chrome, not the Goodreads
  app — it can't save the file; goodreads.com/review/import → Export Library → "Your export from …" link →
  Downloads → Import CSV) + "Open Goodreads export page" (Capacitor Browser). Profile sync, findKey, the
  pull-to-refresh sync, request opts.force and tests/goodreadskey.test.js removed; a saved userId is cleared.
  BROWSER_HEADERS kept for ratings. On `work`, not released; next release 1.0.42.
- On `work`, not released (22 Nov, r/audiohubapp report "import on iOS keeps spinning"): ported Audiohub+ 0d35043 —
  InkwellLocal documentPicker copies through NSFileCoordinator (`copyCoordinated`) so iCloud Drive files not yet
  downloaded are fetched first. Not compiled or tried on a phone; needs an iPhone build (manual ios.yml).
- On `work`, not released (23 Nov, Reddit question "Send to Kindle just downloads"): direct mail needs the Android
  InkwellWeb plugin (mailFile); iPhone / web only download. Settings → Send to Kindle now says so on iPhone / web
  (`canMailHere` in kindle.js) and the download shows a toast with what to do. A real iPhone sender would need a
  native Swift SMTP plugin (pending idea, not started).
- TestFlight (23 Nov, user asked; Apple Developer enrollment submitted Fri 20 Nov, still pending Mon): ios.yml has
  input `destination` (altstore default | testflight). testflight = archive signed via API key
  (-allowProvisioningUpdates, cloud signing) + exportArchive method app-store-connect destination upload; skips
  release / AltStore steps. Secrets needed: APPLE_TEAM_ID, ASC_KEY_ID, ASC_ISSUER_ID, ASC_KEY_P8 (Admin key);
  app record app.audiohub.player in App Store Connect. VITE_IOS_CHANNEL → Settings card says TestFlight. Icon
  flattened (no alpha). Plan: full app for INTERNAL testers only (no review); public TestFlight/App Store =
  store edition (store-edition/STORE_PLAN.md). Not run yet (on `work`, needs the account).
- 23 Nov, iPhone first (user: "do 1 to 5, Android can wait"): ported Audiohub+ eca3784 (lib/mime.js + tests, mime on
  TorBox / RD / more-debrid tracks, player.js passes it; Swift player out-of-band MIME + video off), 41dac5c (player
  percent-encodes links, "Cannot Open" → clear message + safety net), 16d4c06 (Text on >900 MB parts from the
  server), 7b94708 (CFBundleURLTypes audiohub in ios.yml). Player + transcribe Swift now identical to Audiohub+
  (compiled there in build 124). With the Files-import fix: iPhone ios-6 from `work` 56ba5b6 — built 23 Nov (compiled; plugins + audiohub://
  scheme in; AltStore source updated; SideStore post text given to the user),
  Android not released (work is ahead of main: Goodreads-free since 1.0.42 plus these).
  Not ported (user's list B): iPhone unpack (.zip/.rar), Easynews relay, revive.
- 23 Nov: Send to Kindle on iPhone (user said yes): new `ios-plugins/mail` (package inkwell-mail-ios, SPM
  InkwellMailIos, jsName **InkwellMail** — not InkwellWeb, so iPhone doesn't claim Android's other native parts).
  mailFile(url, name, mime, to[], from, password, host, port, security, user) like Android GmailSender: URLSession
  download, ≤18 MB, web-page check, SMTP over Foundation streams (SSL before open, STARTTLS mid-stream via
  socketSecurityLevel), AUTH LOGIN, base64 MIME. kindle.js: canMailHere = Android || iOS plugin; sendsDirect uses
  it; web-only note in Settings. Added to ios.yml install. AudioYam-only (Audiohub+ doesn't have it yet).
  iPhone ios-7 from abb66bc BUILT 23 Nov (compiled, InkwellMailPlugin in the app, AltStore source updated) — not
  tested with a real mail server / Kindle yet.
- iPhone vs Android gaps (list given to the user 23 Nov): offline downloads, Send to ABS, skip silence / boost / sleep
  detect, in-file M4B chapters, CarPlay, natural voices + read aloud screen-off, voice asking, Siri, open-with EPUB,
  share-in to Find books, native save/share, in-app update, backups outside the app, tracker browser, widgets.
  Suggested order: offline downloads → open-with + backups in Files → proper sharing.
- GitHub issues (23 Nov check): #10 iPhone ios-5 "Cannot Open" on TorBox (fixed in ios-6, waiting for the reporter);
  #9 bookmarks come back after delete — sync merged lists with no deletions; fixed on `work` (lib/marks.js +
  tests/marks.test.js, removedMarks synced before bookmarks, removeBookmark in store.js) — same bug likely in
  Audiohub+ sync.js (its own sync); #8 own files (answered by the user; now visible + iPhone); #11 comics idea (no
  details). Replies drafted for the user, not posted. Highlights had half the same bug (highlightsGone local only):
  now synced (mergeGone) before highlights and mergeHighlights filters local lists too (from Audiohub+'s check). Login: user said avoid built-in Supabase for now.
- 23 Nov: offline downloads on iPhone (user said build): new `ios-plugins/downloads` (inkwell-downloads-ios, SPM
  InkwellDownloadsIos, jsName **InkwellDownloads** — same calls as Android: download {url, headers, name, folder,
  job} → {uri, rel, size, location}, progress events, cancel, remove, move, publicAvailable=false, plus `paths`).
  Saved in Application Support/Downloads (excluded from iCloud backup, not Documents so InkwellLocal doesn't list
  them). downloads.js stores `rel` per part and rebuilds uris at every iOS start (container moves on update).
  Foreground URLSession + beginBackgroundTask: leaving the app pauses big downloads, the app resumes them next
  start. Send to Audiobookshelf stays Android-only (canSendToAbs). Settings → Downloads note on iPhone.
  iPhone build 9 from `work` 59b6259 BUILT 23 Nov (compiled, InkwellDownloadsPlugin in; ios-latest + source updated)
  — not tried on a phone yet. User chose Files: since 5250df1 downloads live in Documents/Downloads (Files →
  AudioYam → Downloads, excluded from iCloud backup), InkwellLocal scan skips Documents/Downloads, build-9
  downloads are moved over in the plugin's load(), `paths` also returns `missing` and downloads.js afterFiles()
  (tested, tests/iosdownloads.test.js) marks a book not downloaded from the first missing part. iPhone build 10
  BUILT 23 Nov (compiled; ios-latest + source updated) — user confirmed 23 Nov: downloads work on iPhone.
- Still Android-only on iPhone (list given 23 Nov): Send to Audiobookshelf, skip silence / boost / sleep detect, in-file
  M4B chapters, CarPlay (needs paid account + Apple entitlement), natural voices + read aloud with screen off,
  voice asking, Siri, open-with EPUB, share-in to Find books, native save/share of files, in-app update, backups
  outside the app, tracker browser, widgets. Send to Kindle built (ios-7), not confirmed with a real Kindle.
- 23 Nov: "can manage downloads but can't import local files" (iPhone). Fixed on `work`, not built: folder-mode
  copy failures were swallowed (pickFolder now returns added / failed, addFolder shows it); downloads folder renamed
  Documents/"AudioYam downloads" (scan skips only that) so a user's "Downloads" folder (Safari's) isn't skipped —
  load() moves build 9 (App Support/Downloads) and build 10 (Documents/Downloads/Audiohub) downloads over; iPhone
  buttons now "Add audiobooks (files or folders)" / "Add ebooks (EPUB / PDF)" (ebook picker greys out audio).
  Exact cause not confirmed (the user's own iPad import worked on build 10). iPhone build 11 from b00c281 BUILT 23 Nov.
- 23 Nov: Apple Developer account approved; TestFlight setup steps given (app ID app.audiohub.player, App Store
  Connect app, Admin API key, 4 GitHub secrets) — waiting for the user to add the secrets, then run ios.yml with
  destination testflight. Money model decided (store edition only, see store-edition/STORE_PLAN.md): free +
  one-time Plus + optional AI pass. `src/lib/plus.js` (hasPlus, always true here) added as groundwork.
- Porting from Audiohub+: 3-way merge per file (`git merge-file`, base = the Audiohub+ commit of the last
  port, now abafa7ac), then scrub everything private (see RULES.md) and grep.
- Pending: try the iPhone build (files + player) and a test APK when the user says "build"; Usenet only
  tested with sample answers; see ROADMAP.

## Ideas: beyond a player (noted 24 Nov, user's list, NOT started, no code)
User's 12 ideas + "social network around stories". Status = what AudioYam already has to build on.
1. **Story Companion** (spoiler-safe AI that knows your position; voice): mostly exists: Ask the book
   (askbook.js, "ask about what I'm hearing", never past your place), voiceask.js, X-Ray. Gap: one tap
   from the player straight into a spoiler-safe chat; works best with the ebook or Live Text.
2. **Character Tracker** (aliases, relations, first appearance, alive/dead at your point): partly: X-Ray
   (xray.js, people per chapter up to your place) + story-sheet knownCharacters. Gap: kept per book over time,
   relationships, status at your point, tap for a spoiler-safe profile.
3. **What If?** (non-canonical alternate scenes): new; easy with AI (own key), clearly marked "not the book".
4. **Time Machine** (search everything you've listened to): partly: Play a scene (scenefind.js, inside one
   book via its ebook), transcripts cache, bookmarks / highlights / notes, playback history. Gap: one search
   across all books (index transcripts + notes + chapter titles), jump to the moment.
5. **Dream Cast**: new; portraits = image AI (costly, rights questions with real actors' faces → keep to names
   + optional AI art, never real-photo deepfakes).
6. **Nightly Book Club**: new; needs shared accounts / server (sync is per-user Supabase today; no shared
   server in AudioYam by rule). Could start as a shared schedule link + discussion questions by AI.
7. **Audio DNA** (suspense / mystery / romance %): partly: taste.js profile, mood shelves, "why this pick".
   Gap: per-book profile shown on the book page + "experience" based recommendations.
8. **Audio Postcards**: mostly exists: quote cards / shared quote links (quoteshare.js). Gap: waveform look,
   reaction note, chapter reference; text excerpt + timestamp only (no audio clip: copyright).
9. **Mood Radio**: partly: Discover moods, bookseller.js AI picks, taste ranking. Gap: a "what do I want to
   feel" queue built from books you already have / can get.
10. **Memory Palace** (what did I learn across books, with sources): new on top of Ask the book (library mode)
    + transcripts / highlights; needs a per-user index (embeddings) — biggest but most unique.
11. **Listener Challenges**: easy; stats.js + Your year already count authors / genres / books.
12. **Living Book** (timeline of events, places, objects, open questions): extends X-Ray / Character Tracker;
    very AI-heavy.
- **Stories-not-people social layer** (who's on the same book / chapter, listening parties, voice-note recs):
  needs a shared server and accounts → conflicts with AudioYam's "no own sync server" rule; would be an
  Audiohub+ / store-edition decision. Privacy first (opt-in, no follower counts).
- **Suggestion (Claude):** agree with starting from Story Companion + Character Tracker + Time Machine — all three
  extend code that exists (askbook, xray, scenefind, transcripts) and need only the user's own AI key, no server.
  Listening Rooms / Book Club / social need a server → decide the server question first. Store edition: these
  are natural **Plus** (own key) / **AI pass** (no key) features (see store-edition/STORE_PLAN.md).

## WAITING (user away until Saturday 28 Nov, out of credit) — nothing to build until they say
- **X-Ray redesign:** sample shown 24 Nov (`handoff/samples/audioyam-xray-sample.png`, its HTML next to it): main
  screen with "In this scene" photo cards + People / Places / Topics list with round photos; character page like the
  author page (big photo + credit, aliases, quick facts First seen / Chapters / Status now, "In the story so far",
  Connections with photos, timeline of moments → play); real-person page (Wikipedia photo + bio, role in this book).
  Photos: Wikipedia for real people and adapted characters (credited), else a portrait tile in the cover's colours
  (no AI faces). Needs the X-Ray AI request to return kind (real / fictional), wiki title, connections, status at
  your point (still spoiler-safe, own key). Waiting for the user's feedback or "go".
- **Character Tracker idea:** sample shown 24 Nov (`handoff/samples/audioyam-character-tracker-sample.png` + HTML):
  who's who grouped by house / family with status dots (alive / missing / dead / unknown) and counts; relationship
  map centred on one character (family / enemies / allies lines, links appear only once revealed); "Since you last
  listened" catch-up (status changes, new people, new links), open questions so far, "also called" aliases.
  Would share data with the X-Ray redesign (one AI request per chapter gives groups, links, status). Waiting.
- Also open: GitHub replies drafted (#8–#11, close done ones) — not posted; TestFlight — waiting for the 4 GitHub
  secrets; Android / web release of what's on `work` (bookmark + highlight deletion fixes, subreddit link, Kindle
  note, Plus switch, iPhone fixes) — waiting for "release"; Support link (Ko-fi / Sponsors) — waiting for the account.
- 25 Nov: a user's video (couldn't be opened here: Streamable download refused by the session's safety check) shows
  the same iPhone problem — downloads work, importing own files doesn't. Likely on build ≤10 → asked them to update
  to build 11 and send the on-screen reason if it still fails. Suggested for Saturday (not built): log import results
  (picked / copied / failed / scan found) to Report a problem when an import adds no books.
  Reporter IS on build 11. Found (not fixed): .mp4 audiobook files aren't audio anywhere on iPhone import — picker
  types (.folder/.audio/.mp3/.mpeg4Audio/m4b → .mp4 greyed out), Swift scan `audio` set and local.js AUDIO regex lack
  mp4 → folder copied but 0 books, no error. Also: imported books only in Library → Audiobooks → On this phone (and
  Home row if the 'loc' source is on). Asked the user to get: file type, the message shown, whether it's under On this phone.
  Fix for Saturday: accept .mp4 (picker + Swift scan + AUDIO), log import results, toast where the books went.
- 25 Nov user feedback with screenshots (Android 1.0.42), all NOT fixed yet:
  1. Author page wrong / empty: Robert Greene showed "Born 1558? · 278 works" = the Elizabethan dramatist (Open Library
     name match). Fix: prefer Wikipedia, disambiguate by a book of theirs (e.g. "Robert Greene (American author)"),
     check OL works overlap with the author's known titles before using its dates/bio (people.js).
  2. Source result cards: inner boxes (TorBox / RD chips, Read / Save / Kindle buttons) a tiny bit smaller, and keep
     the "…" more button on the same row (it wraps to its own row when Kindle is there).
  3. "Show / Hide N loose matches" and "Show N more ebooks" boxes: same width as the source boxes (they're narrower).
  4. Find books from a link: sometimes only the web link comes back, not the books (need an example link; check page
     fetch failure → falls back to the raw text).
  5. Battery drain / phone hot: investigate — suspects: on-device Live Text (speech recognition), motion (breathing
     cover, glows, blurs), place saved every 4 s, frequent re-renders, background polling (Downloading for you,
     debrid status). Add a "what was busy" line to Report a problem.
  6. Home "Downloading for you" card (e.g. "Ready to play · TorBox") can't be tapped — make it play / open the book.
  7. Live Text "Get the ebook" → Download spins a long time with no progress — show status + MB progress
     (Audiohub+ has onDownloadProgress in http.js; not ported).
  8. Home top-right floating play button overlaps the search button again.
  9. Question: listen parties like watch parties? → needs a shared server (see ideas section; AudioYam rule).


## Ideas 13–22 (noted 24 Nov, user's list, NOT started) + Claude's notes
13. **Sidekick / listen to the world** (location → short history, related chapters): new; needs location permission,
    a places source (Wikipedia geosearch is free) — privacy-sensitive, opt-in only. Later.
14. **The Unheard Chapter** (AI side-scene, labelled fiction): same engine as What If? (#3); cheap with own key.
15. **Voice Constellation** (other narrator styles, keep position): only for text the user owns (EPUB) via TTS; the app
    already has read-aloud voices + Live Text alignment. Never clone real narrators' voices (rights).
16. **Book DNA between friends**: needs two people's histories → share a "taste card" link/QR (no server: data inside
    the link, like quote links) and compare on the other phone. Viral-friendly.
17. **Alternate Ending Debate**: votes need a server; light version = after finishing, AI-posed questions + share your
    answers as a card/link; friends compare.
18. **Whisper Notes** (user's favourite): partly exists — "Remember this" (askbook.js) saves spoken ideas as text cards.
    Gap: keep the actual voice clip at the timestamp, play it when you reach that chapter again, share with a friend.
    On-device recording, no server. Strong candidate.
19. **Audiobook Relay** (chapter per person + 30 s reaction): needs sharing between people; could start as a shared
    "relay diary" link passed along (each adds a reaction), no server. Families / classrooms.
20. **Silence Intelligence**: Android has skip silence (player extra); new = classify pauses (sentence / paragraph /
    dramatic / recording gap) and per-user rules; analysis on-device for local + downloaded files. iPhone needs it too.
21. **Book Resurrection**: mostly exists in parts — catchup.jsx (recap on resume), resume.js, story sheet, bookmarks;
    gap: a gentle "come back to …" card after N weeks with recap + characters + your notes in one place. Easy win.
22. **Book Universe** (connected books: same era, figures, interpretations): parts exist (series.js, people.js, X-Ray real
    people, Wikipedia); gap: a "connections" page per book. Good discovery feature without a server.
- User's shortlist: 18, 21, 22, 19, 20. Claude agrees; order by effort: 21 (easy) → 18 → 22 → 20 → 19.
- Next-10 direction (user asked): Claude suggests **revenue without a cloud subscription** mixed with **viral sharing**
  (link/QR cards, no server) — see the 10 ideas given in chat on 24 Nov (23–32 below).
23. Study mode (non-fiction → flashcards/quiz from what you heard, spaced repetition) — Plus.
24. Language-learner mode (dual-language Live Text, tap a word, slow repeat) — Plus.
25. Kids / family profiles with a parent's voice reading the EPUB at bedtime (own recording, on-device) — Plus.
26. "Listening passport" share card (books, hours, places visited in stories) — viral.
27. Gift a listen: send a friend a link that opens the book page + your voice note — viral.
28. Offline AI pack (small on-device model for recaps without any key/cloud) — one-time purchase.
29. Car mode pro (big-button, voice-only control, auto-resume per car) — Plus.
30. Sleep story mode (gentle fade, auto-rewind to where you dozed via motion/no-interaction) — Plus.
31. Book-to-podcast (your highlights + notes as a private mini audio episode via TTS) — Plus.
32. Classroom pack (teacher shares a relay/quiz link; no accounts) — one-time / school licence.

## Comics (25 Nov) — Audiohub Comics worker integration, on `work`, NOT released
- Worker https://audiohub-comics.booksources.workers.dev (v2.4.0, user's own; code was pasted in chat, not in a repo).
  Manifest maps only title/author/url/format/date/cover/description; the app reads unmapped fields from the row.
- App: sourceaddons.js keeps `provider_name` (r.provider), `original_title` (as title), `download_links_url`
  (r.downloadsUrl, absolute, only http(s), skipped when download_available === false). source-results.jsx: provider
  label per result; results with downloadsUrl get "Download options" (in-app list via lib/comiclinks.js, tested:
  reads {links:[{label,host,url,direct_file}]} and other shapes, drops non-web links) + "Release page"; direct files
  → existing saveToDownloads, others → open in browser; loading / empty / error (Try again, Open the release page).
  contentType 'comic' counts as reading (Ebooks group, book icon); the "Connect TorBox…" hint only shows when a
  result has a magnet.
- Tested against a local stand-in with the worker's exact shapes (Batman search, provider label, 3 links of which 1
  Save, empty answer, HTTP 502) + an audiobook torrent source (still Play, no label). Real worker not reachable here.
- Worker bug to tell the user: getComicsDownloads allowed-hosts list contains a markdown artefact
  "[www.getcomics.org](https://www.getcomics.org)" instead of "www.getcomics.org".
- Reader: EPUB / PDF only — CBZ / CBR / manga need an image page reader (see chat 25 Nov).
- Corrected worker 2.4.1 given to the user (copy in handoff/workers/audiohub-comics.js): www.getcomics.org host fix
  (CONFIG.GETCOMICS_HOSTS), one CONFIG.VERSION, manifest maps provider_name / original_title / download_*. Tested
  locally with a fake fetch (www + plain host accepted, other hosts refused, manifest 2.4.1).
- Worker 2.5.0 (25 Nov, user: remove sources that don't work; one-tap download): only GetComics + Internet Archive
  (Kitsu and the fake link-out sources removed), GetComics main download links followed by HEAD redirects (≤5 hops,
  5 s) → direct_file + real file URL; /api/archive/downloads?id= gives Internet Archive files in the same links shape;
  manifest searches source=all, GetComics first. Tested with fake sites. handoff/workers/audiohub-comics.js = 2.5.0.
  The app needs the `work` comics code (not released) to show Download options.
- Comic / manga viewer PLAN (25 Nov, not started; sample sent 25 Nov, waiting for feedback or "go"): one viewer for CBZ (fflate, already used
  for EPUB) + PDF; swipe pages, pinch / double-tap zoom, right-to-left per book (auto for manga), double pages in landscape
  / tablet, vertical webtoon mode, page remembered, only nearby pages decoded (battery); Download options Save keeps
  comics in the app; Add files accepts CBZ. Then RTL / double pages, CBR (needs a RAR library) last.
  Sample: handoff/samples/audioyam-comic-viewer-sample.png (comic page with tap controls + thumbnail strip;
  manga RTL with "Reading settings · this book" sheet: Direction / Pages / Fit; Comics shelf + Download options
  with "Read in app" / "Save" for files and "Open ↗" for browser-only hosts).
- COMICS SOURCES + COMIC READER (25 Nov, user's full spec; app on `work` e0863c8, NOT released; worker 2.6.0
  given, NOT deployed by me — the user deploys it). Investigated first (this session got its own "AudioYam"
  environment with the comic hosts allowed):
  - ReadComicsOnline: every page incl. search is behind a Cloudflare managed challenge (403 "Just a moment").
    robots.txt + sitemaps are open: sitemap-comics.xml (9,671 series, caption + cover on cdn.readcomicsonline.ru),
    sitemap-chapters-1/2.xml (every issue URL). Worker searches slugs word by word, issues from chapter maps.
    Reader pages NOT scraped (would mean getting round the bot check) → issues open in Custom Tabs. No downloads.
  - GlobalComix: no public API; terms forbid robots/scrapers/framing; OpenSearch RSS (search?q=&format=rss) now
    302s to /browse (script-drawn). Only a web-search link (search?q=, its OpenSearch template). Its page
    carries a web client key (gck_…) for api.globalcomix.com — deliberately NOT used.
  - Comics Plus / LibraryPass: External API is free but licensed to LIBRARIES via a support ticket, not readers;
    each library has its own sign-in. → manifest userConfig "library_link" (no header: never sent to the worker),
    shown as a web-search link. Card number only ever typed on Comics Plus's own page.
  - Kitsu restored in the worker as its own source (/api/kitsu/search, /api/kitsu/item) but NOT in source=all.
- Worker 2.6.0 (handoff/workers/audiohub-comics.js): unify() gives every result the same fields (access_type,
  reading_url, external_url, download_options_url, issue_count…, null when unknown); /api/readcomicsonline/search,
  /series?slug= (= /issues), /api/kitsu/*, /api/globalcomix/search + /api/comicsplus/search (explain, no fake
  results, open_url); /api/search source=all = GetComics + IA + RCO, results interleaved; manifest maps the new
  fields + webSearch + userConfig. Tested locally (node, real sites): Batman 230 / Spider-Man 11 / Superman 69 RCO
  series, One Piece 0 (site has no manga — Kitsu has it); batman-2016 169 issues; GetComics + IA download options
  unchanged. Free-plan CPU (10 ms) may be tight on the first uncached sitemap read — watch for 1102 errors.
- App (`work`): lib/comics.js (+ tests/comics.test.js, 9 tests): comicPages natural order, isComicArchive,
  accessInfo, webSearches, issueList, turnPage (RTL), resumePage. components/comic-reader.jsx (Reader.jsx routes
  CBZ there): page / vertical strip, LTR / RTL, tap thirds + swipe, zoom buttons + double-tap, fit width, full
  screen (+ StatusBar.hide), brightness (comicLook), page + settings in progress (comicPage, comicMode, comicRtl,
  comicFit). epub.js: CBZ sniffed (zip of pictures, no container.xml), kept in the ebook cache as CBZ (offline,
  Downloaded), READABLE = EPUB|PDF|CBZ, CBR says it can't open yet; http.getBytes onProgress + signal (Cancel).
  source-results: cover, access label, year, issues count; Issues (IssueList) + Read online (openInApp = Custom
  Tabs) for reading-only results; DownloadOptions Read for CBZ/PDF/EPUB files; WebSearchLinks under each source.
  addons.js: refreshSourceAddons() once a day (keeps config); reinstall keeps config. What's new card, nov-2026h.
  UI-tested in Chromium with the real worker locally (all results labelled by provider, 20 covers, issues, links,
  reader taps / RTL / zoom / strip / resume / offline reopen with file server cut off, audiobook rows unchanged).
- Not done / can't: in-app page reading for RCO (bot check) and GlobalComix (terms); Comics Plus catalogue search
  (library API); CBR (needs a RAR library); double-page spreads; issue-to-issue "next issue" inside the reader
  (local CBZ files have no series link); pinch-zoom is the browser's own (buttons + double-tap are ours).
- Test APK #43 (e0863c8) feedback 25 Nov: (1) Read on GetComics "DOWNLOAD NOW" → HTTP 403 from fs3.comicfiles.ru
  (the file server refuses the app; works from the site's button in a browser). Probing which headers it wants was
  blocked by the safety check as access circumvention — NOT spoofing Referer/UA. Fix 803359a: reader explains and
  offers "Download in the browser", then Library → Add EPUB / PDF / CBZ. (2) Save → "InkwellWeb.saveToDownloads()
  is not implemented on android": the JS came with the Audiohub+ port but the Java method didn't (ebook Save was
  broken too). Ported (DownloadManager → Downloads). Also CBZ accepted by Android/iPhone pickers, Open with, phone
  folders (local.js EBOOK). AudioYam env got fs1/fs2/fs3.comicfiles.ru + comicfiles.ru (for the diagnosis).
  Not built yet (waiting for "build").
- More feedback 25 Nov (build 44): added CBZ was there but titled by "Author - Title" split → 3568f34 comic files keep
  the whole name, first page = cover, one added file opens at once; skipped files are named (7b1f78f).
  Then: (1) separate Comics shelf → Library tab "comics" + home shelf (lib/comics isComicBook; summarize keeps
  comic flag; directReaderBook / local books set comic). (2) Comics Plus should read in app → opens in
  InkwellWebActivity (openReaderScreen, manifest webSearch inApp:true); it's still their web reader (DRM, no
  pages extracted). (3) GetComics Read 403 → on Android the phone's DownloadManager fetches it (saveToDownloads
  now returns id; new downloadState; InkwellLocal.importDownload copies it in) with progress in the reader,
  then opens it (ComicReader onReplace). No header spoofing. (4) RCO read online unusable (captcha + pop-ups):
  worker 2.6.1 drops RCO from source=all. (5) IA mostly unrelated: worker 2.6.1 only items with Comic Book
  ZIP/RAR formats, CBZ first. App commit on work; worker 2.6.1 = handoff/workers/audiohub-comics.js.
- "Batman under the red hood" gave every Batman: book page srcTitle = searchTitle → mainTitle cuts after ":".
  Fix: SourceResults passes fullTitle; sourceaddons runOnce uses it for contentType 'comic' addons. Worker 2.6.1
  (updated): IA title words ANDed (archiveWords). Tested: Under the Red Hood → GetComics 1 exact; Absolute
  Batman / Spider-Man: Blue precise. User still had 2.6.0 deployed (RCO showing).
- Weeb Central (user: "weebventral") 25 Nov: no bot check, robots.txt allows all (Crawl-delay 10). search/data
  (HTML, Full Display), /series/ID/full-chapter-list, /chapters/ID/images?…reading_style=long_strip → plain
  image links (scans-hot.planeptune.us) that load with a plain request → read IN the app's reader. Worker 2.7.0:
  /api/weebcentral/search|series?id=&title=|chapter?id= (pages), in source=all, reading_direction rtl/vertical.
  App: comics.js chapterBook / nearChapters / pageList (tests), ebookFormat 'PAGES' (ebookUrl = pages endpoint),
  uid pg:…#comic, summarize keeps seriesUrl + direction, reader Prev/Next chapter, "Chapters" button, comic titles
  keep brackets. Browser test: headless desktop UA got ERR_BLOCKED_BY_ORB on images; Pixel 7 emulation loads them
  (1200 px) — confirm on the phone. Envs: AudioYam has weebcentral + image hosts.
- NOTED 25 Nov (test APK #45, NOT fixed — user said "just note"): Weeb Central chapters work on the phone
  (Solo Leveling · Chapter 1 read, cover + authors show, Continue · 5%). But the book page of a comic / chapter
  says "Ebook" (under the title and as the chip) and offers Listen (read aloud) — wrong for pictures. To do:
  label it "Comic" / "Manga" (chapter), hide Listen / read-aloud there (and probably the text-only AI chips
  "5 key ideas" etc., or point them at the series), keep Continue. isComicBook() in lib/comics.js tells them apart.
- NOTED 25 Nov (NOT fixed): app says AudiobookBay is down while its website works. Checked from here at the same
  time: the addon (sources.booksources.workers.dev/abb/search?q=Project Hail Mary) answered HTTP 200 in 0.2 s with
  results — so the source is up. Suspect the app's "slow source" memory in sourceaddons.js (slowSources: a source
  that timed out twice in 30 min gets 10 s and "isn't answering — skipped for now") or a remembered failure that
  isn't cleared once it answers again. To do: ask the user for the exact message / screenshot + Settings → Report a
  problem (recentSearches log), check slowSources reset on success, and offer "Try again" that ignores it.
  User adds: Audiohub+ AudiobookBay works — it uses its own server: built-in addon
  inkwell/src/sources/builtin/audiobookbay.json → https://api.audiohubapp.com/abb/api/search (private, POST-style
  /api/search, 30 s timeout). AudioYam's public pack uses https://sources.booksources.workers.dev/abb/search?q=
  (Cloudflare worker, 45 s). So the difference is the server: likely AudiobookBay intermittently refusing /
  slowing the Cloudflare worker (or its domain list being out of date) while the + server gets through. To do
  (when told): compare the two servers' ABB code (domains / mirrors, headers, retries), port what makes the +
  one reliable into the public worker — without anything private (no + server address in AudioYam).
- NOTED 25 Nov (asked, NOT built — design change, show sample first): a series (e.g. Weeb Central Solo Leveling,
  201 chapters) should be ONE book, not a chapter list + one book per chapter. Plan: one shelf item per series
  (uid by series url), progress = { chapter, page }; result row "Read" (start / Continue · Ch 13) + "Chapters"
  optional; reader flows from the last page of a chapter straight into the next (swipe on, no button needed),
  a chapter picker sheet in the reader (current marked, newest/oldest toggle), Continue / Library show
  "Solo Leveling · Chapter 13 · page 5"; old per-chapter entries folded into the series. Same model can later
  serve GetComics/IA issues of one series.
- 25 Nov: user — GlobalComix is paid, remove it. Worker 2.7.1 (handoff/workers/audiohub-comics.js): no GlobalComix
  webSearch link, route (404), registry entry or web_search in /api/search. Manifest webSearch = Comics Plus only.
  App unchanged (webSearch is generic); the link disappears once 2.7.1 is deployed and the manifest refreshes.
- 25 Nov: user's library Comics Plus (daytonmetrolibraryohfl.librarypass.com) redirects every page to
  login.librarypass.com, /search is 404, robots.txt Disallow: / → it can't be searched. User: show it only when it
  has a result, else nothing → app: webSearches().searches (url has {TITLE}); results show only searching links;
  site homes (Comics Plus) → Settings → Addons → Audiohub Comics → Your details → "Open Comics Plus" (in-app
  screen). Comics Plus link on the phone opened a worker "Route not found" page → their saved library link is
  probably the worker/manifest address — asked the user to check Your details.
  Confirmed: the saved value was "https://audiohub-comics…/manifest.jsonhttps://daytonmetrolibraryohfl.librarypass.com/"
  (pasted onto the manifest link). Fix 0a34ef3: webSearches uses the last http(s) link in a field (test). The
  library link itself opens the Dayton Metro LibraryPass sign-in fine (checked in an emulated phone).
- 25 Nov comics site checks: YSK Comics (ysk-comics.com) — no bot check, search/series allowed, but pages only via
  /api/v1 which robots.txt disallows → user: avoid it. comicslovers.com — every URL is a JS redirect to /lander
  (parked/lander shell, renders empty in an emulated phone) → not the Hindi comics site; asked the user for the real
  address. BatCave — no address yet. Comics Plus in app reader: impossible (DRM / licensed reader); offered
  full-screen web screen or the official app — waiting for the user's choice.
- NOTED 25 Nov (just note): the Hindi comics site (old comicslovers.com, now parked; real address not given yet)
  sends download links through GPLinks. App won't get past GPLinks itself. User could pay GPLinks premium (~₹5/day):
  then — sign in once in the app's web screen (InkwellWebActivity keeps cookies), Download options open links
  there, premium passes straight to Drive / Mega, finished Drive downloads caught and put on Comics (like
  importDownload); Mega usually needs the Mega app (decrypts in page) → hand over, then Add files. Needs the
  site's real address + a sample comic page first.
- USER 25 Nov: "Leave comics for now." Open comics items (all noted, none started): comic book page says
  Ebook + Listen; series as one book (sample first); fan-fiction EPUB from the book-page ebook lookup; Comics Plus
  full-screen vs official app (choice pending); GPLinks site; BatCave (no address); CBR reading; chapters offline;
  worker 2.7.1 to deploy; unbuilt on work since APK #45: b6d40da (Comics Plus → settings), 0a34ef3 (last link).
- COMICS WRAP-UP 25 Nov (user: finish the pending comics items, then enough; keep only GetComics, Internet Archive,
  Comics Plus). Worker 2.8.0 (handoff/workers/audiohub-comics.js): Weeb Central, ReadComicsOnline, Kitsu removed
  with routes (404); sources getcomics / internet_archive / comicsplus; tested live. App (work): CBR via
  node-unrar-js 2.0.2 (MIT; src/lib/cbr.js + cbr-wasm.js, wasm 208 KB lazy; tests/cbr.test.js with real RAR4/RAR5
  fixtures from the rarfile project in tests/files) — open, keep (CBR), cover, Read in Download options, Add files
  (Android/iOS pickers, Open with, folders); comic book page says Comic/Manga, no Listen / AskCard, badges Comic;
  fan fiction: src/lib/fanfic.js (tests) ranks it last in findEbookInSources and loadEbook refuses+marks a
  fan-fiction EPUB from a source; Comics Plus web screen reader mode (InkwellWebActivity "reader" extra: no Copy
  link / Desktop view, black slim bar, fullscreen). Dropped with the removed sites: series-as-one-book, chapters
  offline, GPLinks/BatCave/YSK. The generic chapter / issue-list code stays (addon features, unused by 2.8.0).
  Not built yet. Comics DONE unless the user asks.
- CORRECTION 25 Nov: user — keep Weeb Central too ("keep weeb central, internet archive, comic plus"); GetComics
  kept as well (it was on the previous list; told the user, remove only if asked). Worker 2.8.1 = 2.7.1 minus
  ReadComicsOnline + Kitsu: sources getcomics / internet_archive / weebcentral / comicsplus (tested live: Chainsaw
  Man 232 chapters, 30 pages). 2.8.0 superseded. Series-as-one-book and offline chapters are back on the noted
  list (sample first), not started.
- 25 Nov: user — include them. BUILT (work): series as one book (lib/comics seriesBook / chapterIndex /
  seriesPercent, tests; uid ser:…#comic, ebookFormat SERIES, ebookUrl = issues list; reader loads the list, opens
  your chapter / the picked one / chapter 1 (oldest), page turns past a chapter's end flow into the next / back into
  the previous, Chapters sheet in the reader bar, progress comicChapter + comicChapterTitle + series percent; old
  pg: chapter books upgraded to their series and pg progress entries folded; result row Read / Continue · Chapter N
  (useStoreKey) + Chapters; IssueList Read → series at that chapter; chapterBook / nearChapters removed). Offline
  chapters: src/lib/chapters.js (Cache API 'audioyam-chapters', keptChapters store, keepChapter / keptChapter /
  forgetChapter, series list kept for offline) — phone app only (image host sends no CORS; Capacitor's native fetch).
  Browser-tested live (Solo Leveling: Read → Chapter 0, last page → Chapter 1, back → Chapter 0's last page, sheet
  201 chapters, pick Chapter 5, Continue · Chapter 5, one Library entry). Offline download NOT testable here (web has
  no native fetch) — check on the phone. Comics now has nothing open besides phone checks.
- 25 Nov, message from the Audiohub+ session: it fixed four of the 25 Nov feedback items in Audiohub+ commit
  f9660234 (inkwell/): (1) author page — people.js mentionsBook(text, titles) + bioOf(name, titles) checks the
  Wikipedia summary names one of the person's books, else Wikipedia search "name + first title", Open Library 5
  authors picking the one whose top_work is one of the books, cache v2, Person.jsx passes titles; tests/people.test.js.
  (2) source cards: override .src-actions.ready > .btn:first-child min-width inside .src-row (92px, 40px high,
  padding 0 9px, 12.5px) so Read + Save + Kindle + … stay on one row at 390 px; .src-more / .src-fold width
  calc(100% + 20px), margin -10px. (3) whole "Downloading for you" card tappable. (4) iPhone .mp4 import: picker
  .mpeg4Movie, Swift audio set + mp4, local.js AUDIO mp4 on iPhone only. → To PORT to AudioYam when the user says
  (3-way merge as before; scrub anything private). Not ported yet.
- NOTED 26 Nov (Reddit, r/audiohubapp, Shabbypenguin): "different voices on iOS? choose voice setting but you can't
  install or pick any others". Cause: on iPhone only SystemVoices (settings-extra.jsx) — Microsoft (Edge) needs
  nativeReader and offline voices need InkwellVoices, both Android-only; and tts.voices() reads
  speechSynthesis.getVoices() once (WKWebView fills it async → empty/short list, no voiceschanged wait).
  To do (when told): wait for voiceschanged + re-list; iPhone hint "add voices: Settings → Accessibility → Spoken
  Content → Voices (Enhanced / Premium), they then show here"; bigger: an iOS AVSpeechSynthesizer plugin (premium
  voices, screen-off) and/or the Microsoft voices on iPhone.
  26 Nov user: "go for both". BUILT (work): ios-plugins/tts (InkwellTts, Swift, AVSpeechSynthesizer: getEngines /
  getVoices (identifier as name, title with Enhanced/Premium, quality 300/400/500, novelty voices skipped) / speak
  (.playback + .spokenAudio) / stop / synthesize (write → WAV in Caches via a temp *.part.wav) / clearCache), added to
  ios.yml; nativeTts true on iPhone → Listen narrates into an audiobook for the iOS player. settings-extra: v.title,
  iPhone "More iPhone voices" hint instead of Play Store engines, re-list on return. tts.js web voices wait for
  voiceschanged (≤2 s). Microsoft voices NOT ported to iPhone: EdgeTts is an unofficial protocol posing as the Edge
  browser with its built-in token — declined; Apple Premium voices offered instead. Swift not compiled here (no
  Xcode) — needs an iPhone build ("build iPhone"; ios.yml is manual).
  26 Nov: iPhone build 12 (e8f1fe5) passed — InkwellTtsIos compiled in. User checks voices on the iPad at home.
  User: "comics thing needs more refinement" — no specifics yet; wait for the user's list / screenshots.
- Comics refinement 26 Nov: (1) Download options cluttered (How To Download, YAC Reader, ComicRack, CDisplayEx,
  7-Zip, Related Article) → worker 2.8.2 isDownloadLink (GetComics: /dls/ or download/mirror/host labels; else known
  file hosts or file extensions; NOT_DOWNLOADS list) + app comiclinks.js NOT_DOWNLOADS (test) + Download options
  shows files first, browser-only mirrors under "Other mirrors (N)". (2) Read download stopped when leaving the page
  → src/lib/comicdl.js: Android DownloadManager for comic files (persisted pending, 1 s watcher, resumes after
  restart via app.jsx import, imports when done → Comics shelf, toast "ready — Library → Comics"); reader uses it
  for remote CBZ/CBR (not loc:), refused files too; Save for comics uses it. (3) Tapping a saved .cbz/.cbr offered
  no AudioYam → AndroidManifest VIEW + SEND mime types for comicbook zip/rar, x-cbz, x-cbr. Not built yet.
  (4) No file size while downloading → worker 2.8.3 reads the GetComics details line ("Language : English | Image
  Format : JPG | Year : 2026 | Size : 127 MB") into details + size_bytes on direct links; app comiclinks
  releaseDetails / link size (tests), Download options header "CBR · 127 MB · English · 2026", Read/Save pass the
  size, progress falls back to it. (5) Ebooks and comics had the same icon → new 'comic' speech-bubble icon for comic
  results. Fixed: comicdl follower keys (string ids) and the reader's listener left behind after leaving.
  (6) No covers on comic results → worker 2.8.4: GetComics search via wp/v2/posts (_fields incl.
  jetpack_featured_media_url, excerpt) → cover, "Year : | Size :" + blurb from the excerpt, publisher from the URL
  section (/dc/, /marvel/…), size_bytes mapped; IA cover = archive.org/services/img/{id}. App: r.publisher, r.blurb
  (2 lines), size in meta. (7) "Comics can have a similar page" → comicPage(r) (comics.js, test) opens the book page
  (kind discover, comic, source cmx): whole cover, Comic · size · year, by publisher, blurb, Where to read it with
  SourceResults; no Goodreads/Audible/editions/Usenet for comics. Fixed Cover (common.jsx): tall pictures shown whole
  (shaped ratio wins over the fraction-based frame), and a cached cover's ratio re-read after the uid reset effect.
  Optional later: ComicVine (free API key, worker secret) for writers/artists/issue data — not added (needs a key).
- NOTED 26 Nov (user shared a "dream comic/manga reader" vision, from another AI chat): immersive reader, modes
  (RTL/LTR/vertical/paginated/double spreads), page transitions, reading environments (warm paper, OLED, sepia,
  grayscale), PanelFlow (panel-by-panel), smart zoom, character encyclopedia, panel memories, AI translator /
  tap-to-understand / Who's who / recaps with Spoiler Shield, image enhancement, streaming-style library (reading
  now / on hold / plan to read / completed / favourites / collections / smart filters / stats), chapter preloading,
  auto-download on Wi-Fi, volume keys, gestures, one-hand mode, AniList/MAL sync, mood shelves, ambient themes.
  Gap analysis + proposed order given in chat; nothing built — waiting for the user's pick / "go" (samples first).
  Sample sent 26 Nov: handoff/samples/audioyam-comic-reader-next-sample.png — reader themes (OLED / warm paper /
  sepia / grayscale) + page turn + volume keys + orientation lock; "This page" sheet (Translate / Explain / Who's
  who / Save panel, spoiler-safe, your AI key); "Previously in…" recap with Continue; Comics shelf statuses
  (Reading / Plan to read / On hold / Completed / Favourites) + panel memories; tablet double-page spread with
  next chapter preloaded. Waiting for feedback / "go".
  26 Nov user: "Build all" → BUILT (work bff5ed4) + test APK started: comicLook {theme oled/paper/sepia/gray (filter +
  bg), turn slide/curl/fade/none (keyed .comic-page animation, rtl mirrored, reduced-motion off), pages single/
  double/auto (landscape) via comics.js spreadStart/turnSpread, volume (Android: InkwellWebPlugin.volumeKeys +
  MainActivity.dispatchKeyEvent → "volumeKey" event), orient (InkwellWebPlugin.orientation)}; long-press / ✦ →
  PageSheet (comic-extras.jsx; lib/comicai.js askPage via askAiImage, pagePrompt spoiler-safe, answers kept in
  comicNotes for recaps; Save panel → lib/memories.js snapshot (crop when zoomed) + addMemory); RecapCard (offered
  when a series is reopened after 7+ days, or Settings → Recap so far; recapPrompt); next chapter preloaded near the
  end ("Chapter N ready"); lib/comicstatus.js (hold / completed) + comics.js shelfStatus → Library Comics chips
  Reading / Plan to read / On hold / Completed / ♡ Favourites + Panel memories row (tap → reader startPage, long-
  press → remove). Browser-tested (themes, curl, long-press sheet, no-key message, memory saved + opens at page,
  spreads 2–3 → 4–5, recap card, chips, Weeb Central "Chapter 1 ready"). Not tested: AI answers (no key here),
  volume keys / orientation (Android only).
- NOTED: fan-fiction EPUB ("JUSTICE(1) Batman: Under the Red Hood", fanfiction.net) opened as the comic. Live
  worker 2.7.0 returns only GetComics for that title, so it came from the app's ebook lookup on the book page
  (Internet Archive EPUBs). Asked where it was tapped. Fix idea: for comic titles, don't offer "the ebook" from
  generic ebook search, or filter fanfiction (Publisher: www.fanfiction.net / FicFab packages).

## GitHub issues #12 / #13 (26 Nov)
- **#12 "Torbox music"** (Shabbypenguin, iPhone): the song "sombr — 12 to 12" was in the Home banner with "Show music too" off. Fixed on `work` (612fffe, not built):
  - the banner (`heroCache`) and the TorBox / Real-Debrid rows now reload as soon as the switch changes (`forgetHero`, `clearRowCache`, banner effect depends on `showMusic`);
  - the music check moved to `src/lib/music.js`, tested in `tests/music.test.js`; a single FLAC / WAV file under 150 MB now counts as a song.
  - Still a guess: a song without file sizes from TorBox can still slip through. If it happens again, ask for the item's exact name. No reply posted.
- **#13** (tehrzky, feature request): done on `work`, not built. When no cloud service and no home server are set up (`offerTorrentApp`), torrent results show a "Torrent app" chip. Android opens the magnet (`InkwellWeb.openExternal`, ACTION_VIEW); if no app takes it, the magnet is copied. iPhone copies it; web opens it and copies it.
  - `src/lib/magnet.js` now holds `TRACKERS`, `withTrackers` (moved from qbit.js, which re-exports it) and `appMagnet`; tested in `tests/magnet.test.js`.
  - What's new card added, EDITION `nov-2026i`. No reply posted on GitHub.
- Built 27 Nov: test APK (run 48) and iPhone ios-14 from 368661a, both green (include #12, #13, iPad Save to Files). Not released to main.

## Premium polish (27 Nov) — BUILT on work (user: greeting + name on one line, tagline stays; will judge in the app)
- handoff/samples/audioyam-premium-sample.html/.png: Fraunces heads + spaced eyebrow labels, book-like covers (spine shade, 2-layer shadow), 1px top sheen on cards, glossy accent pills, cover-colour glow, film grain (off on AMOLED / reduce motion), 20/30 px spacing, fewer top-bar icons (Ask into search, tagline gone), floating glass tab bar. Applies on top of every palette. Nothing built.
- Done: `src/premium.css`, loaded after styles.css, everything under `:root[data-polish]`. Set by applyTheme unless `settings.finish === 'plain'`; Settings → Appearance → Finish: Premium / Plain.
  - Fonts: own `--serif` (Fraunces), because some palettes set `--display` to their plain font. Row subtitles become spaced labels above the title (column-reverse). Greeting stays on one line (clamp + ellipsis), name in an accent italic `<em>`.
  - Covers get a spine via `.cover::before`; `.cover::after` already had the sheen.
  - Tab bar floats with NO backdrop blur (blur was removed earlier for Android scroll flicker); `.tabbar::after` is a fade behind it; `--tabbar-h` is 76px.
  - Ask button kept in the top bar. What's new EDITION `nov-2026j`. Test APK + iPhone build started.
- Fixes from the user's first look (27 Nov, on work, not built yet):
  - the gloss is now shadows only (background-image hid gradient-painted buttons in dark themes);
  - tabular numbers only in the player and progress lines (they cut "4.1 (2" on cards);
  - grain sits behind the content (z-index -1);
  - dark mode --muted / --faint mixed closer to --text;
  - Home banner 236 px with a lighter edge in dark.
- Torrent app follow-up: the user chose the external app ("no compromise on battery"). Done on `work` (ec71c01), not built.
  - Settings → Torrent app (Android only, `TorrentAppCard`): pick an app (`InkwellWeb.magnetApps`, `<queries>` for magnet) and its "move after download" folder (added as a phone folder). Stored in `settings.torrentApp {package, name, folder, folderName}`.
  - Play on torrent results (no cloud, no home server) → `src/lib/appwait.js` `playViaApp`: if the book is already in phone folders it plays; else `openExternal({url, package})` and an entry in `torrentAppWaits`.
  - The folder is checked every 20 s ONLY while the app is visible (timer cleared when hidden). `findDownloaded` (magnet.js, tested) matches by samePhoneBook or folder name (local.js audio books now carry `rawName`). Gives up after 3 days. Auto-plays unless something else is playing.
  - Playing a half-downloaded book: NOT done. Libtorrent apps preallocate files, so completeness can't be told; the user was told to use the app's "move after download" folder.
  - What's new EDITION `nov-2026k`.
- 27 Nov, user test of run #50: a book played at 20% (the user's app downloads INTO the chosen folder; files are preallocated at full size, sequential didn't help). Also, Play after deleting the download played the stale scanned entry (IO error).
  - Fixed on `work` (e54f519), not built: `InkwellLocal.filled({uris})` reads 7 × 16 KB blocks per file (incl. the last); any all-zero block = not complete.
  - JS `finished()` rescans, then checks the size (≥ 95 % of the result's size) and `filled`. The same check runs before Play's "already there".
  - Settings text: the folder = the one it downloads to.
- Ebooks via torrent app (on work, not built): Read → playViaApp(r, book, 'text'); findDownloaded matches kind both ways (+ ebookName); complete() checks ebookUri; opens nav.push('reader'). Save/Kindle hidden when viaApp.

## Audiohub+ → AudioYam: not ported yet (checked 27 Nov; Audiohub+ commits since the last port base 41dac5c)
User: skip Audiohub+'s new look. PORTED 27 Nov (all below except Mobilism / look / c1699299 / 82cfee01).
- Fixes:
  - f9660234 (iPhone .mp4 import + why a file failed; right author on author pages; tidier source cards; Downloading-for-you card opens).
  - 06cb3557: Audiobookshelf whole library (AudioYam still has limit 500 in audiobookshelf.js) + recent searches only while typing.
  - 5682af2b: a same-author different book shows as "on your Audiobookshelf".
  - c01e080e: deleted bookmarks / highlights come back via sync — only if AudioYam's account sync has the same path.
- Features:
  - ae7926e1: Discover Free tab (LibriVox + Gutenberg; AudioYam has the sources, no tab).
  - ee11545f: Home "Come back to …".
  - 3f6cc783: Listener Challenges.
  - 1bddae54: quote postcards.
  - 6c9dec6a: Talk (ask out loud in the player).
  - 8f81459d: Whisper Notes.
  - 982ef590: Time Machine search.
  - 91a9c427: pick the ebook for Text (15 s auto).
  - 7c13293a: bigger cover in the Picked-for-you banner.
- X-Ray family: a7b1877a (Character Tracker), 7397d43e (relationship map + Wikipedia photos), b38456d9 (Fandom pictures), abafa7ac (map redesign), 8cbbe520 (character card fix).
- Never: 452b5223 (Mobilism). Skipped: 1a246588 / 76fba596 (look), c1699299 (AudioYam already has it).

- PORT DONE 27 Nov (work 4ee6223, test APK + iPhone build started). Method: `git am -p2 --3way` of per-commit patches (inkwell/ paths), with bytewatch objects as a temporary alternate (removed after repack).
  - Already in AudioYam: c01e080e.
  - Hand-merged: transcript-view (AudioYam's takeEbook kept; then added `onDownloadProgress` in http.js — getBytes tells subscribers — plus the progress line in Text "Get the ebook").
  - local.js / InkwellLocalPlugin.swift: mp4 on iPhone AND cbz/cbr kept. AudioYam names kept (AudioYam downloads, Open in AudioYam). Tidy screen NOT ported (only the Time Machine link). qbit.js imports trimmed.
  - What's new EDITION `nov-2026l` (3 cards). iOS mic text mentions Whisper Notes.
  - New port base for next time: Audiohub+ abafa7ac.
- Still pending in AudioYam (need the user / outside):
  - AudiobookBay public worker reliability (compare with the + server, nothing private);
  - Find books from a link (needs an example link);
  - battery "what was busy" line;
  - GitHub replies;
  - TestFlight secrets;
  - Support link;
  - ComicVine key;
  - GPLinks site address;
  - comic vision items;
  - release to main.
- AudiobookBay "down" FIXED (27 Nov) in the public worker `inkwell/workers/public-addons.js` (the public worker's own file; Audiohub+ uses its server):
  - Cause: a search with no results came back without the "Nothing Found" words, so every mirror was tried (.fi gives HTTP 526) and the worker answered 502 "AudiobookBay didn't answer" after ~17 s. The app then retried and said down. Reproduced with q=xqzv nonsense; real titles answered in 1–2 s.
  - Fix: `abbAnswered(status, html)`: any 2xx full HTML page from the site counts (bot-check / parked pages don't); 10 s per mirror. Test in inkwell/tests/publicaddons.test.js.
  - The USER must paste the file into the sources.booksources.workers.dev worker.
  - Same fix for LibGen (27 Nov): a search with nothing found (no results table, HTTP 200) threw 'No LibGen mirror answered' → 502 'down'. Now `libgenDown(pageReports)`: only no answer / 5xx / 403 / 429 counts as down. Tested.
- Torrent app progress % (27 Nov, work, not built): InkwellLocal.filled now samples about 120 × 16 KB blocks shared by file size and returns { complete, fraction }. `downloadProgress` (magnet.js, tested) caps at 99 % until complete. appWaits entries store pct / found / doneOnce; the book plays only after 2 complete checks in a row; checks every 15 s while visible. The result shows 'Starting in X…' and then a bar with %.
- Free tab speed (27 Nov, work d0f0f25, not built): it waited for both IA (~0.5 s) and Gutendex (slow) — now each list shows on arrival; Gutendex timeout 12 s; the last list per lang|genre|sort is kept (freeClassicsSeen, 1 day, 8 newest) and shown at once.
- Phone copy deleted (27 Nov, work, not built): local.details throws { gone: true }; Book.jsx then shows the page as kind 'discover' (goneFromPhone): a quiet note, Where to get it, findEditions + SourceResults, no red error, no Phone badge.
  - Extended (27 Nov): tbDetails (missing or download_state inactive/expired), rdDetails (404 unknown_ressource, or status dead/error/virus) and RD sent/downloaded lists throw { gone: true }. Book.jsx uses goneFrom = source for the note. Offline downloads whose files were deleted already stream again (iPhone afterFiles; Android player falls back).
- ABS still 500 on APK #51 (user, 27 Nov). Likely cause: page 2 failed or timed out (15 s), all() threw, and the persisted yourBookCounts kept the old 500. Fix (work, not built):
  - `count()` = sum of server totals (limit=1) for the tile;
  - pages 60 s (call() now passes timeout);
  - allPages retries a failed later page once, then returns what it has (partial). Test added.

## Pipeline (27 Nov)
- Ko-fi / GitHub Sponsors: the user will make a page. When the link comes, fill KOFI_URL / SPONSORS_URL in src/components/report.jsx (the line stays hidden until then). Remind them daily.
- Daily check-in: scheduled task "AudioYam daily pending + ideas" (trig_01PCpiyjJTBAffk5JnV6Rknr), 9:23 am IST, fires into this session. It covers pending items + new GitHub issues + 3–5 fresh suggestions (logged below under "Daily suggestions"). It never builds, pushes or posts by itself.
- Public sources worker: fixes live (checked 27 Nov: empty AudiobookBay / LibGen searches → 200 []); the label still says 1.0.0 (the user pasted the file before the bump).

## Daily suggestions
- Settings → Storage (27 Nov, work, not built):
  - Android: InkwellWeb.storageUsage / storageClear('update'|'temp'); temp spares local-covers and the WebView dir (clearCache(true) instead).
  - InkwellUpdatePlugin.load() deletes the old update APK at start.
  - src/lib/storage.js storageGroups / voiceLabel / fmtBytes (tests/storage.test.js); components/storage-card.jsx; epub.js ebookBytes, chapters.js chapterBytes.
  - Remove: forgetEbook, forgetChapter, removeImported, voices.remove. On iPhone only the app-side groups show.
- Comics & ebooks in Downloads/Audiohub (27 Nov, work 8ecba68 + fix 4a?, not built; Android only):
  - Native: InkwellDownloads writeStart / writeChunk (base64, 3 MB) / writeEnd / adopt (own 'files' executor); saveToDownloads folder param; importDownload { link } returns the DownloadManager uri (no copy).
  - lib/sharedfiles.js (folderFor, fileName, mimeOf tested). epub.js keepBytes writes there (savedEbooks fileUri); cachedBytes reads via convertFileSrc and forgets a deleted file; forgetEbook deletes it.
  - One-time moves: Cache API → Downloads (savedEbooks.__moved, 20 s after start); files/books → adopt (localCfg.movedOut, 25 s).
  - local.js imported shared entries: ebookUri; details 'gone' check by Range fetch. comicdl → Audiohub/Comics.
  - Storage screen: group 'shared' (outside the app's total).
  - Lesson: an unescaped apostrophe in whats-new broke the build, and was pushed because the commit didn't stop on lint. Always check lint output before committing.
- Text free highlighting (27 Nov, work, not built): .tl is user-select:text (was none + touch-callout none). Long-press-a-line removed. selectionchange inside .transcript → floating .tl-sel-bar (Highlight → player.toggleQuote(time at the selection start via data-w / data-i, text), Copy). A tap while selecting doesn't seek. Ebook sentences inside a quote get .tb-s.hl.
- 27 Nov: ported Audiohub+ X-Ray commits a479b575, e8be964e, 4cd61da8 (photo from the character's own page; no mother / family / wand pages; scene-card names readable, card photos, themed search box); styles conflict → kept only the X-Ray part. New port base: 4cd61da8. Not yet ported (offer): b7ff931e / 9e891158 / a88a3241 Text view (tap plays, light-mode readability), 1b94ea49 ABS speed. What's new rewritten for the release: 9 cards, EDITION nov-2026-release. Test APK + iPhone ios-19 started from 2b40e39.
- RELEASED 27 Nov 09:04 UTC: main = work 2b40e39 (fast-forward; banned-words grep clean). Android release + web deploy running; the version is expected to be 1.0.56. Reddit post: handoff/release/audioyam-reddit-post.md (title without AI features; put the version in the title once confirmed).
- RELEASE CONFIRMED: v1.0.56 (https://github.com/drdilips1/Audiohub/releases/tag/v1.0.56, AudioYam-v1.0.56.apk 22.5 MB, published 09:07 UTC). Web app workflow run 16 succeeded. Release base for the next notes: 2b40e39.
- Reddit 27 Nov (after v1.0.56):
  - (1) iPhone ios-19: Find books → Photo of the cover crashed. Cause: no NSCameraUsageDescription. Added it, plus NSPhotoLibraryUsageDescription, in ios.yml.
  - (2) 'Gap between the navigation toolbar & keyboard': the iOS form accessory bar (⌃ ⌄ Done). Added @capacitor/keyboard 8.0.5; main.jsx hides the accessory bar on iOS only.
  - On work, NOT built (needs 'build iPhone').
- Store edition (27 Nov, user: sources and debrid stay as bring-your-own with neutral wording): on Audiohub work, not built.
  - src/lib/edition.js STORE (VITE_EDITION=store); ios.yml input edition full|store.
  - Hidden in store: qBittorrent, Tracker, Torrent app, Usenet (settings + Book page); seeds; torrent hand-off. Wording: 'Your cloud services' / 'Default cloud service' / 'Connect your cloud service'. What's new: full-only cards + storeText.
  - public/privacy.html (+ #support). Delete my account added (sync.deleteAccount + SQL audiohub_delete_me — the user must re-run the setup SQL in Supabase).
  - Review notes: store-edition/APP_REVIEW_NOTES.md.
  - Open: Sign in with Apple if Google sign-in is offered; age rating; screenshots.
- 27–28 Nov, Reddit (nikhil48) + user (work c347fb6, not built):
  - Ebook Pages layout: settings.readerLayout 'pages'; lib/paging.js (tested); Reader columns via --colw / --gap / --aw; paged firstVisible / reveal / goPage; tap or swipe turns; Page X of Y; FollowAudio takes reveal / paged; chapters content-visibility visible when paged. Checked in the browser with a 5-chapter EPUB: 44 pages phone, 19 tablet (2 columns), taps and swipes turn.
  - Ebook recap: lib/ebookrecap.js (recapDue after 7 days, readSoFar, ebookRecapPrompt; tested); recap panel in Reader (auto when due + Contents → Recap the story so far).
  - Discover .d-tabs one line (from Audiohub+).
  - Also on work: Home horizontal overflow fix (a7ac629), iOS camera / keyboard (425aac6). What's new EDITION nov-2026-ebooks.
- 28 Nov:
  1. Port Audiohub+ 1b94ea49 — Hidden gems / Browse open in seconds (Audiobookshelf read once, pages fetched together, kept 10 min). Speed.
  2. Port Audiohub+ b7ff931e / a88a3241 — Text view: tapping a sentence always plays from it; readable in Light mode.
  3. Ebook dictionary: long-press one word → a quick definition from a free dictionary, no AI key needed.
  4. Stats → "Your month in books" share card (image), so listeners spread the word instead of Reddit posts.
  5. Store-edition App Store screenshots made automatically from the web build (Playwright, the 6.7" and 5.5" sizes).
- 28 Nov Reddit (sinai5151): Premiumize for Usenet NZBs. Done on work 31b4908, not built: moredebrid.sendNzbToPremiumize (transfer/create src=NZB link, polls transfer/list up to 30 s, then a book or pending); usenet-results shows a button per connected service (TorBox / Premiumize). Untested against a real Premiumize account.
- 28 Nov: ported ALL of Audiohub+'s 28 Nov work (user chose 'Everything'). Work 443b071; test APK + iPhone ios-22 started.
  - Ported: a0afac55 76da501b 421a3e44 8aadf51a be945888 2c1d4c53 3a33922d 0e7ae693 2288273a c1ab8296 b4190e51 7fb4c028 6fb28260 7b3998af c512cd43 4e81e0be 8c0a1ad9 cdbc7879 4772722d ed8a8895. Skipped the pair 912f018a / 68fd3925 (they cancel out).
  - Scrubbed: libby-card.jsx removed; LibbyLoanActions lines and the libby condition; settings-home Libby summary; Libby CSS; Settings group 'Libby (public libraries)'; source-results MamResults + MyAnonamouse fallback + 'Mobilism' comment.
  - Kept AudioYam's: Free tab speed version (dropped freeLast); AudioYam names; AskCard hidden on comics.
  - Added 'Torrent app' and 'Default cloud service' to settingsgroups (the test caught Torrent app missing); STORE group title 'Your cloud services'. Installed @fontsource-variable/inter 5.2.5 (the About font). What's new EDITION nov-2026-fresh.
  - New port base: ed8a8895.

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
- 29 Nov: ported Audiohub+ 28 Nov 08:21 → 29 Nov (23 commits) to AudioYam work, LOCAL ONLY (5370f50, 24 commits ahead; push with the day's push, last commit [skip ci]).
  - Skipped: c3d33b65 (Cloudflare updates / Mac kit; the user said no), 5e0f500c (from AudioYam), 82b8ed1d (AudioYam has its own), 6e800d4c (backup on top of Audiohub+'s own encrypted sync — banned in AudioYam).
  - Merges: Home banner kept the showMusic refresh plus heroWindow; YourBooks moved to components/your-books.jsx with AudioYam's ABS count(); OPDS: settingsgroups 'OPDS catalogs', store opdsCat, http getBytes headers + onProgress, epub OPDS auth with getBytes (not Audiohub+'s ebookBytes); no Libby section or route, no Tidy route.
  - What's new EDITION nov-2026-opds. New port base: a9383856 / d242d5b8 (Audiohub+ HEAD minus the skipped).
- 29 Nov:
  1. Sleep timer "end of chapter" that fades the voice out over the last 30 s, instead of stopping mid-word.
  2. Home screen widget (Android): Continue listening with a play button, without opening the app.
  3. Speed: open the book page from the cached Library details first, then refresh (no blank page on a slow network).
  4. Appearance: cover-colour tint on the book page header that follows the theme (already done for the player) for one look across screens.
  5. OPDS catalogs: a "New in your library" row on Home when your Calibre / Kavita adds books.

## Note 1 Dec — Reddit (Proof-Maintenance826): battery, TTS, iOS rows
- Done in Audiohub `work` 7ca84d9 (committed locally, NOT pushed, not built):
  - Battery: the page is kept "shown" with the screen off (InkwellPlayerPlugin.wake), so its endless CSS animations (drift, living, eq, fp-glow breathe, scrub pulse) kept drawing unseen, plus 0.5 s position updates re-rendering React. Now MainActivity onStop/onStart sets html[data-away] → all animations paused; position ticks every 3 s while away; player emits skip rAF while away.
  - TTS (Microsoft Ava): EdgeTts kept partial audio when the stream stalled 3.5 s or hit the 10 s deadline → first line read, rest skipped. Now waits 6 s, and a piece without "turn.end" is fetched again (20 s) on the first go.
  - iOS Home rows panning the whole page: html/body overflow-x: clip + overscroll-behavior-x: none; .row-scroll contain. Needs an iPhone test.
- Port from Audiohub+ (1 Dec): Audiohub `work` 7a848f8, one squashed commit — pushed; built as Android test APK #61 (AudioYam-v1.0.61, from ce64987; #60 failed on a duplicate setQuotes, fixed). 58 of 64 Audiohub+ commits since a938385 ported (player: auto-rewind, resume at a pause, shake sleep timer, lock-screen buttons, EQ, loudness, chapter line, iPhone locked-place, play-error messages, unplayable copies; read along by sentence / word, reader extras, ebook checks + pair sync; WebDAV / Dropbox / SMB, SABnzbd / NZBGet, OPDS sort, RSS, Library grid + categories; quote widget Android + iPhone; LiveContainer import; What's new EDITION dec-2026-player with a CHANGES shim for the Settings row).
  - Skipped: aedef85 (Anna's / Knaben / LibGen), 46e8d4b (zip unpack: needs the native unpacker, Mobilism-born), 0171716 (big-EPUB rework: clashes with AudioYam's comic code in epub.js — do as its own job), Account backup card bits (AudioYam has no own sync), Mac kit / Cloudflare / Codemagic, roadmap commits.
  - User chose (1 Dec): backup-file test left out; "play another copy when one is gone" ported (Audiohub+ 33ffaee + 35cbac7, without the switched-off TorBox revive) as `work` commit after 7a848f8. All 377 tests, lint and build pass.
  - iPhone: the SMB plugin (ios-plugins/smb) and the quote widget (ios-widget/) need wiring into AudioYam's ios.yml before an iPhone build.
- Done 1 Dec (Audiohub `work` eace15d, pushed, NOT built yet): Home "Your files" + offline Home (own books only); phone audiobook covers made square on Android (blur fill, InkwellLocalPlugin.squared; iPhone not yet); Lighter look (Settings → Appearance, Auto on weak phones); zip / rar unpack (Android InkwellDownloads.unpack + junrar/xz, iPhone ios-plugins/unpack, src/lib/unpack.js); ios.yml wires unpack + SMB plugins and the quote widget (failure-safe, AltStore only; app group group.app.audiohub.player); big-EPUB fix (zipblob.js lazy reader, fillImages; native ebook downloader skipped). Knaben stays, LibGen never.
- Built 1 Dec: Android test APK #63 (AudioYam-v1.0.63, from b05e4f8; #62 failed on a missing deleteAll, fixed) and iPhone ios-23 (AltStore, full, quote widget included). Light look is the default now: Animations / Glass blur / Shadows switches in Settings → Appearance, all off; rows off screen use content-visibility.
- Built 2 Dec: Android test APK #64 (v1.0.64, f2408df) and iPhone ios-24 (AltStore) — screen-off fetching fix (src/lib/seen.js: Home banner / fresh mix / update checks wait for html[data-away] to clear; user test before: 6.3% / 5 h but ~917k Wi-Fi packets on a phone copy). Sources worker: ABB lists every mirror's reason (paste into Cloudflare by hand).
- 2 Dec later: user test on 1.0.64 (driving, Wi-Fi off): ~1%/h, mobile 19.5k packets in ~5 h — fix works. Problem report now has "Screen-off network" (src/lib/netlog.js + InkwellPlayer.traffic). In-app What's new rewritten for everything since 1.0.56 (EDITION dec-2026-release). AudiobookBay phone fallback (Android): when the worker fails, InkwellWeb.pinnedGet fetches audiobookbay.lu at 176.97.124.219 (sources/abbdirect.js, lib/abbparse.js; address in config/abb.json on `work`, raw GitHub). Built: test APK #65 (v1.0.65, de932d1). Untested against the real site.
- Next (was): overnight Wi-Fi check on #64, then the user says "Release" → push work to main (Android v1.0.x + web). iPhone public = AltStore (already published each run); TestFlight waits on secrets. Phone tests: big EPUB, CBZ/CBR, PDFs, unpack, square covers, Lighter look, battery.
- Old open items: 6 h car keep-awake window (PlaybackService.carSeenAt); square covers on iPhone.
- (Older list, mostly done now:) offline Home showing local files first; fit the embedded portrait cover to square (useSquareCover exists, check why it isn't used for local files); 6 h "car seen" keep-awake window (PlaybackService.carSeenAt) could be shortened; heavy backdrop-filter (44) may explain the UI lag on weak phones.

## APP STORE PREP (3 Dec) — Audiohub `work` 010dae4 (pushed, [skip ci], not built)
- Store edition (VITE_EDITION=store) no longer ships the AudiobookBay phone search (sourceaddons.js abbFromPhone returns early via import.meta.env, so abbdirect.js and audiobookbay.lu are left out of the bundle — checked).
- iPhone privacy manifest: ios-store/PrivacyInfo.xcprivacy (no tracking; email + user content for app functions; UserDefaults CA92.1/1C8F.1, file timestamps C617.1/3B52.1), added to the App target by ios-store/add-privacy.rb (ios.yml step "Privacy manifest", all builds).
- Local-network permission text names no qBittorrent in the store edition.
- store-edition/ folder (STORE_PLAN.md, APP_REVIEW_NOTES.md) is NOT on `work` any more — rewrite review notes before submitting.
- Still open for the App Store: TestFlight secrets (4) + app record app.audiohub.player; first run = ios.yml destination testflight, edition store (needs "Build?"); App Store Connect privacy label to match the manifest; age rating; screenshots (6.9"/6.5" from the store web build); Sign in with Apple if Google sign-in shows on iPhone; store bundle still has hidden qBittorrent/torrent code (not shown in the UI) — fine for review, could be tree-shaken later.

- Android store-edition test (3 Dec): android.yml workflow_dispatch input `edition` full|store (work 97460b5). store = VITE_EDITION=store, applicationId app.audiohub.player.store (APP_ID_SUFFIX in build.gradle), label "AudioYam Store", installs next to AudioYam with the same key; uploaded only to pre-release `store-build` (AudioYam-store.apk), never a release / in-app update / Pages. Built: run #67 (v1.0.67) OK — https://github.com/drdilips1/Audiohub/releases/download/store-build/AudioYam-store.apk
- Next: user tests AudioYam Store on Android → fix → TestFlight secrets → ios.yml testflight + store ("Build?").

- User feedback on AudioYam Store v1.0.67 (3 Dec), plan, NOT coded yet (sample sent: Settings / Bring your books / Book page + Home free row):
  1. Store: remove every TorBox / Real-Debrid / debrid / torrent / magnet / Usenet mention. Seen in: Settings row "Your cloud services: Connect TorBox, Real-Debrid or Usenet"; WebDAV hint "TorBox, Nextcloud…"; Sources list (TorBox, Real-Debrid, AllDebrid, Premiumize, Debrid-Link rows); Finding your books "TorBox / Real-Debrid" (audio + ebook order, transcript's ebook text); Backup "(TorBox, Real-Debrid, AI…)"; Book page "Not found. Your TorBox and Real-Debrid search… add a magnet".
  2. New store section "Bring your books": ONE box: paste an addon link (manifest / JSON) or any service API key; the app detects which service accepts the key and saves it; list of connected with Remove.
  3. Book page (store) "Where to listen or read" not found → "Not in your books yet" + Search Audiobookshelf / Bring your books / Free classics.
  4. Home (store): a "Free audiobooks" row (public domain) — waiting for the user to confirm that's what "the free thing at home screen" means.
  5. Covers missing in the player for phone books (Greenlights shows the made-up cover) — asked: does regular AudioYam show it, and did covers appear later (fresh install makes covers one at a time)? Lock screen showed blurred art (Samsung style).

- Done (3 Dec, work 1f8665e, pushed, not built): store edition — "Bring your books" (components/bring-card.jsx: one box, an addon link or any key, tried against each service, Connected list unnamed; the 'cloud' group in store); TorBox / RD / AllDebrid / Premiumize / Debrid-Link sections + Addons hidden in store; services unnamed (SOURCES Cloud → "Your cloud service", listed in Sources only once connected; Home rows "Your cloud"); Home order in store: Audiobookshelf → Free audiobooks (LibriVox, new `free` block) → phone → what you brought (mixed); Book page not found → components/not-in-your-books.jsx (Search your books / Bring your books / Free classics; opens Settings group via 'ay:settings-group' event); wording fixed in Finding your books, WebDAV hint, Backup. Checked in the store web build (screenshot sent).
- 3 Dec, work 8c33d3f: store = an Audiobookshelf + phone app first, addons enhance it. Home default (store): Continue → Your files → your services (ABS, phone, Free audiobooks, addons / cloud) → Up next → Listen for → banner → suggestions (STORE_HOME in Home.jsx; a saved custom order still wins).
- 3 Dec, work (after 8c33d3f): store book page with no copy → "Not in your books yet" + "Get it from": Audible, Libro.fm, Spotify, Google Play Books, Kobo, Kindle, WorldCat (search links by title + author, not checked availability; storeLinks() in not-in-your-books.jsx). Shown only when no source addon is installed (with addons, their results show instead).
- Still open: covers missing in the player (asked the user), many deeper strings (player messages, ebook search "Looking in TorBox / Real-Debrid…") still name services in rare paths; next store APK needs "Build?".

- 3 Dec, work d174a0f (pushed, not built) — store pass (user picked 1,3,4,8,9,10,11):
  - neutral(): lib/edition.js (tested, tests/neutral.test.js) on toasts, player phase / error, providerName, and labels in Book, Home, available, your-books, ebook-search, book-actions; Settings notes.
  - Covers (both editions): playBook waits up to 2.5 s for findArt (phone book's cover made now via local.coverNowFor, else meta lookup); usePlayer shows artworkOf + re-renders on localCfg. Cause: a new install hadn't made / looked up covers yet; normal AudioYam had.
  - Bring your books takes an Audiobookshelf address (/ping → server prefilled, opens Your books), an OPDS catalog (added) or an addon; openSettingsGroup / takePendingGroup in lib/settingsgroups.js.
  - components/store-welcome.jsx: first-run card on store Home (Connect ABS / Add folder / Listen free / Bring your books / Not now) while nothing is added.
  - ios.yml: store + testflight archive TARGETED_DEVICE_FAMILY=1 (iPhone only).
  - android.yml store: also bundleRelease → AudioYam-store.aab on store-build; manifest without REQUEST_INSTALL_PACKAGES / USE_FULL_SCREEN_INTENT; update.jsx no self-update in store ("Updates come from Google Play").
  - docs/app-store/APP_REVIEW_NOTES.md (fill demo ABS login + pages address) and docs/app-store/GOOGLE_PLAY.md (decide package name before first Play upload).
- Built: store run #68 (v1.0.68, d174a0f) OK — store-build has AudioYam-store.apk + AudioYam-store.aab.
- 3 Dec, work (after d174a0f): podcast feed gone (404/410) → components/feed-gone.jsx: plain message, show found again by name (Open / Switch subscription / Remove); tests/feedgone.test.js. Both editions. Not built.
- 3 Dec, work (after cf6fc35): My debrid (user: home PC/NAS, own service, auto-delete + unpack). mydebrid/ (server.mjs no deps, Dockerfile node:22-alpine + 7zip, docker-compose with linuxserver qBittorrent, README set-up). App: MORE.mydebrid (source my, full edition only; key = the printed link http://pc:8686/<token>), SOURCES my hidden in store; tests/mydebrid.test.js; server tested against a mock qBittorrent (list, add, Range 206, token 404, path escape 404). Not tested with real qBittorrent / 7z. Not built.
- Built: full test APK #69 (v1.0.69, df8cea1, via test branch + dispatch) — My debrid, covers fix, podcast feed gone.
- Waiting on the user: test #68 / #69 on the phone; My debrid set-up on the PC (covers, welcome, Bring your books, wording); demo Audiobookshelf server for review; App Store Connect privacy label / support URL / age rating; Supabase SQL re-run; Play Console account + package name; "Build?" for store APK/AAB #2.

## 7 Dec — test APK #74 (v1.0.74)
- Built from branch `test` = 00547f6f: v1.0.66 + cherry-picks only: podcasts gone-feed, Free classics 27 languages, Book page compact Your copies, Book/File switch visible on light themes, Stats All time without skips, player tall covers whole + Dynamic colour accents (pastel on Paper & Ink; Android keeps coverWhole via InkwellLocalPlugin _whole.jpg). `test` was force-replaced (user OK); My debrid + store edition stay on `work` only.
- Next: user tests #74 → "Release" = push THIS selection (test, 00547f6f) to main, not work. What's new needs a card for these first.

## RELEASED 2 Dec
- AudioYam **v1.0.66** public (main = work = de932d1): Android release + in-app update, web app, iPhone **ios-25** (AltStore). Everything since v1.0.56: battery / screen-off fixes, light look by default (Animations / Glass blur / Shadows switches), Audiohub+ port, ebooks (read along, pages, big EPUB), WebDAV / Dropbox / SMB, unpack, Your files + offline Home, square phone covers, AudiobookBay phone fallback (config/abb.json), screen-off network log, What's new EDITION dec-2026-release.
- Posts written for the user: r/Audiohubapp release post + pinned "Start here" (with addon links and AI step), r/RealDebrid post (no addon links; points to r/Audiohubapp).
- Posted (3 Dec): r/Audiohubapp release post (was held by the spam filter, approved; Reddit preview showed v1.0.56 for releases/latest — use …/releases/tag/v1.0.66 in posts). r/RealDebrid: posting greyed out (restricted) — skipped; mods can be asked. r/TorBoxApp: user posts often there — suggested a comment on the existing post instead of a new one.
- Open: AudiobookBay phone fallback untested on the real site; 6 h car keep-awake window; square covers on iPhone; sources worker ABB change to paste into Cloudflare; maybe drop LibGen from the public all.json (user wants LibGen out); TestFlight secrets.

## STATE FOR A NEW WINDOW (30 Nov) — read this first
- AudioYam code: drdilips1/Audiohub branch `work` @ 5370f50 (all pushed). `main` = v1.0.56 (released 27 Nov). Not yet released to Android: everything after 2b40e39 (ebook Pages and recap, Premiumize Usenet, both Audiohub+ ports incl. OPDS, store edition, iPhone fixes).
- Last builds: Android test APK #59 and iPhone ios-22 (from 443b071). The 29 Nov port (OPDS, podcasts, calmer Home) is NOT built yet.
- GitHub rules (handoff/RULES.md, top): one push a day with the last commit [skip ci]; builds only on the user's "Build" (Android = push work → test without [skip ci]; iPhone = run ios.yml with edition full). About one build a day across all apps.
- Port base for Audiohub+ → AudioYam: up to a9383856 / d242d5b8 (29 Nov). Never port: Libby, MyAnonamouse, Mobilism, Anna's, Bookshare, tracker additions, own encrypted sync (cf backend), the Cloudflare update channel / Mac kit (the user said no).
- Waiting on the user: Ko-fi / Sponsors link; TestFlight secrets and app record; the Supabase setup SQL re-run (Delete my account); test feedback; release; Reddit replies.
- Daily check-in: scheduled task trig_01PCpiyjJTBAffk5JnV6Rknr (9:23 am IST), fires into the OLD session (session_01LZ6EjLVFgCitgwJTqHv1Tr). Re-create it from the new window if wanted.
- Also waiting: the LiveContainer import fix (note below) — port from Audiohub+ once confirmed there.

## Note 30 Nov — LiveContainer import (Reddit, LazzyEviil)
- Adding a file or folder does nothing for a user who runs the iPhone app inside LiveContainer (works on a normal install / iPad).
- Fixed first in Audiohub+ (InkwellLocalPlugin.swift, not built yet): ebooks are picked as iOS's own copy (asCopy), which needs no file access; on a failed copy the message names LiveContainer's "Fix File Picker" setting. Port to AudioYam once confirmed in Audiohub+.

## 25 Dec — Cinder Pro gaps, in batches (user: "Make batches and start work")
- **Batch 1 — on `work` 2fd50fa, test build #99 (v1.0.99, run 51695586660; replaced the OceanofPDF AudioYam-test.apk), not released:**
  - Reader **Define** (one word) = free dictionary: Wiktionary REST `en.wiktionary.org/api/rest_v1/page/definition/<word>`
    (`src/lib/dictionary.js`, AiSheet kind `dict` in reader-select.jsx); "Meaning here (AI)" when AI is on; multi-word
    "Meaning" stays AI. Wiktionary's reply shape not tried from the session (host blocked) — check on the phone.
  - **Hardcover progress sync** (`src/lib/hcsync.js`, `syncProgress` in sources/hardcover.js): status Reading/Read +
    `progress_pages` (ebooks, from Hardcover's `pages`) or `progress_seconds` (audio, `audio_seconds`) via
    insert/update_user_book_read; 1 min after progress stops, ≥5 % and ≥10 min apart, finish once; books already in
    progress when sync starts are seeded (not sent); no podcasts/comics. Toggle Settings → Hardcover → Sync my progress
    (on by default). Mutations not tried against the live API from the session — check on the phone.
- **Batch 2:**
  - **KOReader Sync — on `work` 284d2b1, pushed [skip ci], not built**: `src/lib/kosync.js` (kosync API from KOReader's
    api.json: /users/create, /users/auth, PUT /syncs/progress, GET /syncs/progress/:doc; headers x-auth-user/x-auth-key
    = md5(password); document = KOReader partialMD5 — 1 KB at `1024 << 2i`, i=-1…10, shift mod 32 so i=-1 → 0; tested
    against a Python port). Push: percentage with empty `progress` (KOReader then GotoPercent). Reader: "KOReader ·
    device · N% through — Go there" pill on open; push 20 s after reading stops + on leave. Settings → Reading &
    Kindle → KOReader Sync. EPUBs saved on the phone only (needs the file for the id). Not tried against a live server.
  - **Library folders — on `work` 7d912bf** (user OK'd the sample): Library tab "Folders" (`src/components/lib-folders.jsx`):
    tiles (2×2 covers, count, in progress), + New folder (kept in `libFolders` until a book goes in), inside: Rename /
    Delete above the usual grid; book menu "Add a tag" → "Add to folder"; Folders chip row on Library home. Built on
    the existing # tags (`bookTags`, synced). Checked in the real web app with Playwright.
  - **Test build #100** (v1.0.100, run 51699657950) from `work` 7d912bf = batch 1 + batch 2. Not released.
- **Batch 3 — on `work` (pushed [skip ci], not built):**
  - **Free to stream** (`src/sources/wpaudio.js`, `src/components/free-streams.jsx`, 4ba71cb): FullLengthAudioBooks +
    BookAudioBooks (same WordPress layout as Cinder's adapter: `article.post`, `h2.entry-title a`, `<audio>` per part,
    `.page-links` numbered pages; MP3s only on the site or `ipaudio*.club/com`). In a book's Sources (audio): one search
    (title + surname), exact matches; Play = openAndPlay; SOURCES `fla` / `bab` (hidden, free; not in the store build).
    Sites not reachable from the session — parsing tested on sample pages in Chromium only.
  - Left out: GoldenAudiobooks (needs browser cookies = site protection), Audiozaic (countdown + separate download
    site), I Am Going To Read (someone's private server at a raw IP).
  - **Comic Vine** (`src/lib/comicvine.js`): key in Settings → Metadata providers (full edition); comic pages show
    publisher · since year · issues · link, and its summary when the page has none; cached a week.
  - **`cinder-catalogue` branch** 229d55d: ebook-download extensions (contentType "books" / "ebook") left out, so none
    of the never-list sites show; still not merged into `work`.
- **Batch 4 — on `work`; batches 3+4 in test build #101 (56ddbe9), not yet confirmed on phone:**
  - **MangaDex** 2b1ce49 (`src/sources/mangadex.js`): official API; results in Discover searches and comic pages
    (not on audiobook/ebook pages) as comic rows read in the app; `comicJson()` turns its feed / at-home answers into
    the reader's { issues } / { pages } (chapters.js, comic-reader.jsx, IssueList use it). One chapter per number,
    `settings.mangaLang` (default en), safe + suggestive only, data-saver pictures; `settings.mangadex` false = off.
  - **Royal Road** 56ddbe9 (`src/sources/royalroad.js`, `src/lib/makeepub.js` with fflate, `web-novels.jsx`):
    Discover search → Web novels → Get the book = EPUB of up to 600 chapters (4 at a time) made on the phone, saved
    with `keepBytes` (now exported from epub.js) as `rr:<id>`, opens in the reader; hidden anti-copy lines removed;
    lazy-loaded, not in the store build. Made EPUB checked with the app's own epubToHtml in Chromium.
  - Left out: WEBTOON (its pictures need its own Referer header, which the reader can't send; many are on MangaDex),
    magazines (file hosts with accounts / countdowns), Seekquel (no public API; it imports Hardcover's CSV, and
    Hardcover sync is in batch 1). Sites not reachable from the session: parsing tested on sample pages only.
  - e35e991 Dictionary: pointer meanings ("The state of being X", "Plural of X", "In an X manner") also show X's own first 2 meanings (`ref` / `refDefs` in dictionary.js). Not built yet.
  - 9adc4a2 + next: on phone (#101) Discover showed neither. Now Discover has its own **Manga** (`manga-results.jsx`) and **Web novels** sections, both lazy, full edition only, each showing Searching… / didn't answer: <error> / nothing found (errors also logged). MangaDex no longer injected into SourceResults (it was folded among addon rows). `src/lib/comicjson.js` loads mangadex.js only for MangaDex links, so the store build has no MangaDex. Royal Road human-check page → clear error.
  - Library Home: `FolderRows` — each folder with books is a `Shelf` of covers (See all opens it); replaced the chip row.
  - Surprise me 🎲: `surprise(again)` exported from discover-tabs.jsx; opens Book with `surprise: true`, Book's topbar shows 🎲 that `nav.replace`s with the next pick (session no-repeat set). Back → Discover.
  - Test build #102 (v1.0.102, adc0201): dictionary fix, Manga / Web novels sections, folder rows, dice. Not yet confirmed on phone.
- **Journal design (Dipash look) — branch `journal` on Audiohub (87fe756, off work), NOT merged, not built.** Brief: the
  user's AudioYam-Journal-handoff.md (copy of its CSS in `src/journal.css`, glow in `src/lib/glow.js`).
  - Settings → Appearance → Design: Classic / Journal (+ Ink / Paper / Noir / Your theme). `settings.design`,
    `settings.journalPalette`; `journalOf()` + `JOURNAL` in theme.js (sets data-design / data-journal, accent vars,
    drops data-polish). Theme / accent / dice change while Journal → journalPalette 'yours' (app.jsx effect).
  - Fonts: @fontsource/dm-serif-display (latin, latin-ext) + @fontsource-variable/manrope, imported in main.jsx.
  - Glow: `useCoverGlow(url)` (src/lib/useglow.js, stack: last screen wins), `.jr-glow` in app.jsx; body transparent.
  - Home: `src/components/journal-home.jsx` (JrMasthead with ThemeDice, JrFeature = one rec per day via persisted
    `jrFeature`, JrContinue, JrShelf, JrList, JrNumbered); Home.jsx picks them when `jr`; other rows restyled by CSS.
  - Book page: kicker + glow + pull-quote first sentence (Description), rest by CSS under `.screen.book` (needs that
    specificity: styles.css has `:root .screen.book …` rules).
  - Test build #104 (87fe756) on phone: user liked it overall but said too spaced out, no sheen / contrast / clarity,
    masthead misaligned. Round 2 f343174 (journal.css end): --gap 28, --edge 20, stronger text colours, 1px lines,
    soft cover shadows + accent button top light, light-mode glow about half, Classic BookCard / pills / tiles /
    mini player flattened, masthead short date + dice inside (checked 320–412 px). Not built yet.
  - Next after OK: player, Library, Discover, Podcasts, Settings, Beyond the book.
  - **Owner's Journal feedback log** (user: "keep noting which I send"; no build until they say). Status in [ ]:
    1. [done f343174] Too spaced out in places.
    2. [done f343174] Sheen, contrast and clarity missing.
    3. [done f343174] Masthead name ("studio name") misaligned on the phone.
    4. [done f343174, my own from their screenshots] Classic cards / pills / tiles / mini player; Resume gradient; strong glow on bright covers (light).
    5. [done a104c31] Sources section (Audio / Ebook results) too much margin: redesigned as a compact list (format as a
       brass word, one chip line, flat 38 px buttons, 1px dividers). Checked with a mocked addon in Chromium.
    6. [done a104c31] "In general margin is too much": --edge 16, --gap 22 everywhere in Journal.
    7. [done a104c31, on journal only] Addon error showed the name twice ("X X isn't answering"). Also wanted on work.
    - Not a code issue: "LibGen English EPUB isn't answering" is the user's own addon (AudioYam has no LibGen code).
    8. [done 4th round] Too much gap everywhere (Discover top: one-line search, tabs as small words, tighter).
    9. [done 4th round] Book page upper texts misaligned: .book-hero had 24px side padding on top of the content's;
       now head and body share var(--edge); publisher / badges left-aligned.
    10. [done 4th round] Your copies + "Last played" tag unsightly: plain list, Last played = small brass word,
        first copy = 2px brass bar + filled dot, tags as plain small caps. Checked with injected sample markup.
    11. [done 5th round] "Dipash looks more polished and premium" (their movie app's Journal): square covers now go
        edge to edge and fade into the page (Home feature + book page; tall covers stay framed), rating as a big serif
        number on the picture (useTileRating), first lines of the description in lists (rowCache keeps description,
        280 chars), "why" line under the feature, big Continue covers, "A world worth exploring" block (1 big + 2
        staggered, from the top list; numbered list continues from the 4th), new Rosé palette (wine on warm grey).
    12. [done 6th round] Feature same all day + "daily edition" not wanted: masthead is name/date/dice only; Picked
        for you is a 5-slide swipe carousel with dots, auto-advances every 8 s only while on screen and app open,
        stops for good once touched. Rating moved under the picture (was unreadable on bright covers).
    13. [done 6th round] Washed out / faint: no fades or masks over covers, darker secondary text (--ink-muted).
    14. [superseded by 20] Heart / thumbs row: owner wanted a redesign, not removal.
    15. [done 6th round] "Show N loose matches" counted ebooks under Audio: now per tab. Ebook loose list was the same
        book: otherBook treated "Harry Potter 1 Harry Potter and the…" (series name first) as another book; fixed.
    16. [done 6th round] Hero by Rhonda Byrne hidden in loose matches: the TorBox copy's name "Hero by Rhonda Byrne"
        was taken as the title; splitAuthor now reads "Title by Author" and sameBook drops a trailing "by <author>".
        Fixes are on journal; also wanted on work.
    17. [done] The Secret (Rhonda Byrne): 123 unrelated results shown. run() returned the precise (title+author)
        search's results unchecked, but many addons ignore the author. Now every result goes through sameBook; a
        short title (<=2 words) with nothing that fits searches once more with "title author" as the words.
        On journal; also wanted on work.
    18. [done] "Search too slow in general" (build #105): Journal Home fired 5 carousel rating lookups and fetched
        the top list twice at start, queueing later requests. Slides now fetch their rating only once shown; the top
        list is shared (topOnce). Not measured on the phone; confirm with the next build.
    19. [done] "Like Dipash, a collapsed thing near Listen that expands to show source results": Journal book page
        has a folded "Sources · N audio · N ebook" row right under the actions (Book.jsx jr-src, srcHere = the same
        cases as Classic's Sources); opens SourceResults in place, search starts with the page. SourceResults takes
        onCounts. Where to get it button and the lower Sources block are hidden in Journal only.
    20. [done] Part between author names and Available "weird, not symmetrical"; heart/thumbs were NOT to be removed
        (my item 14 misread it): restored and redesigned. Journal book hero is a 3-col grid: Rating | Genre (first
        genre) | Publisher strip with labels and hairlines; then Save | Liked it | Not for me | Read later as four equal
        labelled cells (pill-lab / pill-txt spans, hidden in Classic). The ⋯-menu verdict copies were taken out again.
    21. [done] "See that search is fast": source results already stream per addon and Discover's searchAll runs
        every source in parallel; the one serial step was my short-title retry, now started alongside the first
        search (serial only for addons with a requests-per-minute limit). Test build #106 = journal ed37a3c.
    22. #106 on phone: MangaDex "Timed out after 15s"; Royal Road "HTTP 403 — Just a moment…" (Cloudflare check on
        every search). Royal Road can't be searched without bypassing it (not allowed): section now says so and links
        to the site's search in the browser. MangaDex goes direct (relay worker inkwell/workers/audiohub.js RELAY_OK
        lacks api.mangadex.org); timeout message now suggests a network block. Asked owner to open
        https://api.mangadex.org/ping in the phone browser to see if the network blocks it.
    23. [done] Sources fold on the Journal book page: open by default, tap the row to fold.
    24. MangaDex ping hangs on the owner's network (DNS block). Added in-app DNS over HTTPS like Dipash: DohClient.java
        (OkHttp + okhttp-dnsoverhttps; Google, then Cloudflare, then system) only for *.mangadex.org/.network;
        InkwellWeb.dohRequest for its JSON (http.js viaDoh), DohWebViewClient (MainActivity) for its images.
        DohClient compiled here against the OkHttp jars; the rest compiles on the build machine. Not run on a phone yet.

  DECISION (owner, 27 Dec): Journal doesn't suit AudioYam — staying on Classic. The `journal` branch is parked
  (last 939decc). Fixes that aren't design were moved to `work` (commit below): matching (items 15-17), loose matches
  per tab, doubled addon name, Royal Road/MangaDex messages, MangaDex DoH. Not moved: everything Journal-only
  (journal.css, glow, Home/Book/Settings Journal parts, fonts, rowCache description).
    25. [done, work] Server off on a book page: red "Audiobookshelf server isn't answering…" and a dimmed Listen.
        Listen is no longer disabled while an abs book loads; a tap (while loading or after the error) goes to
        player.openAndPlay, which plays a ready TorBox/RD copy after 6 s or any other copy if the server fails. The red
        line is gone when another copy exists (useWhere); only-on-server shows "Your server isn't available right now." 
    Test build #108 = work 92fa386 (Classic + all fixes, MangaDex DoH). The Java side compiled there.
    26. [done, work] "It doesn't have free stream to play?": FreeStreams (Sources → Audio) rendered nothing unless it
        found the book. Now always shown with status; a site that fails is named and not cached. Still only inside
        Sources (discover books, ebooks, non-owned copies), not on books you already own.
    27. [done, work] "Search very slow, better in Journal": Journal Home ran few rows; Classic Home/Discover run many
        tiles, each with cover/detail (meta.js queue, 3) and rating lookups (ratings.js limited 3 + Goodreads 4).
        New src/lib/foreground.js: Discover searchAll and SourceResults searchSources are wrapped in foreground();
        those queues await backgroundTurn() (until no search runs, 8 s max). Test: tests/foreground.test.js.
    28. [done, work] Classic book page (owner, 28 Dec): (a) Where to get it → SourceResults in a fold (.src-fold, open
        by default, counts via onCounts), lower Sources blocks dropped when shown there (srcHere); (b) .screen.book.hero-art:
        cover as a full-width square at the top fading into a dark --dyn wash down to the sheet, small cover hidden, white
        text with shadow, links still tappable; (c) "About ▾ · Publisher › · Details ▾" (.hero-folds) — About
        (Description) / Book details (BookInfo) open at the top of the body; AskCard chips stay in the body.
    29. [done, work abc43a5] "Too much contrast between upper and lower part — like Dipash": .book-body in hero-art is a
        --dyn tint (78% opaque at the top, fading to 6% by the end), no shadow; muted text darkened on it.
    30. Owner asked for "some fix for libgen source": declined — LibGen is on the never-add list (RULES). It's the
        owner's own addon; AudioYam has no LibGen code to fix. General addon handling (errors, matching) still applies.
    Test build #109 = work abc43a5 (book page cover hero + tint, folds, Sources fold, foreground searches, Free to stream status).
    31. [done, work] After #109 (owner): sheet top solid --dyn 30% tint (Get both card was split by see-through top);
        cards see-through on the tint; Sources fold tighter (empty .src-head hidden); .free-row styled as a result card;
        StoryShots summary = .ss-chip beside Audio/Ebook (SourceResults kindExtra prop; tile hidden when srcHere);
        "Where to listen or read" only when it has something to say (not when Sources show).
    32. [done, work] "Your copies in Available with listen + ready sign": YourCopies row removed; copies-check list only
        when a copy looks shortened; Available adds addon copies; .avail-dot green on listen/quick chips (ready),
        amber on fetch; chip border green when ready.
    33. [done, work] Hero pills (heart/thumbs/Read later) on dark glass; moved from above the title to just above
        the About · Publisher · Details row.
    34. [done, work] AskCard (What's it about? · 5 key ideas · …) inside the About fold (Description shows with children).
    35. [done, work f25e14f] Sources folded view: top 3 per source (topEach via bySource), audio and ebook; Show all when more.
    36. [done, work] Server off → page stuck on "Listen now" spinner with nothing below (all gated on !loading while
        getDetails hung). Book.jsx: `slow` after 6 s, `settled = !loading || slow` gates Sources (srcHere also when slow),
        Usenet, RelatedRows; Listen spinner stops; note "Your server isn't answering…". Owner rule: wherever the file
        is, the page is the full book page with all usual sources.
    37. [done, work] Owner: stretched cover "isn't working" → normal .book-cover back, hero bg img hidden; dark --dyn
        wash, white text, folds and tinted sheet kept (item 28b reverted).
    Test build #110 = work 25db12c (items 31-37).
    38. [done, work] After #110 (owner): colours as before today (hero-art class no longer set — its wash/tint/white
        text are dormant CSS); top + lower one surface (.book-body transparent, no radius/shadow/handle, margin 0);
        "Tap to fold" on the Sources line; facts-line bar removed; tighter book page (empty blocks hidden, row gaps
        6/14 px, card title no reserved 2nd line on the book page).
    Test build #111 = work 285aa1a (item 38).
    39. [done, work 15f3a44] Free to stream missing on The Overstory (owner: works in Audiohub+): it rendered only in the
        Audio tab, which doesn't exist when addons find only ebooks; and SourceResults returned null with no results.
        Now freeHere/freeOwn: shown above Ebooks when there are no audio results, and alone when nothing was found.
        1b122c0: also with no addons installed (Book.jsx renders FreeStreams itself then).
    40. [done, work] Free to stream + LibriVox (src/sources/librivox.js search by main title, sameBook-checked; label
        "public domain, read by volunteers"). Free Classic AudioBooks asked for too: NOT added — its host isn't
        reachable from the dev session, so its pages couldn't be read; needs the host allowed or sample HTML.
        This window declined the unlicensed sites; the Audiohub+ window then added GoldenAudiobooks, HotAudioBooks and
        AppAudioBooks to work (e913b4a). Merged with LibriVox in 54444ac: IMPL = { lv, fla, bab, gab, hab, aab }.
        Owner: leave all six as they are.
    41. [done, work ccd9688] Manga (MangaDex) and web novels (Royal Road) off for now — Discover.jsx OFF_FOR_NOW = true
        (code kept; mangadex.js still lazy-loaded by comicjson.js for MangaDex links, now unreachable).
    42. [done, work] Owner: DNS "throughout the app" as a Settings option, not a fallback. Settings → Finding books →
        Network → "Secure DNS" (Android only; settings.secureDns, off by default). On: http.js send() routes every
        http(s) request with a text/no body through InkwellWeb.dohRequest (any method now; returns status/type/text),
        DohClient.all = true (dohAll) so DohWebViewClient serves every non-localhost http(s) GET without a Range header
        through OkHttp+DoH (Google → Cloudflare → system). Binary downloads (getBytes) and audio streams stay normal.
        Java compiled here against OkHttp 4.12 jars; untested on a phone.
    Builds #112/#115/#116 were run by the Audiohub+ window. #116 = work f4c12a4 (1.0.116) has items 39-42 + its own
    f4c12a4: Free to stream shows only when it finds the book (looking / not-found / error lines removed again).
    43. [done, work 9553b27] #116 report: book page stuck on Available "Looking…" and the screen froze (no scrolling).
        Not reproduced in the harness (requests fail fast here; page stayed responsive). Fix so far: available.jsx
        gaveUp after 20 s — then reverted (owner: "if it is looking let it circle"; the spinner stopping means the
        app froze).
        Report from 1.0.119 (built by the other window): no freeze clue; "screen-off: localhost 145 requests/min" (not
        conclusive — netlog counts all resource entries, a book was playing). 6d51350: src/lib/freezelog.js — a
        long-animation-frame ≥ 1 s logs [Freeze] with the running script/function (tested in Chromium with a 1.5 s
        busy loop); report adds "Secure DNS: on/off". Next: owner builds, reproduces, sends a report.
    Test build #124 = work 46869ba (1.0.124): freeze recorder + other window's 22b5efc. (#122/#123 cancelled.)
    44. [done, work] #124 report: no [Freeze], Secure DNS off. Owner turned glass blur off → page responsive and Sources
        fast (the "freeze" was drawing, not code — blur over a long page). "Looking…" still stuck: findEditions /
        findOwned waited on Promise.all with no per-service limit (ABS at a Tailscale address that doesn't answer).
        safe() now races each service against 25 s → [].
    45. [done, work] Lighter glass (owner): with data-fx-blur, no backdrop-filter inside .screen (badges, pills,
        cards); only .tabbar, .mini-player, .sheet, .topbar .icon-btn.glass at blur(8px).
    Test build #125 = work f25fdea (1.0.125): items 44-45.
    46. [done, work] The real "frozen circle": Motion is off by default, and html[data-motion='off'] * sets
        animation-iteration-count: 1 — so .spinner turned once (0.7 s) and stopped. Spinners now stay infinite.
    47. [done, work 8874940] findEditions(book, onPartial): each service that answers with hits calls onPartial
        ({…, pending:true}); Book.jsx passes setEditions; Available keeps Looking… while editions.pending;
        "Where to listen or read" waits for !pending.
    Test build #130 = work 8874940 (1.0.130): items 46-47. (#129 a8a6e02, other window, cancelled.)
    48. [done, work 6d35535] Trim (owner: "trim and declutter once every few weeks; keep the code clean"):
        14 exports referenced nowhere removed (knip + grep: PeopleRow, guessCovers, GenreChips, sendToRd, taste
        VERDICTS/REASONS/clearRating, …) and 413 CSS rules whose selectors use only classes absent from all JS/JSX/
        index.html (postcss; :is()/:not() lists ignored; dynamic prefixes like font-/t-/theme- kept). Verified with a
        Playwright tour (home, tabs, search, book) — identical pixels. styles.css 14.7k → 12.9k lines. Repeat this
        every few weeks. Visible declutter: list put to owner.
    49. [done, work 4ff4b12] Removed for good (owner): Web novels (web-novels.jsx, royalroad.js), MangaDex search
        (manga-results.jsx, mdSearch/readSearch; comicJson/readFeed/readPages kept so saved series still open; DoH
        host kept), and My debrid (mydebrid/ folder, MORE.mydebrid, myStatus, SOURCES.my, tests). 441 tests.
        Settings top level already grouped (11 groups) — no fold needed. Fresh Home = 4 rows + Customise.
        Asked owner: drop the Settings "Tracker" section (private tracker → qBittorrent; on the never-add list)
        and which book-page rows to drop. Owner: keep Tracker; book-page rows question skipped (nothing removed).
    50. [done, work baa63b4] Recommended for you "never changes": src/lib/recseen.js (persisted recSeen: title →
        first shown). recommendedForYou always mixes AI picks + topicPool, books first shown before today go to the
        back, first 10 noted. picksForYou asks the AI for 12 and names up to 40 earlier-day titles to avoid (stable
        within a day, so the 24 h cache still hits). Test: tests/recrotate.test.js.
    51. [sample sent, waiting] Journal-style Home hero (owner screenshot of a film app): full-width cover fading into
        its colour, eyebrow, big serif title, caps meta, blurb, LISTEN / + READ LATER, "About this book →", dots.
        Sample: scratchpad mock/hero-sample.html. Parked journal branch 939decc has JrFeature to borrow from.
    52. [done, work 0542bb1] Whole Home in the Journal look (owner approved sample home-journal.png):
        src/components/journal-home.jsx (JrSlide banner: square cover full width fading into coverColor darkened
        (--wash), eyebrow, Fraunces title, caps By/Read by + facts, blurb, LISTEN/READ (opens player or book) and
        Read later (readlists.toggleReadLater); JrContinue cards with progress line). Home.jsx: root .jr-home
        (+ .hero-first → masthead over the cover, date, greeting hidden); old FeatureSlide/ContinueRow/NowPick
        removed. Row (common.jsx): eyebrow + look ('list' | 'numbered' show 5 + Show all; 'tall' 2:3 covers).
        New Home section 'ebooks' (Gutenberg popular). Tab bar app-wide: icons hidden, small caps, accent line.
        CSS block "Home in the Journal look" at the end of styles.css (uses theme vars; --jr-serif Fraunces).
    Test build #131 = work 0542bb1 (1.0.131).
    53. [done, work] Banner auto-turn (7 s interval) removed for battery (owner); swipe/dots only, swiping past the
        last advances heroWindow turn. 30-min new round kept.
    54. [done, work] Banner round 2 (owner #131 screenshot): masthead band above the cover (hero padding-top), wash
        solid to the dots then a 44px fade, cover height min(100vw, 34vh) object-position 35%, blurb 2 lines,
        dice icon-btn on rgba(0,0,0,.28) (was white on white).
    55. [done, work] Top band see-through (owner): cover runs up behind the masthead under a 72→58% tint of --w;
        banner title clamped to 2 lines.
    56. [done, work] Long soft fade back (w 0–62% → bg); compact banner (art 27vh + band, tighter gaps, "About this
        book" line removed — tapping the banner opens it) so Where you left off + cards fit on screen 412x892.
    57. [done, work] No app name/date over the banner (owner): .home-logo/.jr-date hidden when hero-first; dice
        34px, rgba(0,0,0,.18), opacity .8; top tint only for the status bar. Cover 32vh + band: only Continue cards must fit (owner). Freeze cause unknown — asked owner whether Secure DNS was on and whether the mini player
        still responded. Merged other window's library/reader commits (3ec4871..26d2a2b).
    58. [done, work c2533ff, build #132] Whole cover edge to edge (owner): Home .jr-art square 100vw, img contain
        (tall cover whole on --w), fade last 14%. Book page: .book-cover full width square at top (tall = whole on
        blur), Source line gone (rating says "on Audible/…"), By · Read by · Publisher one line (.bk-people), one
        row of round buttons .bk-acts (Love, Like, Not for me, Read later, About, Details) replaces pills + folds;
        Get both box lighter. Nothing else on the book page changed (owner).
    59. [done, work f8eb945] Home: Continue your story closer under the banner (dots pb 6, jr-sec pt 14 !important).
    60. [done, work c309e06] Book page copies list (owner picked sample 1): SourceResults/SourceRow/FreeStreams take
        `compact` (Book.jsx only; Discover/Browse unchanged): .cp-row = fmt · size·language (+Best) · site·seeds·title ·
        service dots (tap = add) · one round ▶/⤓ (.cp-go) · ⋮ opens the old secondary buttons. Groups "Through your
        services" / "Free to stream · no account"; no-seeders etc. as text links; heading "All copies".
    61. [done, work 12426e9] Discover journal look (owner; Dipash pattern): .jd-head masthead, pill tabs, new
        components/journal-gallery.jsx replaces Grid in Moods/Genres/Free: 1 wide (16:9) + 2 + 3 tall (2:3), covers
        whole; past their edges mirrored blurred copies (.jg-ext) + 9% mask so the join can't be seen. Not built.
        Not yet made: book page "Ready for you" card with subtle gold-glint Play + last-played rule (owner OK'd sample).
    62. [done, work 3a6bc48, build #133] Discover: masthead removed (owner); tabs + every chip row collapsed into one row of native-select
        pills (.jd-pills: Show ▾ · per tab Mood/Length/Kind, Genre/Order, Language/Genre/Order · Books in ▾ · dice);
        JdHead serif title + note + See all → over each tab's gallery. Built #133.
    63. [done, work, build #134] Book page: "Ready for you" card in Available (rank: last played → phone → server/cloud/addon →
        instant service → fetch; Resume when started) with a hairline conic border + soft-gold glint (4 laps, off with
        Motion off / reduced motion); "+N more ready · Choose ▾" opens the old chips. Hero: blurred cover glow
        (.book-hero-bg img visible, mask on the container) — cover fades 62%→100% into it, no hard line. Cover 100vw +
        .screen.book overflow-x clip (owner reported the page not scrolling on phone; not reproduced in emulation).
        Discover sides 16px. Built #134.
    64. [done, work, build #134] Ready for you rebuilt to match sample 1: white .rfy card · eyebrow + place switch (.rfy-seg, ready
        places) · Play now (.rfy-play, ::before conic glint rotating 4 laps) + Read tile · "+N more ready · Choose ▾" ·
        Get both row inside (standalone .avail-bundle only without a card) · pills for the rest. WhereBadges' place
        chips moved to the facts line ("· in TorBox"). Built #134.
    65. [done, work, build #134] Quality floor (owner: a 2.8★/6-ratings Virtual Voice book in top titles): catalogs.js worthy(b,
        {strict}) + aiVoice(b). Strict (4.2★+, 30+ ratings, no Virtual Voice): Home Top this month, Recommended fill-up.
        Gentle (no Virtual Voice; drop 10+ ratings under 4★): New releases, Discover moodShelf (Moods/Genres, cached
        lists too). Banner "Top rated now" unchanged (4.5★/200+). tests/worthy.test.js. Built #134.
    66. [done, work, build #134] Owner: top = top-ranked non-fiction, no taste. Home.jsx topNonFiction(): audible.genre() of all 13
        GENRES.au merged, realBook + !isFiction + worthy(strict), deduped by title, score = bayes(4.2, m=300) ×
        log10(ratings+10); once a session. "Top titles" row (cacheKey homeTopNF, subtitle "The best-rated non-fiction
        right now") = its top 20 not owned; banner Top rated now = its 4.5★/200+. isFiction ignores "Nonfiction". Built #134.
    67. [done, work, build #134] Podcasts journal look (owner): "Podcasts" title gone, search at top; Listen/Shows/Discover as .jd-tab
        pills (+ episode-length pill on Discover, replacing the d-eq buttons); Head = serif .jd-sec.pod-jh; Top podcasts
        (ShowGallery) and Recommended episodes as JGallery (new generic export in journal-gallery.jsx, Frame exported;
        square small tiles .jg-tall.sq, 16:9 wide with mirror blend). Your shows grid / Up next / New episodes unchanged. Built #134.
    68. [done, work, build #134] Copies list: free-stream rows get an empty .cp-more slot so ▶ lines up with service rows; play
        icon in .cp-go gets class tri (translateX 1.5px, optical centre). Built #134.
    69. [done, work 4e7acb0] Discover/Podcasts search box margin-top 6px (.screen already pads safe-top + 8; the
        extra safe-top made a big gap on phones). Built #135.
    70. [done, work] Book page: Available's "Looking…" chip removed (nothing shown until a copy is found); All copies
        sub-line blank while looking. Built #135.
    71. [done, work] Ready for you plays free copies: free-streams.jsx exports useFreeHits(title, author) + freeSite(h)
        (FreeStreams publishes what it found; no second search); Available adds up to 2 "Play free · <site>" chips
        (kind 'free', rank 3.5: after instant service, before fetch) → player.openAndPlay. A book with only a free copy +
        ebooks now gets the card. Copies list .cp-st: "+" (.cp-plus) where a tap adds to TorBox/RD/Home. Built #135.
    72. [done, work] Hero line clickable (owner): bk-people "By"/"Read by" → Icon user / mic (.bk-who). HeroFacts facts
        via heroLink(): duration → Discover Moods with hours bucket (0-5 / 5-12 / 12-; openSearch("") clears search;
        moodPick now exported); "in TorBox"/"in Real-Debrid" → shelf (torboxLibrary / realdebridLibrary; Shelf gained
        `kind` + Both/Audiobooks/Ebooks switch when mixed); "On this phone" → Library audio/text where=phone. Genre tags
        → openGenre(): GENRES match or ad-hoc {name, au, match} → browse. .bk-link dotted underline. Built #135.
    73. [done, work] Library journal look (owner): home has no title — .lib-top-search (always there, drives libQ; the
        🔍 toggle only inside a shelf); lh-stats as gold caps line; ContinueCard = .jl-cont wide Frame 16:9 + round ▶ +
        caps/serif title/author + gold bar; shelf headings serif, "See all →"; shelf book-cards borderless; lib-tabs as
        pills. Built #135.
    74. [done, work] Book page footer-space (was fixed 72px): tabbar + safe + 24, and + --mini-h with .has-player, so
        nothing hides behind the player strip. .rfy-play and its ::after painted opaque (surface over bg) — in dark mode the
        conic glint showed through as a wedge. Built #135.
    75. [done, work] All thumbnails journal (owner): global :root .book-card / .show-card — padding/border/background/
        shadow off (dark glow too), cover radius 12, title 600 14.5, author 12.5 muted. Affects every Row/Grid/Shelf. Built #135.
    76. [done, work] BookCard = Discover tall tile (.jcard): Frame 2:3 (Cover only when no cover), rank/copies/fetch badges
        and rec ✕ on the cover, progress line only when started, jg-name + jg-sub (author · year · ★). Dropped from cards:
        match %, StoryShots S, CardFacts (StoryShots lookup per card gone too). Frame bug fixed: useEffect reset wiped the
        measured ratio of cached covers → filled and cropped; now state keyed by src. jg-name wraps to 2 lines. Built #135.
    77. [done, work] Home in Dipash's JournalHomeView measures (owner): .screen.home .row → 44px gap, hairline, row-head
        22px edge, kicker 11 gold caps, serif 24. Every .row-scroll of .jcard: 3 across ((min(100vw,640)-72)/3), gap 14,
        radius 6. Row look="shelf" → CuratorShelf (journal-gallery.jsx; Dipash JHShelf: big 1.35 + two right, 2nd stepped
        18px, blurb 6 lines, then 04–06 numbered serif lines) for Recommended. look="list" (New this season) = Dipash JHFresh:
        72px 2:3 Frame, serif 20, caps author·year·length, 3-line story. Built #136.
    78. [done, work] Copies list: cp-go shows ▶ (not ⬇) on uncached audio copies too — same action (fetch to service,
        play when ready); gold ring (.on) still only when ready. Built #136.
    79. [done, work] Ready card: "Resume ebook" / "Resume audiobook". rfy-both row removed — Play becomes "Get both & play"
        / "Resume · read along" (getBoth, using the card's best copy) once the pair check passes (that check already
        downloads the EPUB; epub.js docs map keeps it → Read opens at once); "ebook getting ready…" while checking.
        Read tile opens the checked ebook; otherwise downloads in place (lib/reader-preload.js preload + onDownloadProgress
        → Ring %), then nav to reader, which takes it via takePreloaded(uid). Not built.
    80. [done, work] Library groups.progress = oneEach(...) (one card per book, "N copies"). BookCard + gallery Tile: tap
        always → book page (ebooks no longer jump to the reader). Pending owner: simpler Ready card sample (Listen / Read
        only, mock/simple.html). Not built.
    81. [done, work] Library tap = openDirect(book) (common.jsx): ebook/comic → reader, else player.openAndPlay; catalogue
        entries (kind discover, au/gr/hc/ol/ab/sp) → book page. BookCard/SafeCard/Grid take `direct`; used by Library
        Books grid, cover grid, list rows, shelf groups, LibraryHome shelves. Elsewhere a cover opens its page. Long-press
        menu → Details. Not built.
    82. [done, work 5568851] GitHub #23 (new podcast episode starts mid-way): works.js sameWork cut titles at ':' so
       every "MURDERED: …" episode of one show was one book and took the last one's place. Episodes (source 'pod')
       never count as copies now; test in tests/works.test.js. Not built. Open issues checked 28 Dec: only #23 new.
        Replied #23; closed #16/#19/#20/#21 (fixed in v1.0.97) on the owner's OK.
    83. [done, work dde50d4] Ready card simple (owner OK'd sample mock/simple.html): two buttons only — Listen (dark;
        "Continue listening · Xh left" / "Ready in a few min · <service>" / "Plays now · length", still does Get both)
        and Read (format / "From where you are"; ring + % + "Opens when ready" while downloading). Place switch,
        "+N more ready" and pills removed: other copies are in All copies. Built in test #137 with 65a4b82, 7290822,
        445852b, 5568851.
    84. [done, work] Discover For you + Lists were still plain rows (other tabs use the gallery): now Home's journal
        measures via :is(.screen.home, .d-rows) in styles.css; eyebrows; Picked for you + Trending look="shelf",
        Top audiobooks "numbered", New audiobooks "list"; Short listens head serif + hairline. Not built.
    85. [done, work] Settings crash "reading 'name'" (owner, #137): DEFAULT_ORDER in src/sources/index.js still had 'my'
        (My debrid, removed in the trim) and sourceOrder() let unknown keys through. Removed + guarded; test
        tests/sourceorder.test.js. Not built.
    86. [open] Owner (#137, Blood Sweat and Tears, 1 uncached TorBox copy): book page won't scroll past All copies;
        pulling shows the refresh circle, then stuck. Not reproduced in the harness (same layout scrolls, PTR clears).
        4828945: PullToRefresh calls onRefresh inside .then so a sync throw can't leave busy on. Asked owner for a
        problem report right after it happens + glass blur on/off.
        Report (1.0.137, blur off, still stuck): [Freeze] 8.9 s + 4.7 s "layout / drawing" on home; 223 m.media-amazon
        requests in 5 min screen-off. Cause found: since ec03697 every BookCard uses Frame, and each non-2:3 cover
        (most audiobooks are square) drew .jg-ext = 5 layers under filter: blur(12px) — 113 frames on a book page.
        Fix: Frame with shape <= 1 → .jg-frame.lite (contain on the tint, no layers, no mask); wide 16:9 keeps
        the blend. Screen-off Amazon requests not explained yet (may be resource entries from re-mounted imgs).
    Test build #138 = work ae0b8b0: items 84-86 (Discover For you/Lists, Settings crash, PTR guard, lite frames).
    87. #138 (owner): still can't scroll to the end (last row cut by the tab bar on Home, book page…) and the lite
        covers left an empty band above square covers. Lite frames reverted (ba2b5cc) — the old version drew one blur
        per card too, so it wasn't the cause. Harness: no cut-off (the end grows once when the next row loads, a
        second swipe reaches it); no inner scroller, no 100vh trap found. ea66aff: src/lib/scrollprobe.js — report
        lists, for the last 4 screens, scrollY + innerHeight (visual) of scrollHeight, footer-space, tab bar top–bottom,
        env / injected bottom inset, and any inner box the finger scrolled. Next: owner builds, reproduces, reports.
        #139 report: book "footer none" (Discover footer 146, tab bar 794–891, inset 48). Cause: styles.css
        `.screen.book .book-body > :empty { display:none }` (285aa1a) also hid the empty .footer-space, so the book
        page had no room under the tab bar. 510e2c9: `:empty:not(.footer-space)`. Built #140; owner: scrolls to the end now.
    88. [done, work] Owner (#140): switching apps and back shows a blank grey page until tapped. MainActivity.onResume:
        webView.postInvalidate() now + 250 ms; motion.js on visible: html opacity 0.999 for one frame (not transform:
        that moves fixed bars). Java not compiled here. Built in #141.
    89. [done, work e460039] Top strip (owner picked sample B, thin, blended): body::before fixed z 9 (below topbar
        z 10 and overlays), safe-top + 56px, 82%→0 bg gradient + blur(10px) masked to fade. Home hero-first: home-logo /
        AudioYam (serif 20) left, jr-date (10px gold caps) right, theme dice small after it. Built in test #141.
    90. [done, work 84890a0] Top lists (owner, 29 Dec). src/lib/toplists-data.js (lazy chunk, 13 KB gz): TIME 100,
        Modern Library 100 novels + 100 nonfiction, BBC Big Read, Booker, Pulitzer fiction + general nonfiction, Hugo,
        Nebula (to 2025 winners). Written from memory, every title/author checked to exist on Open Library (646, all
        real); list membership not checked against originals (Wikipedia/Wayback not reachable here). NYT 21st-century
        100 left out (unsure of its order). lib/toplists.js: bookOf (uid top:…, hidden source 'top' →
        sources/toplist.js details = Open Library), statusMap (read/started/yours), formatsOf (🎧 = Audible match,
        📖 = Open Library ebook_access public, same title+author; cached 30 d in topFormats), checkAll (3 at a time),
        builderQuery/bestRated (OL subject + first_publish_year, sort=rating, ≥20 ratings), canonForYou (weekly).
        UI: components/toplists-ui.jsx (Discover → Lists top: tag chips, list cards, prize cards, genre/years/stars
        builder), screens/TopList.jsx (route 'toplist': sort list/rated/short, filters 🎧/📖/not read, 20 lines at a
        time), Home section 'canon' ("From the canon", also in STORE_HOME). components/stars.jsx: StarsTap (tap →
        toast source + count, tap again in 4 s → reviews page), Stars, useFormats, Marks; added to JrLine, curator
        Poster/NumLine, tiles. Fix: Audible stars never matched — response_groups lacked product_desc (no title);
        added, cache key au7 → au8, result also carries min (length). Tests tests/toplists.test.js. Test build #143 (#142 stuck in GitHub’s queue, never started).
    91. [done, work, not built] NYT Best Sellers live + lists that update themselves. relay/index.ts v10: ?nyt=lists/…json
        adds secret NYT_KEY (Cloudflare Worker secret / Supabase secret), kept 6 h; 501 if no key. lib/nyt.js:
        nytLists (overview, top 5 each) / nytList (15), via relayUrl() then api.audiohubapp.com/relay, kept 12 h on
        the phone (stale shown offline). Discover → Lists "NYT Best Sellers" cards (hidden until the relay answers).
        lib/toplists.js loadLists merges raw.githubusercontent.com/drdilips1/Audiohub/lists/toplists.json (branch
        `lists`, orphan, data only; checked weekly; same id replaces). Owner must: get NYT key (developer.nytimes.com,
        Books API), add NYT_KEY secret to the relay worker, deploy the new relay/index.ts.
    92. [done, build #144] Share a book (owner: "no option to share"). lib/sharebook.js shareText/shareBook
        (InkwellWeb.shareText native, navigator.share, else clipboard): 📚 title by author · Audiobook/Ebook · read
        by · length · year · ★ rating from source (count) · 280-char about (markdown stripped) · public link only
        (Goodreads/Audible/Open Library/… else a Goodreads search) · "— shared from AudioYam". Fills narrator from
        the page (Audible facts), length from meta or topFormats. Book page action row "⤴ Share" (7th button) and
        press-and-hold menu "Share" (new icon 'share'). sources/toplist.js drops OL subjects with ':' / '='.
    93. [done, build #144 c55d562 + lists branch] TIME 100 Best Mysteries & Thrillers (2023): 92 of 100, from Open Library
        reader list OL235275L (davidscotson; page 1 HTML + export JSON + key search), duplicates/foreign titles cleaned,
        years corrected, oldest first. kind 'genre' genre 'mystery' (+ fiction tag), chip "Mystery & thriller". Also in
        lists/toplists.json (phones get it weekly). time.com answers 406 to this server; Wayback still unreachable here.
        Other TIME lists (nonfiction, fantasy, YA, children's, must-reads) and NYT 21st c. 100 still need a source.
    94. [done, work + lists branch, not built] TIME 100 Best Fantasy (2020) and 100 Best YA (2015): first 49 of each
        (fetch tool got only the first 49 from time.com; ?page= ignored, JSON-LD has no items). Years from OL, reprint
        years corrected by hand. ids time-fantasy (genre scifi), time-ya (genre ya, new chip "Young adult"). Phones
        get them weekly via lists/toplists.json. Still missing: the other ~52 of each, children's, must-reads, nonfiction.
    95. [done, work + lists branch] All-TIME 100 Nonfiction (2011), all 100: titles from time.com/archive/7125933/ (owner's
        link; time.com/archive/ pages load for the fetch tool), full authors/original years filled in, A–Z, id
        time-nonfiction. Try time.com/archive/ for the other TIME lists too.
    96. [done, work + lists branch, not built] TIME 100 Best Children's Books (2015, all 100, time.com/3393405/, original
        years by hand, genre 'kids'), 100 Must-Read Books of 2025 and 2026 (first 50 each, kind 'year', A–Z). New
        "New books · Must-reads of the year" section above the canon; chips Children and New books (NYT shows under New
        books). #144 shows the new lists from the lists file, but in the canon section and without the new chips until
        the next build. Still missing: 2nd halves of fantasy, YA and both must-read lists (pages load only 49/50).
    97. [done, work + lists branch] TIME fantasy complete, 101 (TIME's own count): post-2000 books from Goodreads list
        153914 (owner's link, user-made, 114 entries) — dropped pre-2000 books not in TIME's verified first 49, obvious
        self-published adds, and Song of Blood & Stone (doubtful; 102 → 101). Test allows ≤101. Still missing: 2nd
        halves of YA and both must-read lists.
    98. [done, work + lists branch] TIME YA complete, 100 (2021 list): after Legend, 51 books 2012–2021 from Goodreads
        list 166045 (owner's link). pima.bibliocommons.com list (owner's link) answers 403 to us. Still missing: 2nd
        halves of the 2025 and 2026 must-read lists.
    99. [done, build #145 = 4e367e7] (fantasy/YA complete, children's, must-reads, New books section, chips.)
   100. [done, work + lists branch, not built] Goodreads: Choice Awards winners 2011–2025 in 12 category lists
        (gr-fiction … gr-history, kind prize, from 'Goodreads Choice'; authors via popular pages / Open Library, ~35 fixed
        by hand); gr-popular (top 15 published each year 2010–2026, kind prize); 8 reader-voted lists (gr-best-ever,
        gr-21st, gr-20th, gr-everyone, gr-sff, gr-ya-best, gr-crime, gr-memoirs; kind 'reader', <1000-ratings entries
        dropped, years from OL main edition). New section "Readers' favourites · Voted by millions"; prize row sorts
        juried prizes before Goodreads. Data chunk ~112 KB (lazy). Banned check: "Ocean" titles and author Libby Page
        are false hits. Goodreads 2009/2010 award pages 404.
   101. [done, work, not built] Home rows 'awards' (Award winners: last 2 years of every prize list) and 'thisyear'
        (New this year: gr-popular + TIME must-reads, this year first) via toplists.homePicks; on by default, in
        Customise Home; canonForYou now skips kind 'year', Goodreads Choice and gr-popular.
   102. [done, work b238c07, not built] Tile stars were hidden: .jg-sub was one nowrap line "author · year · ★" cut
        with an ellipsis, so on narrow tiles the stars fell off the end. Now .jg-sub-t (author · year) truncates and
        .stars-tap is flex:none (BookCard in common.jsx and Tile in journal-gallery.jsx).
   103. [done, work, not built] Home suggestions ≥ ★3.5 (owner). ratings.js HOME_MIN_STARS + lowRated(book, min, rt)
        (looked-up stars, else listing's own ≤5; unrated pass). Row prop minStars filters known-low items; BookCard and
        JrLine return null once their rating arrives low. Set on 16 Home rows: every rec row plus Gutenberg, Open
        Library trending, addon rows, LibriVox, old-time radio, Ebooks, Top titles. Own libraries/shelves untouched.
   104. [done, work faf892d, build #146] Design picks from samples (owner, 29 Dec: 1a, 1b-B, ribbon A, transition).
        - List cards: first 3 real covers fanned (toplists-ui FanCover; looks up a cover when the list has none).
        - Clothbound fallback cover in common.jsx Cover (.cover-orn ornament; CSS at end of styles.css).
        - Laurel tags: toplists.js honoursOf/honourTag/readyHonours (title + author last name). components/honours.jsx
          LaurelTag on BookCard, gallery jg-tall and jsh-poster (Frame takes children); HonourChips under Book hero facts.
        - Transition: lib/fly.js (View Transitions, name bk-cover; skipped with reduced motion). Tiles flyOpen;
          nav.js setPopHook(flyBack) from app.jsx; animated Back restores scroll after render (setTimeout 0).
   105. [done, work 1ab3220, build #148] Slow play fix (owner: instant copies took 2 min). Cause: getDetails (non-fast,
        used by quickPlay / Ready card / copies) awaited meta lookup(), queued in meta.js schedule (3 at a time, FIFO)
        behind every tile/list-card cover lookup. Now lookup(book, {urgent}) skips the queue; getDetails races it
        with 2.5 s (then metaNow); player findArt uses urgent too.
   106. [done, branch release-next 3747fca, build #149] Owner: next public release WITHOUT the journal look / appearance.
        release-next = main 5971d04 + easy + medium features cherry-picked from work, fitted to 1.0.97's screens:
        dictionary, Hardcover + KOReader sync, Folders (+ smart folders, folder rows), Comic Vine, Free to stream
        (FLA/BAB/gab/hab/aab, LibriVox, Parable; free-streams.jsx at f4c12a4 state), server-off Listen, 6 s page fix
        (hand-applied), searches first, Sources/Available 25 s limits, freeze report, Recommended daily + quality floor,
        Top titles non-fiction (old row look), #23, Sources crash, pull-to-refresh, blank screen fix, source matching
        (029f154 without manga/web novels), Secure DNS, footnotes / hands-free / finish line / activity, whole-library
        covers + Grimmory/BookOrbit, Surprise me dice, Motion-off circles, shelf widget + app icons, Share (header
        button), ★3.5 Home floor (12 suggestion rows), fast-play fix. Left out: 8874940 (copies as each answers).
        Checks: lint 0, 454 tests, 3 builds, store build has no free sites, banned scan clean, browser click-through OK.
        Release = merge release-next into main (on "Release" only). work keeps the journal look for later.
        30 Dec: owner won't install over the app → android.yml input `alongside` (boolean): app id suffix .preview,
        name "AudioYam Preview", own release tag preview-build (AudioYam-preview.apk); test-build step skipped.
        Built #150 from release-next c15de78. Dispatch: -f 'inputs[edition]=full' -F 'inputs[alongside]=true'.
        30 Dec, owner "port all except looks": + top lists (toplists*.js, nyt.js, TopList.jsx, toplists-ui.jsx at
        faf892d^ = colour-block cards, stars.jsx, relay v10 NYT), Lists in Discover, Home rows canon / awards / thisyear
        (old Row, no eyebrow), Audible stars fix (au8, product_desc, min), book page length + genres tappable (old
        HeroFacts), Library tap plays (openDirect, direct prop), In progress once, copies as each answers (8874940),
        problem report scroll lines. CSS: list screens scoped (.tl-sec/.toplist, jr-* copied under them). Not taken:
        Ready card / copies slim rows / tile stars (looks). Checks: lint 0, 468 tests, 3 builds, browser OK.
        Built preview #152 (7f9c9ef). Owner: list card covers mostly blocks → 5520029 FanCover (useMeta lookup) on
        the old small fan; browser: 37/37 cards with covers.
107. 30 Dec — release-next: Look switch (Settings → Appearance → Look: Classic default / Journal beta). src/boot.js
     (index.html entry) loads ./main.jsx or ./journal/main.jsx by localStorage inkwell:look (lib/look.js; reload on
     change; Journal load error → Classic). src/journal = work's 42 differing files + everything importing them
     (151 files), made by scripts/gen-journal.py origin/work (re-run after rm -rf src/journal to refresh; it adds the
     Look row to the journal Settings). Also f25e14f (best three per source) and f25fdea (lighter glass). 5d71b04,
     preview build #153 (#154 push run cancelled itself). Browser: switch both ways, no errors.
108. 30 Dec — release prep on release-next (a6ea56e): What's new EDITION jan-2027-a, 8 cards (Free to stream full-only,
     LibriVox named only; NYT left off until the key is set); journal shares whats-new.jsx + app-icon.jsx (FROM_HERE in
     gen-journal.py). Install-over check: app id app.audiohub.player, signing cert same as v1.0.97 (sha256 a663b199…),
     versionCode = run number (>97). Launcher moved back to MainActivity (icon aliases removed: launchers drop the
     home-screen icon when the launcher component changes); canPickIcon() = false; ShelfWidget receiver kept.
109. RELEASED 30 Dec: AudioYam **v1.0.155** — main = release-next 6da45c1 (fast-forward from 5971d04). Android #155 OK
     (cert = v1.0.97's), web #21 OK, latest.json 1.0.155. iPhone not run (manual). #23 closed. What's new jan-2027-a:
     7 cards (Try the new look first; Faster and steadier dropped by owner; Free to stream all 7 sites kept, owner).
     Reddit posts (r/Audiohubapp + r/TorBoxApp update post, tag link) given to the owner. Next releases: work on
     release-next; refresh Journal with scripts/gen-journal.py.
     iPhone: ios-26 (AltStore, full, from main 6da45c1) published 30 Dec — install step hung ~15 min on the runner, then OK.
110. 31 Dec (after AudioBooth's notes) — release-next c46e9ed + work f674f2c, preview #156: sleep timer — Play within
     2 min of it pausing restarts it, pause during the fade extends it (player.js sleepAgain, setting sleepResume),
     native InkwellPlayer.sleepNote (channel "sleep"); SeriesCard "Queue the rest" (addUpNext from next unfinished);
     reader selection "▶ Play from here" (iw-listen-here {para, share}, audioTimeFor share); lib/words.js splitWords
     (Intl.Segmenter for CJK/Thai) in booktext wordIndex/locate + joinWords in transcript/scenefind; tests/words.test.js.
     Journal regen from work matches release-next exactly. Not done: transcripts .vtt/.srt, EPUB3 overlays, Chromecast.
111. 31 Dec — Reader: leaving while an ebook downloads (release-next 285ad30, work 8c1b9ff). The download already carried on
     and was kept (loadCloudEbook → keepBytes); now the Reader's cleanup adds a tappable toast "… is ready to read · Open"
     (common.jsx toast(text, ms, onTap), .toast.tap) and DownloadBar says "You can go back…". Not built yet.
112. 31 Dec — Reader taps (release-next 1fd92fa, work 51884bd): in scroll mode a tap on a paragraph never turns the page (the 22%
     edge zones scrolled when you tapped a line's start); tapMenu keeps share (shareAt via caretRangeFromPoint) so
     "Audiobook from here" starts at the tapped line; always shown — with no known copy FollowAudio.findAndPlay uses
     findOwnedQuick/findOwned (abs, TorBox, RD) then playBook + audioTimeFor. TTS item renamed "Read aloud from this paragraph".
113. 31 Dec — release-next 03446a0, work bbefe33, preview #157 (also carries 111, 112): audiobook transcripts —
     audiobookshelf.js transcriptOf(li): a .vtt/.srt in libraryFiles → book.transcript {url: /api/items/:id/file/:ino, global}
     → existing followPublished; transcript-view uses globalTime/seekGlobal when t.global ("Transcript from your library").
     Reader: Alignment row (readerAlign justify/left/center; readerJustify kept in step) + Custom theme (readerFg/readerBg,
     custom-light, panel pills in r-fg/r-bg). Still not done from the AudioBooth list: EPUB3 media overlays, Chromecast.
114. 31 Dec — Play start timer from Audiohub+ (40f3e5c) ported: lib/playstart.js, components/play-start.jsx (shared, journal
     imports ../../), player.js mark()/keepPlayStart hooks in both players, Settings → Playback row; release-next 6f0af70+,
     work b73ae5c, preview #158.
115. 31 Dec — Journal jcard covers cut top/bottom (release-next 4f8b39a, work fdfdc86, not built): journal-gallery Frame 'near'
     fill only for covers ≤2% taller (≤6% wider) than 2:3, else whole + blurred bands; img.h/.v edge mask 9% → 3%.
116. 31 Dec — Journal banner LISTEN (release-next b64063e, work ede9c22, not built): journal-home listenTo(b) pushes the
     book page and plays the book / last-played sameWork copy / library copy / findOwnedQuick (abs, cloud); banner tap = page only.
     (Owner's screenshot was Audiohub+; only AudioYam changed.)
     + Free to stream as the last fallback (release-next 9cbbe6d, work 9b04800): free-streams.jsx searchFree(title, author)
     shared with FreeStreams (same cache), started alongside findOwnedQuick; !STORE only (store build checked: no free sites).
117. 31 Dec — ON SCREEN: a book's films/series played in the app (release-next 51ae071 + 61d2788, work 9d609d5).
     Owner: "can AudioYam link a book page to movie, so it can play inside our app" → option A (native player), "Use my Dipash add-on".
     - lib/onscreen.js: Wikidata SPARQL (book label en|mul + author surname in en|mul label — many names are only "mul" now;
       P144 based on + P345 IMDb, no video games, GROUP BY imdb) → kept 30 days in store 'onScreen'; Cinemeta meta (tries the
       other type too; found:false = hidden). Streams: every add-on whose manifest has resource 'stream' + type movie/series
       (Dipash has NO built-in add-on: owner pastes his Torrentio/Comet link in Settings → Add-ons). Ready first, 1080p>4K>720p;
       Comet "sync library" action skipped (Dipash's ACTION regex). infoHash → debrid downloadLinks, biggest video file.
     - components/on-screen.jsx (journal copy generated): "On screen · Watch the adaptations" posters (▶ = best ready copy
       auto-starts), Watch sheet; series → seasons → episodes → copies, "‹ Episodes". Place saved in 'filmPlaces' from the
       native 'closed' event; resumes −5 s; >95% = done.
     - Book.jsx (both): loaded with import.meta.env.VITE_EDITION !== "store" (a plain STORE check let the store build bundle
       free-site code — checked: store build has no film code and no free sites). Shown only on Android (canWatch).
     - Android: InkwellVideoPlugin + VideoActivity (Media3 PlayerView, sideways, immersive, ±10 s, subtitles/audio track
       buttons, add-on subtitles + proxyHeaders), media3-ui + media3-exoplayer-hls added. Not compiled locally (no SDK) — CI.
     - addons.js (both): film/TV-only add-ons kept out of Home catalog rows and book search.
     - Browser-tested both looks with a mocked add-on (CapacitorHttp does Wikidata/Cinemeta on device; the browser needs CORS).
     + (release-next 258655c, work 15ab9bf) Owner: "few movies don't have sound" → VideoActivity DefaultRenderersFactory
       EXTENSION_RENDERER_MODE_ON + decoder fallback, org.jellyfin.media3:media3-ffmpeg-decoder:1.8.0+1 (x86 libs excluded, as
       Dipash). Fixed order (owner): ready first, then TorBox < RD < other, Comet < AIOStreams < other, 1080p < 720p < 4K < rest.
       Every open auto-plays: the top choice (Comet·TB·1080 ready) at once, else best ready when all add-ons answered (25 s
       timeout each); sheet stays open after playing so another copy is one tap away.
     + (release-next f516dd7, work 7129781) VideoActivity: Fit/Zoom/Stretch pill (prefs 'video'/'fit'), ← back, double tap
       left/right ±10 s (middle pause/play) with a brief hint; rewind/ffwd + subtitle buttons forced on. Order: gb>=10
       (behaviorHints.videoSize or "x GB" text) after all smaller ready copies; never 'top'. Not compiled locally.
     + (release-next 40cae9f, work 67985bc) Owner: "can't see it… hit and miss" (HP Philosopher's Stone, Journal). Section moved
       above where-to-get, no `settled` wait. Wikidata in TWO queries (book+P179 series, then VALUES films) — one joined
       query timed out (60 s) even with hint:optimizer None. Series-based items kept only as TV series when the book has
       direct ones (no HP fan films); P136/P279* Q185529 drops adult parodies. Fallback: Cinemeta search, exact sameTitle
       + author surname in writer/description. Cache key v2; empty kept 3 days. Live: HP, GoT, Shōgun, Normal People,
       Killing Floor→Reacher, Dune, Fellowship OK; Sapiens correctly none.
118. 31 Dec — FILMS, "build all" from the owner's GPT pitch (release-next 6d80126, work 2c68beb + a8bcaf9). Samples shown first
     (scratchpad/mock/screen-samples.png). Skipped on purpose (no data source): casting studio, Movie DNA, scorecards, deleted
     scenes, a separate SCREEN tab.
     - on-screen.jsx: IMDb badge; poster tap → FilmDetails (director, castList, genres, rating, trailer ytId → InkwellWeb
       openExternal YouTube, Want to watch / Mark as watched → store 'filmList'); "Timeline ›" (3+) → Timeline sheet (book row,
       oldest first, tabs Films/Series/Retellings via isRetelling); FilmSheets shared with the Watchroom.
     - Book vs film: bookVsFilm(imdb) = Wikidata enwiki sitelink → Wikipedia parse sections, first matching
       /differ|comparison|changes from|deviation|departure|fidelity|faithful|contrast/ → section text (p/li, no refs, ≤14)
       behind a spoiler tap, credit + link (CC BY-SA). Store 'filmDiffs' 30 d (none 7 d). Wikipedia 429s this server:
       browser-tested with its JSON format + TEST text only.
     - film-rooms.jsx: Watchroom screen (route 'watchroom' in app.jsx), WatchroomEntry card (Library home top + Continue tab),
       BooksBehindFilms (Discover, above DiscoverBrowse): Cinemeta top (cinemeta-catalogs.strem.io) ∩ Wikidata P144 + top-sitelinks
       films (8 s query) → store 'booksBehindFilms' 7 d; covers via meta.firstCover; tap → behindBook (want: uid).
       filmPlaces entries now carry film/ep/book (Carry on); a film watched to the end → Watched.
     - film-lazy.jsx: lazy loaders with import.meta.env.VITE_EDITION (store build: loader names only, no film code).
     - Addendum (release-next 628c8f0, work ac8c16e), owner asks: on-screen.jsx quickPlay() = one tap plays (first choice
       as soon as in, else best ready once all answered; next ready copy on failure, up to 3; no list); press(tap, long 550 ms).
       Poster ▶, Watch (films), episodes, Watchroom rows → quickPlay; hold Watch/episode → WatchSheet (sources, no auto-play).
       FilmDetails full screen (.os-full) + back; "Plot unknown" hidden. BooksBehindFilms moved from Discover.jsx into
       discover-tabs.jsx Lists view; discTab reset to 'you' at app start.
     - Addendum 2 (release-next 8339113 + next, work a2f960f + next): BooksBehindFilms at the BOTTOM of Lists. shelves.js
       serverBooks(12 s) caps absSrc.all() — an unreachable server left "Because you enjoyed" / "Hidden gems you own" grey
       forever (ownedTitles + hiddenGems). Journal: body:has(.screen.book)::before hidden (29 Dec frosted strip made a pale
       band over the full-width cover).
     - Addendum 3 (release-next d9faf98, work aecd9f3): FilmDetails sections (samples 1,3,4,2 of 6; cast initials and
       quick facts skipped): Episodes (filmMeta videos now carry thumb/about; fallback episodes.metahub.space still),
       FromBook (onBookPage flag from OnScreen → close + scroll top; else nav.push book), OtherVersions (adaptations
       cache → filmMeta, tap → details with back), trailer tile (img.youtube.com hqdefault). Hold an episode → WatchSheet
       with back to the details.
     - Addendum 4 (release-next 9696be4, work 8589240), owner's "book-to-screen" pitch, all 5: film-rooms FilmContinueLine
       (classic Home.jsx Continue card, after ComeBackCard slim) + FilmContinueCards (journal-home JrContinue row), lazy via
       film-lazy. on-screen FromBook: narrator/length/% + listenTo() (place → b itself if kind audio → library → findOwnedQuick
       server/cloud → else book page; no free-site fallback: free-streams.jsx differs per branch). onscreen.js filmSource(imdb)
       → store 'filmSources' + seriesLine(). BothBars (bookPlace via sameWork; film pos/dur or episodes done). Episodes:
       summaries past reached+1 blurred (.os-blur, tap shows). Not done (no free data): Rotten Tomatoes, "where the movie
       ends" within a book, TV sync, Trakt/Simkl (needs owner's account).
     - Fix: FromBook ▶ Listen said "no copy" with TorBox instant available (findOwnedQuick = account files only). listenTo
       now = voicecmd playScene(preset {moment:false, anySource:true}) → findCopies then fromSources (instant first).
119. 31 Dec — SHARP COVERS: Audible product_images['500'] is a different, smaller image than ['1024']. catalogs.js fromAudible
     keeps coverHi = img['1024'] (ROW_KEEP too); common.jsx Cover `hq` prop (book page .book-cover, both looks) →
     coverHi (unless chosen) || hiResCover(square || cardCover). Home banners (classic heroCover, journal JrSlide art) →
     coverHi first. Cards unchanged (400/500 px). squareCover lookup (meta.js) still 500 for Audible hits.
     - Then "covers too slow": image.js useSharp(url) preloads; Cover hq shows src at once, swaps to sharp when loaded;
       BgImage({url, sharp}) same for both Home banners. (Classic book page's first cover ~2.5 s in the test browser was
       the same before — network, not this.)
120. 31 Dec — THEME DICE LIKE DIPASH (Dipash android-local ThemeDice: a roll switches its Journal to "Your theme"). theme.js:
     rollTheme returns jrFollow: true (lastLook keeps the old jrFollow, so long-press restores); applyTheme sets
     html[data-jr-follow]. styles.css (work) block maps the Journal golds (#9a7a45/#d9bf8c/#c9a76a, jr-btn.primary,
     jr-date, Best tag, rfy, bars) to var(--accent); banner eyebrow a light accent tint. Picking a theme in Settings does
     NOT set it yet (only the dice).
121. 31 Dec — PLAYER FULL COVER (sample A) + FLOWING GLOW like Dipash (Ambient.kt). store playerArt 'full'|'framed'
     (Settings → Player background chips). player-ui FullPlayer: full && !night → .fp-hero (cover edge to edge, masked fade,
     top bar over it); PlayerBackground 'cover' → .fp-flow <Glow>. lib/color.js coverGlow → {a,b}; components/glow.jsx
     useCoverGlow + Glow (3 radial pools, transform keyframes 24–36 s × 5 alternate ≈ 2 min then still; reduced-motion none).
     Book.jsx (both) <Glow class="page-glow"> fixed behind; visible on the Journal book page (classic hero is opaque).
     Paper & Ink player hides .fp-bg — overridden for .fp-flow.
122. 31 Dec — BRIGHTER COLOURS (sample approved). styles.css (work) end block, scoped
     :root[data-mode=light][data-palette=paperink]:not([data-jr-follow]): bg #fffdf8, surface #fff, accent #c0761a,
     jr-btn.primary #ffc857, other jr-btn #1f8a70, eyebrows amber, covers saturate 1.15. Built with 120–122.
123. 31 Dec — Settings palette pick sets jrFollow = not ivory/paperink; accent pick sets jrFollow true (Settings.jsx both).
     Player Full cover no longer skipped at night (owner's 2:41 am screenshot showed the framed cover); night: cover 0.6, sepia.
124. 31 Dec — "colours look cheap" → premium gold & emerald (sample A) replaces the 122 block (same scope): bg #fbf6ec,
     body gradient #fdf9f1→#f6eedf, Listen gradient #f4d58a→#dcaa4c + inset highlight, Read later #2a7a66→#175446,
     eyebrows #a8681a. Player cover mask solid to 84 % (was 60 %); light glow wash g1 34 % on #efe6d6, pools 0.85.
125. 31 Dec — OWNER: "focus on speed, battery and functionality … lagging a lot". Glow pools 75vmax (110 was huge GPU
     layers), no will-change, book-page glow still; player glow animates 2 × alternate only with .full-player.is-playing.
     Removed fixed body gradient (124). JrSlide sharp only when active. #175 (d4eac13) was built BEFORE these fixes.
     Keep future visuals cheap: no fixed backgrounds, no huge animated layers, no per-slide big images.
     + Journal body::before top strip: backdrop blur removed (repainted every scroll frame; owner: "Audiohub considerably
       faster"), gradient 94/88 %. Blur removed from .laurel-tag/.honour-chip and book-hero pills. Built #179 (4a071e8).
126. 31 Dec — Player cover fade "not imperceptible": eased multi-stop mask 58→100 %, hero min(118vw, 62vh); night cover
     brightness(.62) sepia(.2) at opacity 1; .fp-full .fp-top .badge dark pill. (Both branches' styles.css end.)
127. 1 Jan — "cover takes long on the book page (Audiohub instant)". Book.jsx (both): coverBook = book.cover ? book :
     {...book, cover: initial.cover || found?.cover} for Cover/BgImage/Glow; useCoverColor(book.cover ? book : initial).
     Browser: a cached card cover showed in 0.1 s; the gap was cloud copies without own cover until getDetails.
     + "sources/results wait for the cover": Book.jsx settled = !loading || slow(6 s) || soon(1.5 s) || kind discover
       (sources, related rows). Not built yet.
128. 1 Jan — result boxes faint over the glow: styles.css (work) .screen.book .src-list/.cp-grp rgba(255,255,255,.9)
     (dark rgba(18,16,24,.9)), --muted = text 74 % inside results, cp-head var(--text). Not built yet.
129. 1 Jan — "text faded throughout": both styles.css end :root { --muted: color-mix(text 74 %, bg) !important }
     (Ivory muted was #857a6a ≈ 4:1).
130. 1 Jan — cover "title and author cut" (Invention of Yesterday): image.js findFrame took the cream margins of a
     text cover for square padding and zoomed. Now edge rows/cols inside the strips must average >= 60 % picture;
     FRAME_KEY coverFrames3. Journal book-page cover mask 80 % / .7 at 90 % (was 62 %).
131. 1 Jan — "text white so it stands out" (owner's white-on-dark sample): both styles.css end: --text #fff (dark/amoled),
     #15120e (light), --muted 80 % text on bg. 127–131 built in #183 (cb3a2fb).
132. 1 Jan — "list loads too slow; source results slow until it does". Measured (vite preview + Playwright): 28 relay
     calls every launch (22 = Home audible.genre ×13 + pool pages ×9, never saved), 160+ on first launch (tile ratings).
     New lib/listcache.js cachedList (IndexedDB 'inkwell-lists', 6 h, stale copy shown, refresh after afterStart(8 s));
     catalogs.js genre → cachedList(genreNow), pool → cachedList. foreground.js afterStart(ms). ratings.js limited/grLimited
     wait afterStart(6 s) then backgroundTurn; concurrency 2/2 (was 3/4). 2nd launch: 3 relay calls.
133. 1 Jan — film page "these all load too slow": on-screen.jsx epThumb → w300 (18 KB vs 94 KB), first 4 eager;
     os-hero bg = metahub background/small at once, medium via useSharp; onscreen.js cine() session memo. 132–133 built in #185 (3a26d63).
134. 2 Jan — owner: speed improved (#185). Book page glow "just green … combination of colours from cover, should trickle".
     Causes: cover host blocks canvas reads → coverGlow fallback (title hue); 2 hues weighted by saturation; pools under cover.
     color.js coverGlow → {a,b,c}, area weight dl*(0.3+max), hues ≥60° apart (cut-offs 3 % / 2 % of the top bin), fb flag;
     image.js imagePixels(url) (native CapacitorHttp data URL, memo) used by glow.jsx when fb; --g3; styles.css page-glow
     pools at 30vh/48vh/bottom, drift glow-a/b/c 26/32/38 s ×4 alternate, paused app-hidden / motion off.
     Player screenshot (#185, purple/orange cover glowing green) = same fallback cause; new code picks crimson/purple/magenta.
135. 2 Jan — The Arabian Nights (author Anonymous): 7 audiobooks only under "loose" (copies named by translator).
     sourceaddons sameBook: NO_AUTHOR (anonymous/unknown/various/traditional/folklore/empty) → title match is enough;
     match.js sameBook same skip. Test in match.test.js.
136. 2 Jan — play start 2.6 s vs 8–11 s ("Player starting"). InkwellPlayerPlugin: OkHttpDataSource over a static OkHttpClient
     (media3-datasource-okhttp added to build.gradle) + @PluginMethod warm({url,headers,tail}): GET 0-65535, tail → last
     512 KB, thread, read & drop. engine.warm; player.prepare() warms once per link (t.warmed); prefetch()/Book.jsx warm the
     paused current book. Java not compiled locally — first check the build log.
137. 2 Jan — Home section 'films' (BooksBehindFilms, film-lazy) before 'sources' in HOME_SECTIONS, both Home.jsx. Still in
     Discover. Saved home orders get it at the end. 134–137 built in #187 (c96047b); Java compiled fine.
138. 2 Jan — timer on #187: first plays 3.8–17 s, Audio link ~1 s (not warmed: only resumed books were). source-results.jsx
     SourceRow first={g === audioGroups[0]}: when acc(playVia).ready, after 2.5 s prepareMagnet → getDetails → player.prepare,
     kept in warmedCopies (15 min); play() uses it (skips prepareMagnet/getDetails). Not built.
    33. [done, work] Hero pills (heart/thumbs/Read later) on rgba(12,12,16,.72) glass + white border in hero-art.

## 24 Dec — RELEASED v1.0.97 + OceanofPDF (private) hand-over
- **Released** (user said "Release"): Android **v1.0.97** + web app from `main` = `work` **5971d04**. What's new
  (`dec-2026-d`): home-screen player widget (#20, paused when the app is swiped away, play resumes in the background),
  Android Auto with the app closed (#21: skip buttons jump by your skip lengths, a finished episode leaves Continue).
  No OceanofPDF in it (checked: only the ocean wallpaper files match "ocean").
- **OceanofPDF (private, never in public AudioYam)** — works in test build #96 (v1.0.96, run 51541708764), slow
  (the site's own timer + book page). Flow: hidden search in a book's sources (title + surname) → EPUB/PDF rows →
  Read: a hidden WebView presses the format (click / requestSubmit / submit until it leaves the book page), the site's
  code page text shows under the row, the user types the code (never automated, no cookie replay) → file fetched
  (own fetch, else DownloadManager into the app folder, watched) → opens. Fallback: the site's page in a sheet.
  - Code: Audiohub branch `ocean-test` **8a83005** (local to the AudioYam window) = Audiohub `test` branch now;
    the user has the bundle (`audiohub-oceanpdf.bundle`, `ocean-test` on top of v1.0.83 9eb963d). Handoff doc for it
    was given to the user (OCEANOFPDF-HANDOFF.md: files, flow, limits).
  - Files: android `OceanBook.java`, `OceanDownload.java`, `OceanParse.java`, `OceanPDFActivity.java`,
    `OceanPDFPlugin.java` (+ manifest activity/theme `AppTheme.OceanSheet`, MainActivity registers the plugin);
    `src/lib/oceanpdf.js`, `src/components/ocean-results.jsx` (+ hooks in source-results.jsx, Discover.jsx,
    ebook-search.jsx, styles.css), `tests/oceanpdf.test.js`, `docs/private-oceanofpdf.md`; flag `VITE_OCEANPDF_PRIVATE=true`.
  - **User (24 Dec): port it to Audiohub+, then remove it from AudioYam's GitHub.** Handed to the Audiohub+ window
    (it changes `inkwell/`; take the code from Audiohub `test` @ 8a83005 or the bundle; Audiohub+ is `app.inkwell.books`,
    same package, so the Java ports as is). **Only after the port is confirmed:** reset Audiohub `test` to `work`,
    delete the test-build artifacts of runs #86–#96, and the user closes draft PR #22 /
    `feature/private-oceanofpdf-webview` (not made by Claude).
  - **Ported to Audiohub+ (24 Dec)**: inkwell/ on `claude/books-tbm-apk-enhancement-h1p51j` (see handoff/audiohub-plus.md
    "24 Dec", commit 1677508). **AudioYam GitHub cleanup (24 Dec):** `test` reset to `work` 5971d04; Actions runs
    #86–#96 deleted (with their APK artifacts); PR #22 closed; Cinder catalogue kept without OceanofPDF on new branch
    **`cinder-catalogue`** (51873ac, on v1.0.97, not merged). **Still there (refused from Claude's session):** branches
    `feature/private-oceanofpdf-webview` + `feature/cinder-extension-catalogue` (user deletes them on GitHub) and the
    `test-build` release's AudioYam-test.apk (an OceanofPDF build; a clean test build of `test` replaces it). PR #22's
    diff stays readable on GitHub even after the branch goes (only GitHub support can purge it). Backup of all three
    old branches: `audiohub-github-backup.bundle` (sent to the user). Local `ocean-test` kept in the AudioYam clone.

## AUDIOHUB+ — what a new AudioYam window needs to know (24 Dec)
- **Audiohub+** is the user's private, main app. AudioYam started as its public copy and the two share most code
  (same `src/`, `android/`, `ios-plugins/` layout, same `app.inkwell.books` Java package).
  - Code: **drdilips1/bytewatch-stremio-addon**, branch **`claude/books-tbm-apk-enhancement-h1p51j`**, folder **`inkwell/`**.
  - Its handoff: `handoff/audiohub-plus.md` (same repo); shared rules: `handoff/RULES.md`; ideas: `inkwell/ROADMAP.md`.
  - `inkwell/src/` is also used by Audibrisk, Hearth and Duet: say so before changing it.
  - App IDs: Audiohub+ `app.inkwell.books` ("Audiohub Plus" in App Store Connect); AudioYam `app.audiohub.player`.
- **Porting rules**
  - AudioYam → Audiohub+: anything can go (Audiohub+ has everything AudioYam has, plus private sources).
  - Audiohub+ → AudioYam: 3-way merge per file (`git merge-file`), then scrub and grep. **Never** into AudioYam:
    Libby, MyAnonamouse, Mobilism, Anna's Archive, Bookshare, tracker code, own encrypted sync (see RULES.md).
  - Port base Audiohub+ → AudioYam: a9383856 / d242d5b8 (29 Nov), plus the 1 Dec port (work 7a848f8).
  - AudioYam → Audiohub+: taken up to 7 Dec (Audiohub+ b859075 "AudioYam ports C–G", through AudioYam f809ce2),
    and on 13 Dec the AudiobookBay phone fallback (Audiohub+ 6d38332: abbdirect.js, abbparse.js, pinnedGet;
    Audiohub+ reads AudioYam's `config/abb.json`, so keep that file on `work`).
  - **Not yet in Audiohub+** (AudioYam b3b8d66 → 5971d04, 13–24 Dec): titles in every script, Premiumize My files
    + book folders, Easynews chapters, Usenet button names, Bluetooth metadata crash fix (#18), chapter jump (#16),
    smaller source buttons, links → book data, Discover books in another language + "Search <language> releases",
    real-books-only recommendations, sleep timer Go back (#19), home-screen player widget (#20, + paused when swiped
    away), Android Auto with the app closed (#21) — all released in v1.0.97. The user asked about porting these; not started.
    Also wanted in Audiohub+ (24 Dec): the private OceanofPDF feature (see "24 Dec" above).
- **Audiohub+ builds** (only when the user says "Build"; ask first):
  - Android: GitHub `inkwell-apk.yml` on its branch, signed with INKWELL_KEYSTORE_BASE64 only (never another key).
  - iPhone TestFlight: **Codemagic** app `bytewatch-stremio-addon` (id 6b1adb5c83f8e838aba62af5), workflow
    `audiohub-testflight`, started through the Codemagic API (token is a session network secret) — build 5002
    uploaded 10 Dec. External group "family" was submitted for Beta review. SideStore IPA: `audiohub-ios.yml`.
  - Codemagic free tier: 500 Mac minutes/month shared with Dipash; an Audiohub+ build takes ~6 min.
- **Who does what:** the Audiohub+ window changes `inkwell/` in bytewatch-stremio-addon; the AudioYam window changes
  drdilips1/Audiohub. A port into Audiohub+ is done by (or handed to) the Audiohub+ window, which builds with its key.

## 27 Dec — pushed to AudioYam `work` by the Audiohub+ window (e913b4a)
- Free to stream: GoldenAudiobooks (gab), HotAudioBooks (hab) and AppAudioBooks (aab) added to src/sources/wpaudio.js — same ipaudio family as FLA/BAB; tested on live pages. Still empty in the store build (VITE_EDITION=store checked: no site names in the output).
- Player fix: a book whose parts have no length yet (the free sites' MP3s) started on the LAST or a random part when another copy of the book had a saved place. Now goes by percent, else the beginning (src/lib/player.js; test tests/freestart.test.js).
- Checks in AudioYam: eslint 0 errors, vite build, vitest 443/443. Not built or released — owner decides.
