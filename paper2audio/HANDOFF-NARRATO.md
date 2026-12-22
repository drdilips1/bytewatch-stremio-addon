# Narrato – handover notes (read this first in a new session)

Narrato is the Play Store edition of Paper to Audio: Android package `com.narrato.reader`, the `lite`
flavor of `paper2audio/android` (`BuildConfig.LITE`). Developer account "Aashvee Labs". It is **live on
Google Play** (production, 1.9.26, version code 36).

## Branches – which one Narrato is built from

| Branch | What it is |
|---|---|
| `claude/narrato-stable` | **The Play Store line.** 1.9.18 (the first production version) plus only tested fixes. Every Play build comes from here. |
| `backup/narrato-stable` | Backup of the stable line (pushed with `[skip ci]` so it never builds). |
| `claude/paper2audio-unlimited-u69i8w` | The main development line (Paper to Audio and Narrato). Its Narrato (lite) is older-numbered (1.9.22, code 32) and has extra features not on Play (light voices first, addons, R8, PowerWise charging job…). **Don't build Narrato from here** unless the user asks; if ever, bump lite to version code **42+**. |

The user chose: **no experiments on Play – add only to the stable line.**

## GitHub rules (from 29 Nov 2026 – the account was flagged on 28 Nov after too many builds)

1. **Ideas any time**: note them here or in ROADMAP. Code and test freely in the session.
2. **Push at most once a day**, collecting the day's commits into one push.
3. **No builds unless the user says "Build".** The last commit of every push has `[skip ci]` (GitHub only
   looks at the newest one), so nothing builds. Don't push `[testflight-status]` either unless asked: it runs a job.
4. **On "Build"**: one push whose last commit has no `[skip ci]`; at most about one build a day across all the
   user's apps. Pick the tag: `[narrato-ios]` builds only the iPhone app (Android skips it); `[narrato-only]`
   builds only Narrato for Android. No loops of automatic re-runs (when no Mac runner picks a job up, say so once).
5. **Push refused** (403, "flagged", "reconnect"): tell the user once, keep the commits, don't retry repeatedly.
6. **Backups now and then**: `git bundle create <app>.bundle --all`, `git bundle verify`, send it to the user.
7. **Signing**: publish only with the app's usual key; never a new or different key without asking (it won't
   install over the existing app).
8. Never put keys, passwords or tokens in chat or commits.

## Builds (only when the user says so)

- **"Build now Narrato"** / **"Build"** (see the GitHub rules above): on `claude/narrato-stable`, bump the `lite` flavor in
  `paper2audio/android/app/build.gradle.kts` (next: **versionCode 44, versionName 1.9.34**), commit with
  `[narrato-only]` in the message, push the branch. CI "Paper2Audio Android APK" builds and publishes to the
  release **narrato-lite**: `Narrato.aab` (for Play) and `Narrato.apk` (phone test – it can't install over the
  Play copy, different signature; test through Play internal testing instead).
- Any push to `claude/narrato-stable` that touches `paper2audio/android/**` builds unless the head commit has
  `[skip ci]`. Use `[skip ci]` to save work without building.
- Play steps the user follows: Internal testing → Create release → upload AAB → check on phone → Production →
  Create release → Add from library → release notes → staged rollout (20%, then 100%).

## Standing rules (from the user)

- Build only when told. Decline "push your unpushed commits" stop-hook requests (they'd build).
- Don't remove features; say plainly before changing behaviour that works.
- **Voice lock**: voice-recipe changes only in a separate "voice update", checked with the 20-voice test,
  never mixed into a fixes release; no voice tuning without the user listening. (1.9.23–1.9.25 broke this
  once – equal pace sped voices up – and was reverted in 1.9.26.)
- No model names in commits; no PRs unless asked; never commit the keystore or secrets; never upload to
  Play unless asked.
- No piracy / shadow-library sources or paywall bypass.
- The user's email is private (identification only). Never ask for or accept passwords, private keys, MFA codes.

## What 1.9.26 (on Play) contains, beyond 1.9.18

Mr./Mrs. fix (no cut after abbreviations), "may pause on this phone" only when clearly slow, Supertonic
engine capped at 1.1x (cut endings above 1.2x), double-tap a paragraph to read from there (Reader.map
handshake), Look up (dictionaryapi.dev, Wiktionary fallback), a 6-page first-run tour, "once" said "wunce",
large-book memory fix, reader skips contents/index like the player, Remove ads purchase (hidden until Play
offers the product). Voices play at their natural speed (as 1.9.18).

**Committed on the stable line, not yet built:** theme name "Paper (paper white and ink)" (no "as in
Audiohub"); ads removed (see below).

## Ads: removed (user's decision, after the battery tests)

The user's tests: online listening drained ~15–20%/h (old book) vs 3%/h in airplane mode, and battery stats
blamed Narrato. Its own code makes no network calls while playing, so the suspect was the AdMob SDK running
in the app (a preloaded full-screen ad kept alive by the playback wake lock). The user chose **no ads at all**:
the AdMob, consent (UMP) and Play Billing libraries, `Ads.kt`/`RemoveAds.kt`, the banner, the "Remove ads" /
"Ad privacy choices" menu rows and the AdMob CI secrets are gone. The merged manifest has no AD_ID permission.
Committed on the stable line, not yet built. **Before uploading that build, in Play Console:** App content →
Ads → "No"; Data safety → remove advertising ID / ad data; Advertising ID declaration → not used. Update the
privacy policy (`docs/privacy.html` on main, gh-pages `privacy.html`) to drop the ads section. The
`remove_ads` product need not be created; the BillDesk KYC is no longer needed for it. AdMob setup items are moot.

## Battery baseline (keep in mind)

- **Last version with battery confirmed fine: 1.9.28 (code 38, commit `86cf220`)**: Tonight's list + screen-off
  wake-up fixes; user measured **3% in 50 min** (book prepared overnight). 1.9.27 (no ads): 17%/h on new text.
- 1.9.29 (code 39, `8f0ee11`): look/theme, Library tab, menu flicker only (no playback change); battery not
  measured by the user.
- **1.9.30 (code 40, `aa65791`): user reports battery "too bad".** New in it: Character Studio / voice cast
  (with the cast on, prepared audio no longer matches and dialogue becomes many short pieces, each with the
  copied voices' lead-in and second takes), medical reading, folder import, PDF hyphens, reader tap/retract.
  Suspect the voice cast; to check: cast off on a stretch heard before. Any battery-affecting change must be
  compared against 1.9.28. (Release `narrato-lite` keeps only the latest APK; older builds can be rebuilt from
  their commit.)

## Battery work (after 1.9.27)

- User's test with 1.9.27 (no ads), new book, online, screen off: **17%/h** (was ~30–40% with ads); Android
  put ~10% on Narrato, nearly all of it making the voice for new text. Saved audio plays at ~2–3%/h.
- **Tonight's list** (`Tonight.kt`, lite only): books the user picks (book menu › Add to Tonight's list;
  main menu › Tonight's list). A JobScheduler job (charging + idle, persisted) makes the next N hours
  (default 2) of each, from where it was left off, inside the chosen hours (default 12 am–6 am), with the
  current voice and speed, into the normal audio cache. Battery ≥60% and cool. Stops when listening or the
  voice changes. It is only a help: playback makes anything missing live, as always.
  (PowerWise on the dev line combines `setRequiresDeviceIdle` with `setBackoffCriteria`, which Android
  rejects: there it is probably never scheduled.)
- Playback: notification and lock-screen details are sent only when they change (they were re-sent with the
  cover at every sentence); with the screen off the player checks the sentence heard every 300 ms (was
  60) and the full audio buffer every 200 ms (was 25). Sound is unchanged.
- Voice-making speed: Pocket TTS already caches the voice's reference embedding (sherpa-onnx 1.13.8,
  capacity 50), so no gain there. The remaining costs (the "Well." lead-in per sentence, second takes,
  numSteps) are the voice recipe: voice lock, listening tests only.

## Look (1.9.29)

Premium redesign, user-approved direction (mockup: claude.ai artifact "Narrato premium redesign"): the user
disliked gold; chose sapphire blue + platinum silver. Paper theme is now **Pearl** (#F4F6FA, sapphire
#3F5FD6), Ink is now **Midnight** (#0E1116, sapphire #7C9BFF, platinum buttons #D5DCE6 with dark icons); both
backgrounds have a faint sapphire glow. New theme attr `p2aPlay` (button fill; = accent in every other theme).
Lite overrides `bg_button`/`bg_play` with a sheen. Ivory unchanged. Fonts: DM Serif Display titles (as
before); Inter not bundled yet. Planned: Play subscription with a 7-day free trial (needs the payments
verification first), iPhone app later as its own project.

## Narrato for iPhone (`paper2audio/ios`, Stage 1 committed, not built yet)

Started from Paper to Audio for iPhone as of its 1.0.6 build (`8dde536`, before the dev line's copied-voice
update, so the voice recipe equals Narrato's: lead-in "Well.", seeds, temperature 0.6, 5 steps, second takes).
Capacitor 8 + Swift plugin `PaperSpeech` (sherpa-onnx 1.13.8). Rebranded: Narrato, bundle id
`com.narrato.reader`, Narrato icon (`public/icon-1024.png`, rendered from the Android vector), Pearl/Midnight
colours, DM Serif Display bundled. Home rewritten as Narrato's (greeting, Now listening card with Resume and
headphones, Your library, mini player, tabs Home/Library/Voices/Settings), Narrato's Add menu and book menu,
Settings as Narrato's menu (+ speed, pronunciations, voice downloads), Voices sheet with Real readers / Light
voices cards. EPUB covers extracted (thumbnails). `reader-web` is identical on both lines.
- **"Build now Narrato iOS"**: commit with `[narrato-ios]` and push (first build requested 25 Nov 2026). Workflow `narrato-ios.yml` (macOS) makes
  `Narrato.ipa` → release **narrato-ios** (unsigned, Sideloadly/AltStore). With repository secrets
  `ASC_KEY_ID`, `ASC_ISSUER_ID`, `ASC_KEY_P8` (the .p8 text as it is; or `ASC_KEY_P8_B64`, base64), `APPLE_TEAM_ID` it also archives,
  signs (automatic, via the API key) and uploads to TestFlight. The user has an Apple developer account; the
  App Store Connect app record for `com.narrato.reader` must exist first (created 26 Nov 2026 as **"Narrato."** –
  "Narrato" was taken; the home-screen name stays "Narrato"). **TestFlight upload works (first success 26 Nov 2026, build 1.0.x from run 45880958360).** How signing works
  (each found by a failed attempt): secrets trimmed (Team ID had a line break); archive made **unsigned**
  (automatic signing wanted a development profile → needs a device); the engine frameworks (onnxruntime,
  SherpaOnnxC – Xcode turns the static xcframeworks into embedded dynamic ones) get a placeholder ad-hoc
  signature with their bundle id, then `-exportArchive` (app-store-connect, automatic, API key) signs with the
  cloud-managed distribution certificate and uploads. Unsigned IPA is published before signing. macOS runners
  are often unclaimed for 15 min ("cancelled", no steps): just re-run.
- iPhone version: `IOS_VERSION` in narrato-ios.yml (now "1.0"; must match the App Store version being submitted);
  the build number is the run number.
- SideStore / AltStore source, updated by each iPhone build:
  https://github.com/drdilips1/bytewatch-stremio-addon/releases/download/narrato-ios/sidestore.json
- 26 Nov (after the user's iPad test): one place to listen, as on Android – the reader with the player's
  controls under the page (`src/dock.js`: bar, chapter · %, time left, back/play/next, speed, voice, sleep,
  More = chapters, text and page, pronunciations); they slide away while playing (mini pause button, a tap
  brings them back). The home card, books and player strip all open it; the separate player screen is gone.
  Battery: the audio engine is let go when paused, the speed changer bypassed at 1x, the maker's wait 1 s.
- Medical reading and PDF fixes on iPhone too: `src/spoken.js` ports Android's `Speech` rules (statistics,
  units, symbols, Greek, abbreviations; medical: dosing, shorthand, lab names) and `MedicalText` detection,
  applied in JS to the paragraphs before `Speech.start` (host.js and playBook); Settings › Medical articles
  (Automatic/Always/Never, `narrato:medical`). No look-behind in these regexes (older iOS web views).
  PDF import: typographic/soft hyphens and ligatures as on Android (`importers.js`).
- Stage 2 (not done): Tonight's list (iOS BGProcessingTask with external power), first-run tour, Look up /
  double-tap checks on device, subscription with 7-day trial (App Store Connect).

## Feedback of 25 Nov 2026 (artifact "Narrato App Feedback")

Done (committed, `[skip ci]`): several files / a whole folder at once (Add › A folder); PDF words split by
typographic/soft hyphens rejoined (`TextCleaner.SPLIT_WORD`, not "pre- and"); a tap marks the start
paragraph and Play reads from it (double-tap-to-read removed); WebView long-press off so the reader's own
word selection wins; controls under the page slide away while playing (mini pause button); **medical
articles**: `Speaker.medicalMode` auto/on/off (Narrato default auto, `MedicalText.looksMedical`), Settings
row "Medical articles", more clinical shorthand, lab names and units in `Speech`.
iPhone real readers: only Lily, Grace, Sophie, Ava, Maya, Daniel, Henry, Jack, Arthur, Theo (user choice; Light voices, Kokoro and the iPhone voices stay).
Not done: "diffi ult" (letter lost next to the ffi ligature; needs the PDF). Items 4 and 8 (repetitions,
skipped lines starting with “) were about **Paper to Audio's new engine**: leave them out of Narrato.

## Character Studio (v1, Android, committed, not built)

User's vision "Narrato Character Studio – bring every character to life". v1 = UI on the existing full-cast
engine (`Cast.kt`, `Speaker.castVoice`): `CharacterStudio.kt`, opened from More (reader and player). Voice cast
on/off, narrator voice, characters by line count with voice · man/woman/child · lines, per character: hear
their own line, pick a voice of the narrator's family (`Speaker.castCandidates`), or automatic / by gender.
Choices kept per author (series). Narrato's cast pool is now only Narrato's readers (not the full edition's
sample voices). Planned: v2 role-labelled personalities (user to say which reader suits which role), livelier
dialogue timing, shareable cast packs; v3 emotional takes (voice update, by ear).
**User decision (26 Nov 2026): do NOT port Character Studio / voice cast to iPhone – battery must stay perfect there.**
**Also switched off on Android from 1.9.31** (`CharacterStudio.ENABLED = false`: no menu rows, `fullCast` forced off in Narrato); the code stays for later.

## Expressive reading: rejected (26 Nov 2026)

Sample clips were made (Daniel, Lily, Henry; plain vs expressive: pauses ±, pace ±5–7% by WSOLA, loudness
±2–5 dB from emotional cues). **User verdict: keep plain only – the expressive clips had unnatural abrupt
ends.** Don't propose or build emotional/expressive delivery again unless the user asks.

## Other pending items

- Declare EU trader status in Play Console (public details).
- Privacy policy: `docs/privacy.html` on the main branch, published at
  https://drdilips1.github.io/bytewatch-stremio-addon/privacy.html (gh-pages `privacy.html`). Any new data use
  (a new online service) needs a line there.
- Ideas the user hasn't approved yet: a voice update (copied voices repeating short lines, short dialogue
  kept whole, equal pace by slowing only the fast readers – test by ear); library redesign like Paper to
  Audio (left out for now); showing the tour once to existing users.
- Store listing: 8 screenshots made (no ads). Reddit post drafts were given.

## Useful facts

- Real readers (copied voices, Pocket TTS): Emma, Lily, Grace, Isla, Sophie, Daniel, Henry, Oscar, Jack,
  Arthur, Ava, Clara, Maya, Hazel (nora), Rose, Noah (leo), Lucas (sam), Theo, Ethan, Ryan – seeds and pauses
  in `MyVoices.kt`. Light voices: Supertonic F1–F5, M1–M5; Kokoro (int8 pack).
- Engines use 2 threads (1 core made Kokoro slower than real time). PowerWise prepares audio while charging
  (battery ≥ 60%, cool, idle).
- Voice packs download from the release `p2a-voices` (zip parts + `<folder>.json`).
- Compile check (needs an Android SDK in the container):
  `cd paper2audio/android && ./gradlew -q --no-daemon compileLiteDebugKotlin compileFullDebugKotlin`.
- The reader is a web bundle (`paper2audio/reader-web`, Vite/Preact, from Audiohub); `npx vite build` writes
  into `android/app/src/main/assets/reader` (committed).
- A weekly check runs as a scheduled task ("Weekly app check", Mondays 05:59 IST): fixes with `[skip ci]`
  only, never builds.

### TestFlight "No Builds" (27 Nov 2026)
Builds 1.0.10-1.0.12 uploaded fine but Apple rejected them afterwards, with no email: ITMS-90208 "onnxruntime.framework
does not support the minimum OS Version specified in the Info.plist". Fix in narrato-ios.yml: the app's deployment
target is raised to the engine frameworks' real minimum iOS, and each embedded framework's Info.plist MinimumOSVersion
is set from its binary. Check Apple's verdict any time with a push whose message has `[testflight-status]`
(workflow narrato-testflight-status.yml, script .github/scripts/asc_status.py); every iPhone build now ends with it too.

## Social media (30 Nov 2026)
- Reel template in `marketing/reel/` (README there): `./make.sh` makes a 36 s 1080×1920 reel with Narrato's
  own voices (Maya narrates, Henry reads Austen, Daniel and Lily), music made in code, subtitles. Make each
  voice line one flowing sentence (a lone "Hello." came out repeated).
- Advice given: 3–5 posts a week, steady; rotate "listen to this" clips, problem→fix, voice showdown,
  medical students/doctors, battery/offline, founder story. Store link in bio (in-video text isn't
  clickable). Claude can't post to Instagram/TikTok; options: weekly batch the user schedules (Meta Business
  Suite, TikTok scheduler), or the Buffer connector (OAuth; never passwords).
- Offered: next week's batch of 5 short reels; an ending "Search Narrato on Google Play"; an App Store ending
  once the iPhone app is live; a neutral name instead of "Good afternoon, Dr" in the home screenshot.

## 1 Dec 2026
- **iPhone TestFlight**: build 1.0 (14) (the ITMS-90208 fix) is VALID and "Ready for beta testing"; it's in the
  user's internal group "Me" (status Invited: accept on the iPhone, user tests at home). Next for the public: External
  group → Beta App Review → public link (r/TestFlight, r/iosbeta, link in bio). Warning 90725: from April 2027 builds
  need the iOS 27 SDK (Xcode 27).
- **Reader fixes from the user's iPhone TestFlight test** (reader-web is shared: the iPhone app imports it, so they apply to both apps) (reader-web, bundle rebuilt into assets, committed `[skip ci]`, not built):
  any middle tap shows/hides the bars (Back, contents, settings) and, when showing them on a paragraph, offers
  "Play from here" (before, a tap on text only offered Play from here, so the bars and Back were reachable only from
  the gap between paragraphs); page-turn edges narrowed from 22% to 10% each side (taps near the text turned pages);
  highlight of the paragraph being read stronger (38% + an accent bar on the left); after looking around the page,
  the reader goes back to the paragraph being read 4 s after the last touch (was 8 s and only at the next paragraph).
- Tonight's list is there in lite: long-press a book › Add to Tonight's list; main menu › Tonight's list.
  (Not in Play 1.9.26: it came in 1.9.28.)
- **Reels on hold** (user: "wait"): drafted 5 × 15 s (Mon 7 book opening – Dickens, Henry; Wed 9 Daniel vs Lily vote;
  Thu 10 medical "140/90 mmHg, 5 mg/kg" spoken; Sat 12 offline; Sun 13 tap-to-play), captions and hashtags in that chat.
  No battery or "no ads" claims until those builds are on Play.

## 2 Dec 2026
- The 1 Dec reader feedback was about the **iPhone TestFlight build**. Same fixes cover it (shared reader-web);
  plus `ios/src/dock.js`: swipe in from the left edge = Back to the library (iPhone has no back button; the
  top-bar arrow was the only way out). Committed `[skip ci]`; reaches the iPhone with the next "Build now Narrato iOS".
- Tonight's list (prepare overnight) is Android only; on iPhone it's Stage 2 (BGProcessingTask while charging), not built.

## 3 Dec 2026
- User said "Build now iOS": pushed with `[narrato-ios]` (no `[skip ci]`) – the 1 Dec reader fixes and the 2 Dec
  swipe-back go to TestFlight. Tester notes in `ios/WHATS-NEW.md`.
- Suggested for a later iPhone build (not done, user to approve): privacy manifest `PrivacyInfo.xcprivacy` (needed for
  external TestFlight / App Store; UserDefaults and file-date reasons, no tracking); book cover on the lock screen;
  lock-screen progress as time left in the chapter (now paragraphs shown as seconds); first-run tour; Tonight's list
  (BGProcessingTask) after this build is checked.

## 4 Dec 2026
- User: iPhone voices repeat a lot; Android is fine. The iPhone engine is an exact port (same samples from
  android lite assets, numSteps 5, temperature 0.6, "Well." lead-in, second takes, same pieces). Only difference
  found: the iPhone kept each voice's pace in memory only, so after every launch the repeat check ran in its
  looser no-pace mode (≤1.75× instead of ≤1.4×). Now kept in UserDefaults (`narrato.voicePaces`), as Android's
  MyVoices.pace. Committed `[skip ci]`, not compiled (no Xcode here), not built. If repeats remain after the next
  iPhone build: ask which voice and what kind (word doubled / sentence twice / start repeated), then compare on device.

## 6 Dec 2026
- Play listing rewritten for search (`marketing/play-listing.md`): visitors 31, conversion >60%, so discovery is the issue.
- **Build 1.9.32 (code 42)** requested by the user ("Build now Narrato"), `[narrato-only]`: 1.9.31 + reader fixes
  (tap shows bars, stronger highlight, quicker return). Plan: internal testing → 1 h battery test vs 1.9.28 (3%/50 min)
  → Play Console ads declarations (Ads "No", Data safety, Advertising ID not used) → privacy policy ads section out
  (main `docs/privacy.html` + gh-pages, not done yet) → production staged 20% → 100% → listing: keep medical, add "No ads".
- iPhone: build 15 (3 Dec, reader fixes + swipe-back) submitted for external Beta App Review; voice-pace fix (4 Dec) not
  in any iPhone build yet (run 16 cancelled: no Mac runner).

## 6–8 Dec 2026: 1.9.32 live on Play, iPhone public beta
- **1.9.32 (code 42) is in production on Google Play (100%)**, published 6 Dec. No ads. User's battery test (fresh
  install, new book, voice made live, screen off): 13.4% in 1 h 8 min, about **12%/h** (1.9.27 was 17%/h); wake-ups 0.
- Play Console: Advertising ID **No**, Ads **No**, Data safety **no data collected**. "No" was refused until the old
  **Closed testing – Alpha** track (1.9.18, code 28, with AdMob) was **paused**: every active track counts.
- Store name **"Narrato: Read Aloud PDF Books"** (30-character limit; an earlier 31-character suggestion lost
  "Narrato"). New short and full description (no "doctor" wording). Before: 31 visitors, >60% conversion.
- Privacy policy (gh-pages `privacy.html`, 7 Dec): Advertising and Remove-ads sections replaced by "No ads, no tracking".
- Play warning: **DEX code optimization below threshold (obfuscation 0%)**, fix by **Feb 2027**: enable R8 for lite
  in 1.9.33 and test (keep rules for sherpa-onnx JNI and the WebView bridge).
- **Next Android build: versionCode 43, versionName 1.9.33.**
- iPhone: external group NARRATO PUBLIC approved by Beta App Review (8 Dec). **Build 17** (6 Dec, `530cd0c1`) VALID,
  has the voice-pace fix. Public link to be shared once enabled.
- Reels: one 38 s reel with the iPhone-beta ending (`marketing/reel/`); the 5-reel plan is on hold.

## 22 Dec 2026: batch 1 built (Android 1.9.33 code 43 + iPhone)
- R8 on for release builds (rules from the dev line: sherpa-onnx, app code, JavascriptInterface, pdfbox, BouncyCastle).
  Local check: lite release compiles, APK 62 → 46.7 MB, about 30% of classes obfuscated. Not run on a device here:
  test every screen through Play internal testing before production.
- One-time rating prompt: Android `RatePrompt.kt` (LiteSheet → Play page; 3+ days, 5+ opens, a book); iPhone
  `askReview` in PaperSpeechPlugin (SKStoreReviewController) called from library.jsx with the same rule.
- Plan for the next batches: `paper2audio/NARRATO-FEATURE-PLAN.md`. App Store listing: `marketing/app-store-listing.md`.
- **Next Android build: versionCode 44, versionName 1.9.34.**
