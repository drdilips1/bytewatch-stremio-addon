# Development status

_Last updated: v1.8.2 (hold-to-seek, sync by ear, subtitle weight, box colour and line spacing)._

## Build status
- `assembleRelease`: passes (JDK 21 locally, JDK 17 in CI)
- Unit and screen-render tests: 228, all passing (`recordRoborazziDebug`)
- Not yet tested on a physical device by the developer: the build sandbox has no emulator.

## Implemented (working, not placeholders)
- **Design system**: Obsidian Cinema tokens (three themes plus Auto, six accents), typography scale, spacing, shapes, adaptive phone/tablet spacing, components (Artwork with graceful fallback, PosterCard, BackdropCard, PosterRow, Pill, Segmented, EmptyState, ErrorState, Shimmer, SettingsCard)
- **Edge-to-edge** done properly: artwork goes under the status bar; text and controls respect system bar insets; status-bar icon colour follows the theme and screen
- **Bottom navigation**: Home, Discover, Watch, Library, Settings, with state kept per tab
- **Home**: auto-advancing cinematic hero (logo artwork, meta, Details, Watchlist), Tonight's Pick (rotates daily from top-rated titles), Your Watchlist, Trending Movies, Trending Series, New This Year, All-Time Greats; loading skeletons and an offline error state with retry
- **Discover**: debounced search (movies and series), Movies/Series switch, Mood Cinema (6 moods mapped to genre blends), Popular / Top Rated / New, genres, decades. Every entry opens a paginated grid.
- **Details**: backdrop, logo, meta, overview, genres (tap to browse), director, writers and cast, trailer (opens YouTube), watchlist and favourite toggles, seasons and episodes with thumbnails and air dates
- **Library**: Watchlist and Favourites with All/Movies/Series filters, stored in Room
- **Settings**: theme (Obsidian/Midnight/Lumière/Auto, shown as preview tiles) and accent, persisted with DataStore; metadata provider info; privacy statement; clear library (with confirmation); about; a read-only "Coming next" list
- **Metadata**: Cinemeta behind the `MetadataProvider` interface, with lenient parsing and HTTP caching

## Product rules (from the user)
- **Fast**: instant app, instant Play. **Beautiful UI**. **Good on battery.** Every change is checked against these three.

## v1.8.2: player items 1–3 from the player spec review
- **Hold to seek**: hold the back or forward button and the target runs, faster the longer it's held (2, then 6, then 18 seek steps a second; `HoldSeek`). The indicator shows the jump and where you'll land, the controls stay up, and the player seeks **once, on release** (one network request), and the jump goes into the Time Machine. A quick press still seeks one step. Holding the screen is still 2× speed.
- **Sync by ear** (Subtitles → Timing): tap "Dialogue starts" when a line is spoken and "Subtitle appears" when its text shows, in either order; the subtitles move by the difference (`SyncByEar`) and it's kept for this video (the choice below can widen it to the series). Taps over 30 s apart are rejected as not the same line.
- **Subtitle style**: Weight (Bold, the old look, or Regular), Box colour (Black, Charcoal, Navy, Plum; with the Box edge) and Line spacing (Normal, Relaxed, Wide), in the player's Style page and Settings → Subtitles, with a two-line preview.
  - Media3's subtitle view has no line-spacing setting, so `SubtitleLook` restyles each line as the player hands it over (`LookTextOutput` around the text output): it removes the file's own colours, fonts and window colour (as before, the user's choice wins; ruby and other language features stay) and adds the spacing. The second screen gets the same lines.
- Not tested on a device: hold timing on a real touch screen, and line spacing over real subtitle files (tested in Robolectric: tick speeds, sync maths, span removal and spacing).

## v1.8.1: fixes from use on a phone
- **Double-tap to seek**: works whether or not the controls are showing (taps on buttons and the timeline still go to them; anywhere else a tap hides the controls). After a double-tap, every further tap on either side within 0.8 s seeks again at once (10 → 20 → 30 s), so taps no longer have to come in pairs and no stray tap pops the controls up. The double-tap window is 350 ms. Logic in `TapTracker` (pure, tested); hit-testing in `GestureLayer.onControl`.
- **Age rating at the start**: appears once the first picture is actually on screen and the video is playing (not on "ready", which could be while the screen was still black). If the controls cover it, it comes back for the time it had left (at least 1.5 s) once they hide (`AgeSchedule`). If the player started without a rating (Watch tab, Continue watching, handoff) and none was remembered, it asks TMDB once in the background (needs a TMDB key) and remembers it.
- **Warnings**: when the chosen board (India, then US, then UK) lists no reasons on TMDB, as US TV ratings usually don't, the content warnings another country gives for the same title are shown. If no country lists any, only the rating shows; nothing is made up.
- **Episode files**: every episode row has a list button that opens the full file list for that episode (sizes, same TorBox/Real-Debrid order and limits). Tapping the row still plays at once; long-press still marks watched.
- **Details top bar**: past the artwork a solid bar with the back button and the title appears, so the page no longer runs under the clock and the floating back button.
- **Rating badges**: shrink together just enough to fit one line (down to 72%); only beyond that does the row scroll.
- **Home carousel**: 7 titles, a different set every day and a new order every time the app opens, from the top 30 popular films, this year's new releases and the top 15 series (2 series per day). With a TMDB key, TMDB's trending-this-week lists come first (their IMDb ids are looked up so streams, logos and pages work). Films you've finished are left out. `HeroPicker` is pure and tested.
- **Colours**: deeper backgrounds, crisper text, brighter secondary text and a richer gold accent in Obsidian (Midnight and Lumière lifted the same way); the artwork glow behind pages is lighter (0.34 → 0.20) so pages stay clean instead of hazy. The player's gold matches.

## v1.8.0: Phases 16–19, TV, Cast, Connect and sync
Details and limits per device are in DEVICE_COMPATIBILITY.md.
- **Phase 16, Android TV / Google TV / Fire TV:**
  - TV launcher entry and banner; a touchscreen is no longer required.
  - D-pad focus outline and lift on every poster and card (touch never shows it).
  - Remote keys in the player: centre plays or pauses, left and right skip by the seek step, up and down show the controls.
  - Not done: a separate 10-foot design. TVs use the tablet layout (side rail).
- **Phase 17, Chromecast:**
  - Media3 CastPlayer with Google's Default Media Receiver; no receiver app and no account.
  - Player → Tools → Cast picks a device (searches only while open). The player then closes, and Cinemora shows a mini bar above the tabs and full controls (seek, skip, play/pause, stop).
  - Progress is saved every 15 s, so Continue Watching is right afterwards.
  - Only links that need no login header can be cast, and the player explains why when one can't. Subtitles aren't sent.
- **Phase 18, Cinemora Connect (phone as remote, Screen Handoff):**
  - Pairing with a 6-digit code over a P-256 key exchange with commitment. AES-256-GCM sessions, local network only, listening only while the app is open with Connect on. Pairing keys are Keystore-encrypted.
  - Devices are found with Android's network service discovery (`_cinemora._tcp`), only while a Connect page is open.
  - Remote: title, position, play/pause, skip, ±10 min, stop.
  - Handoff: the receiving device saves the position as its own, finds its own stream through one-tap Play, and resumes there. A 4-second card lets you say "Not now". Links and logins never travel.
- **Phase 19, Continuity sync:**
  - Paired devices merge library and watch history (newest change wins) after pairing, on "Sync now", and when the app opens (12-second look, at most every 15 minutes).
  - Optional encrypted sync file in your own WebDAV/Nextcloud folder: PBKDF2-SHA256 (210,000 rounds), AES-256-GCM. ETag checks stop two devices overwriting each other.
  - Change: taking a title off both Watchlist and Favourites now keeps a hidden record with its time (instead of deleting it), so the removal reaches other devices.
- **Tests:** the crypto (same code and keys on both sides, tamper and replay rejected), full pairing and sessions over a real local socket, a wrong code ending the attempt, a key that doesn't match its commitment, local-address checks, sync merging and removals, the sync file against a test WebDAV server (create, merge, ETag, wrong passphrase or password), Cast eligibility, TV keys, and screen renders (TV home, Cast controls, Connect, code entry, remote, handoff card).

**Not yet tested on devices:** all of 1.8.0. Specifically: a real TV and its remote; a real Chromecast; two phones or a phone and a TV pairing over Wi-Fi (network service discovery doesn't run in tests: the pairing itself was tested over a local socket); Nextcloud/WebDAV servers other than the test server.

## v1.7.1: layout, people and age ratings
From the user's screenshot feedback.
- **Home hero, centred:** logo, meta, buttons and dots sit in the middle (max 560 dp wide on tablets).
- **Title pages, centred:** on phones, the logo, meta, age rating, score badges and buttons are centred. Tablets keep the side-by-side split from 1.7.0.
  - Score badges stay on one row, as asked in 0.11.1. When they don't fit, the row scrolls with faded edges instead of clipping.
  - The Watch button's padding is a little smaller, so "Watch now" fits next to four round buttons.
- **Settings, collapsible:** each section is a card with a title, a one-line summary and a chevron. All start closed, and Cinemora remembers which ones you opened. About is now a footer.
- **TorBox / WebDAV, hiding audiobook and ebook folders:** after a folder list loads, each sub-folder is checked in the background, 4 at a time:
  - a folder is hidden only when it holds no video, looking one level in, plus one more level in up to 3 sub-folders (so a series with season folders stays);
  - folders with more than 3 sub-folders, and any folder that can't be checked, are kept rather than guessed;
  - answers are cached while the app runs.
- **Watch tab, covers:** Continue Watching and Recently Played are now normal poster covers, 3 or more per row depending on width, with the progress bar on the cover. Videos with no artwork get a title card. Long-press a cover for Play or "Remove from Watch".
- **Discover, Year dropdown:** a fourth pill, "Year", offers Best of 2026, 2025 … 2000, then decades from the 2010s back to the 1950s. The four pills share the row.
  - With a TMDB key, it's TMDB's discover sorted by rating, counting only titles with at least 200 votes (100 for series) and released in that year or decade. It can be narrowed by genre.
  - Without a key, it uses Cinemeta's year lists kept to titles rated 7.0 or higher. That's popularity order, not strictly "best".
  - Picking a catalog clears the year.
- **Actor and director pages, redesigned and symmetrical:**
  - centred round photo, name, job, then age (or born, died and age at death) and birthplace;
  - a facts strip: films, series, years active and the department they're known for;
  - biography: 4 lines, "Read more" expands it;
  - "Known for": their 12 most popular titles;
  - full filmography, newest first (unreleased titles first, marked "Soon"), with year, small cover, role and a Series tag, in tabs by department (Acting, Directing, Writing …);
  - "1 titles" is now "1 title".
- **Fixed: a person page showed only some of the films** (Amjad Khan showed 7). The old code dropped every credit with fewer than 20 TMDB votes, which removes most older Indian films. Now everything is kept except talk shows, news, reality TV, award ceremonies and "Himself/Herself/Host/Guest" appearances (voice roles are kept). Duplicate credits for one title are merged, with roles joined.
- **Age ratings on title pages (needs a TMDB key):** the official certificate as an outlined badge, India first, then the US, then the UK, with the board's reasons where TMDB has them (for example "UA 16+ · Violence · Strong language").
  - **Limit, stated honestly:** IMDb's Parents Guide style ratings (sex, violence, profanity, drugs, each with a severity) aren't available. IMDb has no API for them and scraping is not allowed (product rule). TMDB carries only the certificate and, for some countries, short reasons, so most titles show the certificate alone.
- **Age rating as a video starts:** the certificate and reasons appear in the top-left corner for 6 s, fading in and out, like the streaming services.
  - It shows for plays from a title page, including episodes, and again when resuming that title later: the rating is remembered per title.
  - Not shown for local files, links, server videos, or titles with no certificate. Plays started from the Home hero have a rating only if the title was played from its page before.
  - If the controls are showing, it waits until they hide. It also shows in Immersive mode, and is hidden in picture-in-picture.

**Not yet tested on a device:** all of 1.7.1. Screen renders and unit tests cover the layouts, the rating parsing, the person filter, the Year lists and the WebDAV folder check (against a test server, not TorBox itself).

## v1.7.0: Phase 15, Android foundation
First phase of the device plan (see DEVICE_COMPATIBILITY.md).
- **Media session (new).** The player had none, so Bluetooth/earbud buttons, lock-screen and notification controls and watches had nothing to talk to. A small `PlaybackService` (Media3 `MediaSessionService`) now exposes the open player:
  - controls in the notification shade and on the lock screen, with the show and episode as title and subtitle (no artwork: the player isn't given the poster);
  - Bluetooth, earbud and wired-headset buttons;
  - Wear OS / Galaxy Watch media controls, which mirror the phone's media notification (no watch app);
  - Next/Previous skip forward/back by the seek step (video has no tracks);
  - **Play is ignored while the player isn't on screen** (or in PiP). The video still pauses when the screen locks, as before, and a watch or earbud press can't start it playing as sound only behind a locked phone. Pause always works;
  - the service exists only while the player is open and is stopped before the player is released. Android doesn't require the notification permission for media sessions.
- **Headphones.** Unplugging already paused (Media3). New: if the same pause is followed by headphones coming back within 10 minutes, the player is still on screen and nothing was pressed in between, playback carries on after 0.7 s (time for Bluetooth to take the route). Setting: Settings → Player → "Resume when headphones reconnect" (on).
- **Second screen (USB-C / HDMI).** Android mirrors the phone by default. Now, when a presentation screen is connected, a pill offers "Play on <screen> ›" for 10 s, and Tools → Second screen switches either way. The video (and subtitles, in your style) goes full screen there through Android's Presentation API; the phone shows "Playing on <screen>" with all the controls. If the screen is unplugged, the picture comes back to the phone. PiP is skipped while playing on the screen; Frame Explorer captures from the screen. Setting: "Offer a connected screen" (on). The video still pauses if you leave the app, as before.
- **Tablets.** Screens 720 dp and wider use a side rail instead of the bottom bar. On title pages 760 dp and wider, the cast and crew sit beside the story and buttons. Grids already adapt to width (since 0.8).
- **This device (Settings).** Name and kind (phone/tablet/TV), the screen's HDR formats, video formats with a hardware decoder, PiP and connected screen, as Android reports them. Read in the background when Settings opens.
- **Groundwork, not a feature yet:** `core/connect/PlaybackSession` (what's playing: content id, position, speed, audio/subtitle language, device, time) with encoding and the ownership rule for later handoff and sync. It has no URL, header or login field by design. Nothing sends it yet; Phases 18–19 will. A random device id is created for the same purpose.

**Not yet tested on a device:** all of Phase 15. In particular the notification and lock-screen controls on Samsung One UI, Galaxy Watch and Wear OS controls, real Bluetooth reconnects, and USB-C/HDMI output (which needs a phone with DisplayPort over USB-C, such as Galaxy S-series with DeX).

## v1.6.0: Phases 13 and 14
**Phase 14: speed and battery**
- **Fixed: the screen never slept while a video was paused.** "Keep screen on" was set when playback started and only the sleep timer ever cleared it. Now the screen stays on only while a video is playing or buffering; paused, it follows the phone's normal timeout.
- **Fewer wake-ups while playing:**
  - **Saving your place:** every 15 s while playing (was every 5 s, even when paused), and once on every pause.
  - **The skip/next check:** sleeps until the next marked part or the end-of-episode point (up to 30 s; every second only while a pill shows). It doesn't run while paused or when nothing could show.
  - **A-B repeat:** wakes exactly when B is due (was 10 times a second), and only while playing.
  - **Sleep timer:** wakes just before the fade while the controls are hidden (was every second).
  - **The remaining-time label:** updates only while playing.
- **Faster launch:**
  - **Secrets:** the Keystore key handle is looked up once and decrypted secrets are cached in memory (storage stays Keystore-encrypted). Before, every secret read was a Keystore round trip, and artwork requests read secrets for each image whenever a server was connected.
  - **Lazy start-up:** almost everything in the app container is now created on first use. Launch builds only the HTTP client and settings, and the user's servers are opened on a background thread.
  - **Startup profile:** a hand-written profile (`baseline-prof.txt`) covers launch, Home, title pages, one-tap Play and the player; about 2,400 entries survive into the APK. It wasn't recorded with Macrobenchmark, because there's no device here.
- **Quicker first frame:** playback starts after 1 s is buffered (Media3's default; was 2 s). After a stall it still waits for 4 s. The resume position is read from the database alongside the settings instead of after them.

**Phase 13: network folders and servers**
- **Resume from your server:** for Jellyfin, Emby and Plex videos, the player asks the server where you stopped (Jellyfin and Emby `UserData`, Plex `viewOffset`), at the same time as its own database read. It waits 0.8 s at most, then uses whichever place is more recent, so a film started on the TV continues on the phone. The opening note says "(from Jellyfin)" and so on. This also works when resuming from Cinemora's own history.
- **SMB share list:** "Find shared folders" lists the computer's ordinary shares with the login entered (hidden, admin and printer shares are left out). Tap one to choose it, or still type the name. This uses rapid7 `dcerpc` (SRVSVC). That library uses `java.rmi`, which Android lacks, for malformed replies, so listing catches that and shows a friendly message.
- **Several SMB shares and WebDAV folders:**
  - **Adding and removing:** "Add another folder" adds a location; "Remove …" removes one.
  - **Browsing:** with two or more, the top level lists them; with one, it opens straight into it as before.
  - **Logins:** all logins are kept in one encrypted list per kind. Files find their login by address (WebDAV) or by computer and share (SMB), so history keeps working after changes.
  - **Upgrading:** a folder saved by 1.5 moves into the list automatically. A crash in this migration was caught by the new tests and fixed before release.

**Not tested on a device, said plainly**:
- **Not measured:** the real launch time and time-to-first-frame gains (no device here).
- **Not tried against real servers:** share listing on real Windows, Samba and NAS machines; server resume against real Jellyfin, Emby and Plex servers; the screen sleeping after a pause.

## v1.5.0: Phase 12, expert tools
- **Expert mode** (Settings → Player, or Tools → Controls): Power mode's buttons plus **Info**.
- **Playback info** (Tools → Expert, or Info in Expert mode). Updates every second while open:
  - video: resolution, codec, HDR type, frame rate, bitrate, decoder name with hardware or software, and dropped frames;
  - audio: format, channels, sample rate, whether Cinemora mixes it to stereo, and the decoder;
  - stream: where it comes from (only the server's name, never the link's path or query, which can hold keys), how many seconds are buffered, and the network estimate.
- **Stats on screen**: a small live box in the top corner, switched on from Playback info. It updates once a second, and only while it's on.
- **Colour** (Tools → Colour): brightness, contrast and saturation (−50 to +50).
  - **Off by default.** The GPU effect pipeline (Media3 effect) only runs while colour is on and changed from neutral.
  - Switching it on or off restarts the picture for a moment. Slider changes apply live.
  - Not offered for HDR10, HLG or Dolby Vision, because the pipeline would flatten them to SDR. If an HDR stream starts with colour on, colour is dropped automatically.
  - The setting is kept for every video.
- **Frame Explorer** (replaces Frame by frame):
  - exact time with milliseconds, frame number, and steps of −10, −1, +1 and +10 frames;
  - a strip of five server timeline pictures (Jellyfin/Plex) around the moment, which you can tap to jump;
  - **Save frame** to Pictures/Cinemora (Android 10 and newer, through MediaStore, no storage permission) and **Share frame** (through the app's own FileProvider, cache folder only).
- **Playback Time Machine** (replaces Seek history):
  - "30 s / 1 min / 5 min / 15 min ago" counted in watching time rather than timeline position, so it still works after jumps (about an hour is kept);
  - bookmarks saved per video, labelled with their chapter;
  - "Where you stopped last time";
  - the positions before your recent jumps.
- **Immersive Cinema Mode** (Settings → Player or Tools): no title bar, controls hide after 2 s instead of 3.5 s, a lighter scrim, and no opening info note. The picture already reaches into the camera cutout.
- **PiP actions**: back, play or pause, and forward buttons in the picture-in-picture window, following the seek step. "Picture-in-picture when leaving" can now be switched off in Settings (it stays on by default, as before).

**Not tested on a device, said plainly**: the colour pipeline on real GPUs (some phones may fail to start it; the player's error handling then shows the problem), frame capture with PixelCopy, MediaStore saving, PiP buttons, and decoder names and dropped-frame counts on real hardware.

## v1.4.0: Phase 11, navigation and tools
**Server markers** (Jellyfin, Emby, Plex: the user's own servers only; nothing is scraped or generated on the phone)
- Jellyfin 10.10+ media segments: Intro, Recap, Credits (Outro), Preview. Emby-style chapter markers (IntroStart, IntroEnd, CreditsStart) fill in what segments don't cover. Plex markers: intro and credits.
- The corner pill: "Skip intro / recap / preview / credits" inside a marked part. At marked credits, "Next episode" (when there is one). With no markers, "Next episode" near the end, as before.
- Chapters (Jellyfin/Emby names, Plex chapter tags): ticks on the timeline, a Chapters page in Tools, and a Chapters button in Power mode. Single-chapter files show no chapters.
- Timeline pictures while dragging the timeline: Jellyfin trickplay tile sheets (the width closest to 320, four sheets cached) and Plex BIF index files (downloaded once, the first time the timeline is dragged). Only the newest picture request is fetched. Without server pictures, the card shows the time and chapter name only. Local files and debrid streams get no pictures: making them on the phone would cost battery and data.

**Tools** (Tools panel; Power mode adds buttons)
- **Sleep timer (Dream Timer)**: Off, 15, 30, 45, 60, 90 min, or end of video. The sound fades over the last 30 s, then playback pauses, your place is saved and the screen is allowed to sleep. The time left shows in Tools and on the Power-mode button.
- **A-B repeat**: set A, set B (at least 1 s apart), loops until cleared. A pill at the top shows it; tap the pill to stop. In Power mode the A-B button cycles A → B → off, and a long press opens the page.
- **Frame by frame**: pauses, then steps −10, −1, +1 or +10 frames using the stream's frame rate (24 fps when the file doesn't say), with millisecond time shown.
- **Next-episode countdown**: **off by default** (the rule: nothing plays without the user's intent). When turned on in Settings → Player or Tools → Controls, a 10 s countdown with a "Stay" button starts at marked credits, or in the last 12 s. It then opens the next episode the same way the Next episode button does.
- **Control modes**: Simple (Subtitles, Audio, Lock, Tools), Cinema (adds Speed, Picture, PiP; the default), Power (adds Chapters, Sleep, A-B). Set in Settings → Player or Tools → Controls.

**Not done in this phase, said plainly**
- **Expert mode** moved to Phase 12, together with the diagnostics it would show.
- Untested on a device (no emulator here): marker and thumbnail endpoints against real Jellyfin, Emby and Plex servers; frame stepping on real hardware decoders (stepping back can take a moment on HEVC, which has to decode from the previous keyframe); the volume fade.

## v1.3.0: one-tap Play fixes, Cinema panel, Phase 10
**One-tap Play (the user's order)**
1. TorBox, 1080p, 10 GB or less
2. TorBox, 720p (10 GB or less)
3. Real-Debrid, 1080p, 10 GB or less, not WEB / WEB-DL / WEBRip (Real-Debrid blocks them)
4. Real-Debrid, 720p, not WEB
- Never: REMUX, over 10 GB, 4K. If nothing fits, the stream list opens with a note.
- Only a TorBox 1080p starts the moment it arrives; anything lower waits the short 2.5 s in case TorBox answers.
- Torrent streams go to TorBox first when both services are connected (the Settings choice still wins).
- TorBox's own add-on is recognised by name (it doesn't tag streams with [TB]).

**Sizes**
- The exact size from the add-on's `behaviorHints.videoSize` is read, so TorBox streams now show their size. Every stream card has a size badge; over 10 GB is shown quieter.
- Real-Debrid WEB releases carry a "Blocked on Real-Debrid" badge, and tapping one asks first.

**Player look**
- Cinema panel: the grey Android dialogs and pop-up menus in the player are replaced by a dark glass panel that slides in from the side, with pages (Tools → Sound) and a back arrow. The video stays visible and keeps playing. Error messages use it too.
- The Sources (three-line) button is gone: it closed the player.
- Subtitles move above the time bar and buttons while the controls show.
- Subtitle track choice is in the Subtitles panel again (it was lost with the old controller in 1.2.0).

**Phase 10: subtitles**
- Style: size, font (Sans, Rounded, Serif, Narrow), colour (White, Yellow, Cream, Cyan), edge (Shadow, Outline, Box, Raised, None), box darkness, height. A sample line shows on the video while styling. Also in Settings → Subtitles with a preview.
- Timing: kept for the whole series or for one file only.
- Repeat last line (Subtitle Time Machine): goes back to where the last line started; again within 4 s goes one more line back. In the Subtitles panel and Cinema Tools, or hold the Subtitles button.
- Online results: subtitles made for the same release as the playing file (group, source, resolution) come first and are marked "same release".

**Phase 10: sound** (Settings → Sound, and Sound in the player)
- Dialogue Focus, Night mode, surround-to-stereo with the centre channel kept at full level, and a soft limiter: Cinemora's own audio processor, in software, the same on every phone.
- Equaliser presets (Flat, Movie, Music, Voice), Bass and Loudness boost (up to +10 dB) through Android's audio effects. A phone that doesn't offer an equaliser says so in the Sound page.
- Skip silence.
- Remember tracks: each series keeps its audio language and subtitle choice (on by default).
- Not included: audio delay (lip-sync). Media3 has no reliable way to shift audio alone; it stays out rather than half-work.

**Not yet tested on a device**: all of the above. Tested in Robolectric/JVM: the picking order with TorBox and Real-Debrid streams, the 10 GB and REMUX rules, Real-Debrid WEB blocking, `videoSize` parsing and size badges, downmix and Dialogue Focus levels, night-mode compression and the limiter, equaliser curves, track memory, subtitle release matching, and the panel's look. Not covered: the effects on a real phone's audio, subtitle styling over real video.

## v1.2.0: Phase 9, player everyday control
**Cinema Mode layout**
- Top: title, episode line, and the stream line, which now includes HDR/HLG ("1080p · WEB-DL · TorBox · playing 4K HDR HEVC 18 Mbps"). Sources stays at the top right.
- Middle: back and forward buttons (by the seek step) around play/pause.
- Bottom: elapsed time, timeline, remaining time (tap it to show the total), then one row: Speed, Subtitles, Audio, Fit, PiP, Lock, Tools.
- PiP only shows on phones that support it. Fit cycles Fit → Fill → Zoom → Stretch; long-press it for every mode.
- The timeline and times refresh only while the controls are showing, to save battery.

**Gestures** (each can be switched off in Settings → Player; tap and double-tap always work)
- Swipe sideways to seek: a full-width swipe is 90 seconds. The indicator shows the jump and where you'll land, and the seek happens on release (one network request, not dozens).
- Hold for 2×. Speed goes back when you lift your finger.
- Pinch to zoom (100–400%) and drag with two fingers to frame the picture. Pinching back to normal returns to Fit.
- Two-finger tap pauses and plays. Three-finger tap turns subtitles on or off (it picks your language when none is chosen).
- Brightness and volume swipes as before. Edge swipes are left to the system.

**Speed**
- Presets from 0.5× to 2×, a fine slider and −/+ in 0.05× steps (0.25× to 3×). Media3 keeps the pitch natural.
- Remembered per series or film; with Settings → Player → Remember speed off, every episode starts at 1×.

**Seeking**
- Seek step of 5, 10, 15 or 30 s for double-tap and the buttons.
- Seek history: jumps of 15 s or more (swipe, double-taps that add up, timeline drags, skip intro) are listed in Cinema Tools → Seek history, newest first, so you can go back.

**Picture modes**
- Fit, Fill, Zoom, Stretch, 16:9, 4:3, Original size (one video pixel per screen pixel) and Custom (pinch).
- The chosen mode is remembered for the next video. Custom framing belongs to one video, so the next one starts at Fit.

**Reliability**
- A dropped connection, a timeout, HTTP 429 or 5xx retries by itself after 2, 4, 8, 16 and 30 s, and straight away when the phone's network comes back. After five tries it asks.
- An expired link (HTTP 403, 404 or 410, typical of debrid links after a long pause) goes back to the same source for a fresh link and resumes at the same second. If the fresh link fails again within 2 minutes, the source list opens instead of looping.
- Errors are worded by cause: connection, expired link, sign-in needed, damaged or unsupported file, a format this phone can't decode, sound output refused. Each dialog offers what makes sense: Try again, Software/Hardware decoder (for decoder problems), Other source or Other player, Close.

**Decoders**
- FFmpeg audio decoder (Jellyfin's Media3 build, ARM only) plays TrueHD, DTS and other sound formats the phone can't. It is used only when the phone has no decoder for the format, so normal playback is unchanged. About 1.4 MB per ARM architecture.
- Hardware or software decoder: Cinema Tools → Decoder switches at the same position; also in Settings → Player. Hardware stays the default (smooth and light on battery).

**Cinema Tools** (Tools button): speed, picture mode, seek history, decoder.

**Not yet tested on a device**: all of the above. Tested in Robolectric: gestures (swipe-seek, hold, two- and three-finger taps, switching gestures off), the controller layout inflating inside Media3's PlayerView, speed/seek/picture/error logic. Not covered by tests: pinch zoom on a real screen, FFmpeg TrueHD/DTS playback, link refresh with a real debrid account, network-return retry.

## v1.1.0: faster covers and ratings, Phase 8
**Covers**
- Covers on screen load first. Prefetching now follows the scroll and fetches only the next dozen covers, three at a time. Before, a grid queued every cover at once, and the ones on screen waited behind them.
- The Home prefetch now fetches the same sized file the cards show. Before, it fetched full-size TMDB/Amazon originals that were never reused. Prefetched images aren't decoded into memory, which saves battery.
- At most 8 downloads at once per image server (was 24), so each visible cover finishes sooner.
- Image timeouts are 8 s to connect and 10 s to read, so a stalled cover is retried quickly.
- A cover that fails keeps retrying while it's on screen (1.5 s, 3 s, 6 s, 12 s, then every 15 s). Before, it gave up after three tries and stayed blank. With a TMDB key, a cover missing on Cinemeta's image server comes from TMDB instead.

**Ratings**
- MDBList is asked at the same moment as the title details, not after them.
- Scores are kept on the device for 7 days (only the scores, never the key), so titles you've opened before show ratings instantly.

**Phase 8**
- **Trakt** (Settings → Sync & backup → Trakt):
  - You use your own free Trakt app (Client ID and Secret, stored Keystore-encrypted) and sign in with a code on trakt.tv/activate. No password is typed into Cinemora.
  - The player scrobbles start, pause and stop. Trakt marks a title watched at 80% or more.
  - Marking an episode watched or unwatched, and adding or removing a title from the watchlist, updates Trakt.
  - Trakt's watched history and watchlist are imported at sign-in, with "Import now", and when the app opens (at most every six hours).
  - The token is refreshed automatically.
  - Only titles with an IMDb id are synced.
- **Backup & restore** (Settings → Sync & backup):
  - One JSON file, saved wherever you choose, with your library, watch history and settings.
  - Never included: API keys, logins, tokens, stream addresses, or local file paths.
  - Add-on and playlist addresses are included only if you tick the box. They can contain your own keys (for example a configured debrid add-on), and the dialog says so.
  - Restoring adds to what's on the phone and never deletes. Where both have an entry, the newer copy wins.

**Not yet tested on a device**: Trakt with a real account (needs your app keys), and backup/restore through the phone's file picker.

## Player phases
Phases 1–15 are done. Proposed next (each waits for "Build"): 16 Android TV / Google TV / Fire TV, 17 Chromecast, 18 phone as remote and Screen Handoff, 19 continuity sync. See DEVICE_COMPATIBILITY.md.

These are left out on purpose for battery and network reasons: audio while scrubbing, slow-motion scrub preview, automatic scene analysis.

## v1.0.1: Settings corrections
- **"On the roadmap" removed from Settings.** It still listed Sources, More debrid services and Subtitles as "Soon", though Phases 4–6 shipped them. Trakt and Backup were never part of Phases 1–7, so the app no longer lists them; they are now Phase 8 (planned, not started).
- **Privacy text corrected.** It said "no background activity". It now says the app only contacts the add-ons, debrid services and servers you've connected, including the library sync and progress updates to your own servers.
- **Clear watch history asks first**, like Clear library.

## v1.0.0: device fixes and Phase 7 (the last phase)
**Fixes from device feedback**
- **Library sync fully in the background**: Comet's "Sync debrid account library" no longer shows as a button or a message. It runs by itself when a title's streams load, at most every 30 minutes per add-on. The list is then fetched again and swapped in only once complete, so nothing on screen jumps.
- **Play picks smooth 1080p**: one-tap Play now prefers a normal-sized 1080p file (not REMUX, at most 20 GB). The order is: smooth 1080p, then 720p, then heavy 1080p (REMUX or over 20 GB, 25–40 Mbps), then 4K, then heavy 4K. Before, the first 1080p in an add-on's list was taken even if it was a 30 GB REMUX, and 4K came before 720p. Either could stutter.
- **You can always see what's playing**: under the title in the player, a champagne line shows the chosen stream ("1080p · WEB-DL · 6.8 GB · TorBox") and what the decoder is actually getting ("playing 1080p HEVC"). It stays visible whenever the controls are showing, not just for two seconds.
- **Less stutter**: the player buffers up to 90 s ahead (default 50 s) and waits for 2 s of video before starting. Memory stays capped by the default byte limit.

**Phase 7**
- **Release build shrunk with R8**: the APK is 6.4 MB, down from 14.7 MB, and loads less code at start. Class names are kept (no obfuscation), so crash traces stay readable. Keep rules cover the libraries that use reflection (smbj, mbassador, BouncyCastle). The minified APK was checked for its activities, Room database and SMB classes, but not yet run on a phone.
- **Accessibility**: accent swatches are one large target, read as radio buttons ("Champagne, selected"). Bottom tabs are announced as tabs. Round buttons on artwork are 48 dp and announce their action.
- **Tests**: 116, including the background sync and the smooth-1080p pick.
- **CI**: GitHub builds now keep the app's own version (no more 0.1.N downgrades) and sign with your release key when the repository secrets are set.
- **Signing**: the APK sent in chat is signed with the build machine's key, as before, so it installs over the previous version. A permanent release key (repository secrets) would need one uninstall when you switch to it.

**Not yet tested on a device**: the R8-shrunk build (needs a run through every screen), and the smooth-1080p pick on your connection.

## v0.12.0: device fixes and Phase 6
**Fixes from device feedback**
- **Trailer backdrop removed** (it blacked out in strips). The Settings switch and its diagnostics are gone too, so no dead setting is left. The black strip it covered went with it. The "Trailer" button still opens YouTube.
- **Cast and crew two to a row** (up to four on tablets). The 0.11 grid sized boxes so that pixel rounding pushed the second box onto its own line, which is why it still looked like one per row. It now uses fixed rows. Cast boxes show a round photo, name and character.
- **Ratings in one row**, scrolling sideways if there are many.

**Phase 6**
- **Find subtitles online** (player → Subtitles), for titles with an IMDb id: searches your installed subtitle add-ons, and OpenSubtitles.com if you add your own API key (Settings → Subtitles → OpenSubtitles; stored Keystore-encrypted, sent only as a header). Results list your languages first, then the most downloaded. Nothing downloads until you pick one. With no source, the player says how to add one.
- **Subtitles on automatically** (Settings → Subtitles, off by default): picks embedded or add-on subtitles in your languages (Settings → Language).
- **Subtitle delay remembered per show/film**: set it once for a series and every episode uses it.
- **Skip intro**: a champagne "Skip intro" pill while the intro plays, when your server marks it: Jellyfin 10.10+ media segments, Emby intro chapters, Plex intro markers. Add-on/debrid streams carry no markers, so the pill doesn't show for them (no guessing).
- **Picked for you** on Home: titles recommended by two or more of your recent and watchlisted titles. "Because you watched" rows now also seed from your watchlist.
- **Mood Cinema 2.0**: mood grids use TMDB discover (genres combined, well-rated titles with enough votes) when a TMDB key is set, and leave out films you've finished.

**Not yet tested on a device**: OpenSubtitles (needs your key), intro markers on real Jellyfin/Emby/Plex servers, auto subtitles across stream types.

## v0.11.0: instant Play, battery, Phase 4 finished, Phase 5 finished
- **Instant Play**: the title page asks your add-ons for streams as soon as it opens, so the answer is usually ready before you tap. Play no longer opens a "choosing" screen: the first stream that is ready at once (cached or a direct link), 1080p and English (or with no language named) starts the moment it arrives, without waiting for slower add-ons. If none has arrived after 2.5 seconds, the best ready stream so far plays (English before other languages, then 1080p, 4K, 720p). Language settings no longer affect one-tap Play; they only order the manual list. Only when nothing can start does the source list open, with the reason. While starting, the Play button shows a spinner ("Starting…"); tap it again to stop. Results are shared with the source list and kept for 10 minutes (6 titles at most), so opening the list afterwards is instant too.
- **Sources button in the player** (top bar, list icon): goes back to that title's source list to pick another file, keeping your position. The player opens with a quiet note naming what's playing (e.g. "1080p · TorBox").
- **"Next episode"** now starts the next episode the same instant way.
- **Battery**: the moving glow runs on its own 10-frames-a-second clock instead of every display frame (60–120 a second), holds still while you scroll, while a trailer plays, when the app isn't in front, and after two minutes on a page. The background trailer plays once instead of looping, then the still artwork returns and the video player is released; its timers stop while the app is in the background. Progress reports to your servers are sent every 30 seconds at most.
- **Phase 4: Emby** (Watch → Your sources): same as Jellyfin, through Emby's own API.
- **Phase 4: Jellyfin Quick Connect**: enter the server address, tap Quick Connect, and approve the code from a device that's already signed in. No password typed on the phone.
- **Phase 4: progress back to your server**: Jellyfin, Emby and Plex are told when playback starts, pauses, every 30 s while playing, and when it stops, so their own "continue watching" and watched state stay right. Best effort: if the server can't be reached, playback isn't affected.
- **Phase 4: Plex**: "Sign in with Plex" opens Plex's own page; you approve Cinemora there (Cinemora never sees the password). Your servers appear (with one server, its libraries open directly); films, shows, seasons and episodes play in the Cinemora player. Cinemora tries the server's local address first, then remote, then Plex's relay. Tokens are stored encrypted and sent only as headers, never in addresses (also for artwork).
- **Phase 4: WebDAV**: a NAS, Nextcloud or other WebDAV folder, with optional login (stored encrypted, sent only to that server). Folders and video files are listed; other files are hidden.
- **Phase 4: network folders (SMB)**: Windows, Mac, NAS or Samba shares on your home network (SMB 2/3), with login or as guest. Videos stream straight from the share, read ahead in 1 MB blocks so Wi-Fi round trips don't stall playback. The share name has to be typed in (listing a computer's shares needs an extra protocol, not added). Adds the smbj library: the APK grows from 11.5 to 14.7 MB until minification (Phase 7).
- **Phase 4: TV guide for playlists**: when a playlist names a guide (url-tvg in its header), "Show what's on now" loads it on request (guides can be large downloads) and shows "Now" and "Next" under each channel. Plain and gzipped XMLTV; only the next six hours of the playlist's own channels are kept, cached for an hour.
- **Phase 5: AllDebrid**: sign in with AllDebrid's PIN (approve a code on alldebrid.com) or paste an API key. Torrents are added, followed, unlocked and the right file picked (episode-aware). AllDebrid no longer says which torrents are cached, so its torrents aren't marked ⚡ and one-tap Play only uses them as a last resort.
- **Phase 5: Premiumize**: API key from your account page. Cached torrents are marked ⚡ and one-tap Play can start them at once; uncached ones are fetched with progress shown. The key goes in the request body, not the address, except for the one account check Premiumize only offers as a plain request.
- **Settings → Streaming** lists all four services; with two or more connected, "Use for torrents" picks which one.
- Tests: 106, all passing (new: instant pick rules, Emby, Quick Connect, progress reports, Plex sign-in and browsing, WebDAV listing and login, TV guide, AllDebrid and Premiumize against mock servers; screenshots of the Watch tab, a folder, Plex and SMB sign-in).
- **Not tested on a device or real service yet**: Plex, Emby, WebDAV and SMB against real servers; AllDebrid and Premiumize with real accounts; the battery change (measured by design, not on a phone).
- **Not done**: listing an SMB computer's shares; several WebDAV/SMB locations at once (one of each for now); resuming from the server's own position (Cinemora resumes from its own history).

## v0.10.0: from device feedback, and Phase 4 started
- **One-tap Play**: Play on the title page, Continue Watching and Up Next now chooses a stream and starts it. It waits up to 12 seconds for add-ons, then picks: instantly playable (cached) first, then your language (English, then English with Hindi audio, then Hindi), then 1080p, then 4K, then 720p. It skips CAM/TS copies, uncached torrents, YouTube or external links, and "DV only" files on phones without Dolby Vision. A banner reads "Choosing the best stream…" with a "Choose myself" button, and the player opens with a note naming the file picked. If nothing qualifies, the full source list opens instead.
- **All sources**: a round list button next to Play opens the full stream page for choosing manually.
- **Language preference**: Settings → Language picks the preferred audio language (English by default) and the dubbed fallback (Hindi by default). The stream list is ordered by it, each stream shows a language badge ("Eng + Hin", "Hindi", "Multi audio") when its name says so, and the player selects the preferred audio track when a file has several.
- **Add-on actions in the background**: Comet Sync and similar add-on actions no longer block the page; a small "…in the background" row shows while they run.
- **Streaming services in Discover** (needs a TMDB key): the Catalog dropdown lists the services available in your region (Netflix, Prime Video, JioHotstar and others, from TMDB's watch-provider data). Genre works with them. The region defaults to the phone's country (India here) and can be changed from the same menu.
- **More ratings via MDBList**: with a free MDBList key (Settings → Metadata → MDBList), the title page adds Rotten Tomatoes (critics and audience), Metacritic, Letterboxd, Trakt and MyAnimeList badges in each site's colours. The key is stored encrypted and never logged. Without a key, IMDb and TMDB badges show as before.
- **Crew boxes**: director, writers and cast are shown as outlined boxes, two to four per row depending on screen width. Tapping one opens that person's filmography (needs a TMDB key; without one the boxes are not tappable).
- **Covers**: posters are requested at the size they're shown (400 px wide instead of full-size originals, which were several MB each), the next page's posters are fetched ahead while you scroll Discover, and a failed cover retries twice before showing the title text.
- **Background trailer, second attempt**: the embedded player page now has a proper https origin (YouTube refused the old blank one, which is likely why it never played) and the trailer is drawn above the artwork fade, not under it. Settings → Diagnostics shows the last trailer state or YouTube error code, to help if it still doesn't play.
- **Phase 4: M3U playlists** (Watch tab → Playlists): add a playlist by address (http or https), browse it by group, search it, and play an entry in the Cinemora player. The playlist list is stored encrypted, since addresses often carry personal tokens. Shows at most 2,000 entries per playlist at a time (search reaches all of them). No EPG/TV guide yet.
- **Phase 4: Jellyfin** (Watch tab → Jellyfin): sign in with server address, user name and password through Jellyfin's own API. Only the access token is kept (encrypted); the password is not stored. Browse libraries, folders, series, seasons and episodes, and play in the Cinemora player. The token is sent as a header, never in the stream address. If the server rejects the token you are signed out.
- Tests: 96, all passing (new: M3U parsing, Jellyfin sign-in and browsing against a mock server, MDBList parsing, image sizing, one-tap stream choice, language detection).
- **Not tested on a device yet**: background trailer, MDBList (its servers can't be reached from the build sandbox, so score scales are based on its documentation), streaming-service catalogs, Jellyfin against a real server.
- **Not done yet**: Jellyfin watch progress isn't reported back to the server (it's kept in Cinemora's own Continue Watching); Jellyfin Quick Connect; Emby, Plex, SMB and WebDAV (rest of Phase 4).

## v0.9.0: redesign, part B
- **Continue Watching covers**: posters now come from each title's metadata (the same source as other rows) instead of a guessed image address, which wasn't loading on the device.
- **Discover**: one search bar, then three dropdown pills on one line (Type, Catalog, Genre) with the results grid right underneath, loading more as you scroll. Catalog holds Popular, Top Rated, New this year, your add-on catalogs, moods, decades and (with a TMDB key) languages. Genre works with Popular and Top Rated and is greyed out for catalogs that can't filter by genre. Search results replace the grid while you type.
- **Title page**: the background takes the artwork's colour as two soft pools of light that drift slowly (static when system animations are off). The artwork fades into it at the bottom. Home uses the same moving glow.
- **Background trailer**: with a trailer available, the title page plays it muted behind the artwork through YouTube's official embedded player, after a short pause. It only appears once YouTube reports it's playing, so a failure leaves the still image. A sound button appears top-right while it plays. It pauses when the app goes to the background and stops when you leave the page. Can be turned off in Settings → Appearance → "Trailer behind artwork" (on by default, at the user's request).
- **Rating badges**: IMDb score (from Cinemeta) in IMDb yellow and TMDB score (with a TMDB key) as a percentage in TMDB colours. Rotten Tomatoes, Metacritic, Letterboxd and MAL scores need a separate ratings service with its own key (for example MDBList or OMDb); not added, so nothing is shown for them.
- **Player**: restyled top bar (soft fade instead of a grey band, back button, serif title with the episode on a second line, round glass buttons), champagne progress bar, champagne "Next episode" pill, rounder gesture indicator. Gestures and behaviour are unchanged.
- Tests: 87, all passing. Not tested on a device yet: the background trailer (YouTube can't be reached from the build sandbox) and the moving glow.

## v0.8.0: redesign, part A
- **Themes**: Obsidian (default, warm charcoal with champagne accent), Midnight (deep blue-black, steel accent), Lumière (warm ivory light theme), and Auto (Obsidian or Lumière following the system). Old Dark/Light settings migrate to Obsidian/Lumière. Accents: Signature (the theme's own), Rose, Sage, Steel, Burgundy, Ivory. Material's container colours are mapped to the palette, so selected chips use an accent wash instead of the default lavender.
- **Type**: Manrope (variable, interface text) and DM Serif Display (titles), bundled under the SIL Open Font License; licence texts in `assets/licenses/`.
- **Shapes**: 8/12/16/22/28 dp; posters 12 dp; pill buttons.
- **Home**: hero with an ambient glow taken from the artwork's colour; "Watch now" (films, opens sources) or "Episodes" (series), with round Watchlist (haptic) and Info buttons. Continue Watching and Continue Series are now poster cards with a thin progress line, the same size as the other rows. Order: Continue Watching, Continue Series, Tonight's Pick, Because you watched, Watchlist, Trending, add-on rows.
- **Ratings**: with a TMDB key, titles Cinemeta leaves unrated get TMDB's score (only when at least 10 votes), looked up six at a time and cached. The title page falls back to TMDB's rating as well.
- **Bottom bar**: solid background with a hairline divider; nothing shows through it.
- **Title page**: serif title, one meta line (★ in the accent, year, runtime, seasons, genres), a single row of actions: "Watch now"/"Resume S1 E3"/"Play S1 E3", then round Watchlist, Favourite and Trailer buttons (haptic on toggles).
- **Streams page**: calmer badges (tinted fill, no outline; accent for resolution and cached, soft hues for Dolby Vision and HDR, neutral for the rest); skeleton cards while an add-on is still answering.
- **Transitions**: the tapped poster expands into the title page backdrop (shared element), and goes back on return; other screens fade. Only the card that was tapped animates, even when a title appears in several rows. The system's animation-scale setting applies.
- **Tonight's Pick**: serif title, rating in the meta line.
- Tests: 3 new screenshots (title page, streams and settings in Lumière). 87 tests.
- Not done in this part (planned for part B): player redesign, Discover/Library/Settings polish.

## v0.7.0: Phase 3 (TMDB) and viewing flow
- **TMDB with the user's own key** (Settings → Metadata → TMDB). Accepts a v3 API key (sent as a query parameter) or a v4 read access token (sent as a Bearer header). The key is checked with TMDB before saving, stored Keystore-encrypted, and never logged or put in error messages. There's a "Test key" button and a "Remove key" button. Without a key, everything stays on Cinemeta.
- **Title page (with a key):**
  - Cast row with photos and characters, and key crew (creator, director, screenplay, music, cinematography).
  - Collection row, Recommendations, More like this.
  - Season poster, overview and year, plus a count of episodes watched.
  - Missing episode pictures, descriptions and air dates are filled in from TMDB.
- **Person pages:** photo, department, birth details, a biography that expands on tap, and their films and series. Titles with very few votes, such as award shows, are left out.
- **TMDB-only titles** use ids like `tmdb:movie:603`. When opened they're turned into IMDb ids, so stream add-ons, the library and playback history all use one key. If TMDB has no IMDb id, the page shows TMDB details only.
- **Discover (with a key):** people in search results, and a Languages section (Hindi, Tamil, Telugu, Malayalam, Korean, Japanese and more) that opens TMDB discover pages.
- **Watched episodes:** an episode counts as watched at 90% (was 95%). Long-press an episode to mark it watched or unwatched by hand; manual marks are saved as playback entries with no link and are hidden from Watch history. Watched episodes show a tick.
- **Smart Play button:** "Resume S1 E3" or "Play S1 E4", worked out by `NextUp`. Specials are skipped, and so are episodes that haven't aired yet.
- **Continue Series row** on Home: the next unwatched episode of each show with history. Part-watched episodes stay in Continue Watching. Tapping a card opens that episode's stream page.
- **"Because you watched …" rows** on Home (with a key): TMDB recommendations for the two latest titles played and the newest watchlist entry.
- **Player:**
  - "Next episode · S1 E4" button in the last 10% or the last 90 s of an episode. It counts the episode as watched and opens the next episode's stream page; the user still picks a stream, and nothing plays by itself.
  - Audio track picker in the top bar (language, format, channels).
  - Subtitle delay in the subtitle menu: ±0.1 s and ±1 s steps, Reset, range ±30 s. It works by shifting the clock the subtitle renderer sees (`SubtitleDelayRenderer`), so it applies to embedded and loaded subtitles alike. It lasts for the current video only.
- **Stream badges:** one compact line that scrolls sideways. The size badge was removed because the size is already in the text.

## v0.6.1: from device feedback
- Title logos that are hard to see against the page (e.g. a cream logo in the light theme) are drawn in the theme's text colour instead. The check measures the logo's brightness against the page; logos with enough contrast keep their own colours.

## v0.6.0: stream page and Dolby Vision
- **Full stream page** replaces the bottom sheet. It has the episode or movie artwork as a header (S/E, title, show name), a refresh chip, **All** plus one filter chip per add-on with its stream count, and one card per stream.
- **Stream cards:** a bold heading (e.g. "2160p · TorBox ⚡ Instant" or "· not cached"), the add-on's own text, and Cinemora's own text badges.
  - Badges cover service, resolution, source, Dolby Vision / DV P7, HDR10/HDR10+/HLG, codec, audio, channels and size. All are read from the stream's name, description and file name (`StreamInfo.parse`).
  - Warnings: "Plays as HDR10" for DV profile 7; "DV only · colours may be off" on phones without a DV decoder; "Low quality" for CAM/TS.
  - Detection is heuristic, from free-text names. A file can be mislabelled.
- **Dolby Vision profile 7 fallback:** `DolbyVisionFallbackRenderer` decodes DV P7 (UHD Blu-ray remux) video as its HDR10 HEVC base layer, because phones have no P7 decoder. Previously this played sound with no picture. Decoder fallback is also on.
  - **Not yet tested on a device.**
- **No-picture guard:** if a file has video that no decoder on the phone can play, the player pauses and offers Close / Other player / Sound only. Playback errors also offer "Other player" (Android's open-with chooser, a user choice).
- Version 0.6.0 (code 8).

## v0.5.0: Phase 5 continued
- **TorBox** (Settings → Streaming → TorBox): API key verified against /user/me, Keystore-encrypted. Torrent streams
  resolve through createtorrent → mylist polling → requestdl. Before you pick, checkcached marks streams
  "⚡ Cached on TorBox" or "Not cached". Failed torrents are deleted (controltorrent). Endpoints, methods and body
  encodings come from TorBox's SDK API docs. Response field names for the torrent list and user profile could not
  be confirmed (docs host blocked here), so parsing accepts the likely variants. **Not yet tried against the live API.**
- `DebridService` interface + `DebridRegistry`. With both services connected, Settings → "Use for torrents"
  picks one; otherwise the connected one is used.
- **Add-on catalogs**: browsable movie/series catalogs (no required filters) from enabled add-ons appear as Home rows
  ("From <add-on>") and under Discover → "From your add-ons", with paged browse pages. Titles with non-IMDb ids
  (e.g. kitsu:) get details from the add-on's meta resource. Cinemeta's own catalogs are skipped.
- **Action entries**: streams like Comet's "Sync debrid account library" are shown as a button. Tapping it opens the
  URL in the background, waits, then reloads the list. Detected by wording (sync + library/account).
- **Real-Debrid**: failed torrents are removed from the account, and the blocked-file message suggests another stream.
- Fix: ids with ":" (kitsu:1, tt1:1:2) were sent percent-encoded to add-on meta/catalog URLs.
- Tests: 8 new mock-server tests (TorBox connect/bad key/cached/resolve/delete, RD clean-up, catalogs + details,
  action detection), 6 new screenshots. 54 tests in total.

## v0.4.1: from device feedback
- Continue Watching on Home is a row of cover cards (backdrop, S/E badge, progress bar, time left). Artwork comes
  from the IMDb id add-on streams are keyed by, so existing history gets covers too; local files and links show
  a named placeholder. Watch tab rows show a thumbnail.
- Subtitle style now overrides colours/sizes embedded in .srt/.ass files, follows Settings live, and can be changed
  from the player's subtitle button (menu: load file, size, colour, background; saved for next time).
- Test: launches the real player and checks the saved style reaches its subtitle view and live changes apply.

## v0.4.0: Phase 2 finished
- Player touch (`core/player/GestureLayer`): with controls hidden, tap shows them, double-tap left/right seeks
  10 s (repeated taps add up, shown as "+30 s"), vertical swipe on the left half sets brightness (this window only)
  and on the right half media volume. Swipes from the top/bottom 8% are left to the system bars.
- Screen lock in the top bar: blocks all gestures, controls and Back; a tap reveals the unlock button for 3 s.
- Load a subtitle file from the device (.srt/.vtt/.ass/.ssa/.ttml) while playing; it is selected and playback
  continues from the same position.
- Subtitle style in Settings → Subtitles: size (S/M/L/XL), colour (white/yellow), shadow/outline/box, with a live
  preview; applied to every subtitle the player shows (embedded font sizes are overridden).
- Tests: 8 Robolectric gesture tests (tap, double-tap sides, swipes, edge/horizontal ignored, pass-through when
  controls show, lock) plus seek/subtitle helper tests.

## v0.3.0: Real-Debrid + add-ons (Phase 5 started early, at the user's request)
- **Add-ons** (Settings → Add-ons): install any Stremio-protocol add-on by manifest URL (stremio:// accepted),
  enable/disable, reorder, remove. Stored in Room (migration 2→3, SQL verified against Room's schema).
  Only the host is shown, since configured URLs can contain keys. None are bundled.
- **Streams**: Details has Play (movies) / Play S1 E1, and every episode row opens a stream sheet. Every enabled add-on
  serving `stream` for that type and id prefix is queried in parallel; each shows its own loading/error state.
  Direct URLs play immediately, with proxyHeaders and stream subtitles passed to the player. ytId/externalUrl open outside.
- **Real-Debrid** (Settings → Real-Debrid): device-code OAuth with RD's public open-source client id, or a pasted
  API token (verified before saving). Tokens are AES-256-GCM encrypted with an Android Keystore key, refreshed
  automatically, and never logged. Shows username, premium status and expiry.
- **Torrent streams** (infoHash): added to the user's RD account, the right file selected (add-on fileIdx, filename,
  SxxEyy match, else largest video), progress shown while RD fetches uncached files, then unrestricted and played.
  Without RD they are labelled "needs Real-Debrid"; there is no P2P engine in the app.
- Tests: 8 mock-server tests (add-on install/streams/errors, URL normalising, RD device login, bad token,
  torrent resolution, file picking) plus screenshots of the new screens.
- Not done yet: add-on catalogs on Home/Discover, subtitle add-ons, RD cached-availability (RD disabled that
  endpoint), AllDebrid/Premiumize. Untested against the live RD API from the build machine (host not reachable).

## v0.2.1: fixes from the device checklist
- Hero carousel no longer sticks between slides: auto-advance waits for a settled page and pauses while dragging.
- Artwork loads faster: a dedicated image HTTP client without a second cache layer, a 400 MB Coil disk cache,
  25% memory cache, the next banner slide composed in advance, and banner backdrops plus the first ten covers
  of each row prefetched as soon as the home feeds arrive.
- Still untested on a device: actual load-time improvement (the image hosts aren't reachable from the build machine).

## v0.2.0: fixes from device testing
- **Artwork didn't appear on a real phone** (posters, backdrops and logos were blank; episode stills worked). Changes:
  cleartext redirects allowed, a browser User-Agent, 16 parallel requests per host (was 5), no Coil crossfade
  (Artwork fades in itself), and the placeholder with the title's name always sits under the image, so a card is never blank.
  A JVM test now loads a poster through a redirect and checks it's drawn. **Settings → Diagnostics → Test image loading**
  shows what each artwork server returns, in case a phone still can't load images.
- The "Coming next" rows looked like dead settings; they're now an informational "On the roadmap" list with SOON badges.

## Phase 2 core (done)
- Media3 player (`core/player/PlayerActivity`): HLS/DASH/MP4/MKV/WebM, decoder fallback, embedded audio/subtitle
  track selection, speed, 10 s seek, PiP, keep-screen-on, landscape, error dialog
- Watch tab: open a video from the device (Storage Access Framework, with persisted read access) or play a link
- Resume: progress saved every 5 s and on exit (Room `playback` table, migration 1→2); resumes past 30 s;
  marked watched only on reaching the end or 95%
- Continue Watching (Watch tab + Home) and Recently Played, with remove; clear history in Settings

## Phase 2 remaining
- None. Possible polish later: horizontal swipe to scrub, subtitle delay (Phase 6)

## Deliberately not shown yet (no fake controls)
- Continue Series needs titles linked to sources (Phase 4/5)
- Languages and actor/director search wait for TMDB (Cinemeta doesn't support them)

## Next (Phase 2)
- `core/player`: Media3 ExoPlayer engine behind `PlaybackEngine`, player screen with custom controls, gestures, double-tap seek, lock, PiP
- Local files through the Storage Access Framework, and direct URLs
- Room tables for playback progress and history; resume rules (never marked watched just for opening it)

## Known issues
- Not yet tested on a device: TMDB features, Continue Series, Next episode, audio picker, subtitle delay
- Recommendation and person titles use TMDB ids until opened, so their watchlist hearts on Home rows don't match the IMDb-keyed library
- DV profile 5 files ("DV only") show wrong colours on phones without Dolby Vision (e.g. Galaxy S24 Ultra); they're flagged with a badge, not fixed
- DV P7 fallback shows the HDR10 base layer only (no DV enhancement), and is unverified on hardware
- Release builds aren't minified yet (APK about 12 MB); R8 comes in Phase 7
