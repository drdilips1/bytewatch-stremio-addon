# Cinemora — Your Personal Cinema

A premium movie and TV app for Android: Apple TV-style elegance, a powerful Media3 player, and pluggable, user-controlled sources (local, network, media servers, direct links and debrid accounts).

Cinemora is a separate product from the ByteWatch addon in this repository and shares no code with it. It does not scrape streaming sites: it plays only what users connect themselves.

## Repository review (what exists today)

| Area | Finding | Reuse in Cinemora |
|---|---|---|
| `index.js`, `unified-extractor.js` | Node Stremio addon that scrapes embed sites with Puppeteer | **Not reused**: unauthorised scraping is out of scope |
| `app/` | Plain-JS web player for Stremio addons | Ideas only (resume rules, subtitle handling) |
| `android/` | WebView + ExoPlayer wrapper for `app/` | Media3 setup knowledge (data sources, subtitles, PiP) reused in Phase 2 |
| Build | AGP 8.9, Kotlin 2.1, JDK 17, GitHub Actions APK workflow | Same toolchain and CI pattern |

## Architecture

- **Kotlin + Jetpack Compose + Material 3**, fully restyled through Cinemora's own design system (Obsidian, Midnight and Lumière themes; Manrope and DM Serif Display, bundled under the SIL Open Font License, texts in `app/src/main/assets/licenses/`)
- **Single `app` module with feature packages** for now (`core/*`, `feature/*`). The suggested 16-module split would slow builds and add boilerplate before there is enough code to need it. Packages mirror the planned modules, so each can move to its own Gradle module once it grows (likely first: `core-player`, `feature-debrid`).
- **Manual dependency injection** (`AppContainer`): about five singletons don't justify Hilt yet. Hilt can come with modularisation.
- **Data**: Room (library, later watch history), DataStore (preferences), OkHttp with an HTTP cache, Coil 3 for images
- **State**: ViewModel + StateFlow; screens are stateless `XxxContent(state, callbacks)` functions, so they can be screenshot-tested on the JVM

```
core/design      tokens (colour, type, spacing, shape), CinemoraTheme, components
core/model       Title, TitleDetails, Episode
core/network     OkHttp client
core/data        metadata (MetadataProvider + Cinemeta), library (Room), settings (DataStore)
feature/*        home, discover (+browse, moods), details, watch, library, settings
navigation       bottom navigation + routes
```

### Planned boundaries

```kotlin
interface MetadataProvider { feed(); search(); details() }           // Cinemeta now, TMDB (user key) in Phase 3
interface Source {                                                     // Phase 4
    val id: String; val capabilities: Set<Capability>                  // BROWSE, SEARCH, RESOLVE, AUTH…
    suspend fun status(): SourceStatus
    suspend fun find(title: TitleRef): List<SourceItem>                // files/streams matching a title
    suspend fun resolve(item: SourceItem): Playable                    // final URL + headers + subtitles
}
interface DebridProvider : Source { authenticate(); account(); cached(hashes); unrestrict(link) }  // Phase 5
interface PlaybackEngine { play(Playable, start); events: Flow<PlaybackEvent> }                    // Phase 2 (Media3)
```
The player only ever sees a `Playable`, so it never depends on a particular provider.

## Roadmap

| Phase | Scope | Status |
|---|---|---|
| 1 | Design system, navigation, Home, Discover, Library, Settings, details, real metadata | **Done** |
| 2 | Media3 player, local files (SAF), direct URLs, resume, history, gestures, PiP | **Done** |
| 3 | TMDB adapter (user key), cast/crew, similar titles, collections, richer series data | **Done** (v0.7.0), plus Continue Series, watched episodes, next episode, audio tracks, subtitle delay |
| 4 | Source adapters: SMB, WebDAV, Jellyfin, Emby, Plex (official APIs), M3U | **Done** (v0.11.0): Jellyfin (with Quick Connect), Emby, Plex, SMB, WebDAV, M3U with TV guide; progress reported back to servers |
| 5 | Debrid: Real-Debrid (device-code OAuth), then AllDebrid, Premiumize; Keystore-encrypted tokens; Stremio-compatible add-ons | **Done** (v0.11.0): Real-Debrid, TorBox, AllDebrid, Premiumize, add-on streams and catalogs, instant one-tap Play |
| 6 | Subtitle styling/delay/providers, recommendations, Mood Cinema 2.0, skip intro where chapters exist | **Done** (v0.12.0): subtitle search (add-ons + OpenSubtitles with your key), auto subtitles, per-show delay, Skip intro (Jellyfin/Emby/Plex markers), Picked for you, Mood Cinema 2.0 |
| 7 | Testing, accessibility, performance, signed production build | **Done** (v1.0.0): R8 shrinking (APK 14.7 → 6.4 MB), deeper playback buffer, accessibility labels and touch targets, 116 tests, CI builds keep the app's version and sign with your release key when its secrets are set |
| 8 | Trakt watch-history sync and backup & restore | **Done** (v1.1.0): Trakt with your own app key (device-code sign-in, scrobbling, history and watchlist both ways); backup file of library, history and settings (keys never included) |
| 9 | Player: everyday control. Cinema Mode layout, full gestures (customisable), speed system with hold-to-boost and per-show memory, seek step and history, picture modes with pinch/pan, automatic recovery and expired-link refresh, FFmpeg audio (TrueHD/DTS), decoder choice | Done (1.2.0) |
| 10 | Player: subtitle studio (fonts, colours, outline, position, preview), Subtitle Time Machine, per-file/per-show delays; audio studio via Android audio effects (EQ, bass, Dialogue Focus, night mode, loudness, downmix), track memory, skip silence; audio delay after a prototype | Done (1.3.0) |
| 11 | Player: chapters and skip intro/recap/credits (from server markers), timeline thumbnails (Jellyfin, Plex), frame stepping, A-B repeat, Dream Timer, next-episode countdown (opt-in), Simple/Cinema/Power modes | Done (1.4.0) |
| 12 | Player: Expert mode, playback info and stats overlay, colour controls (off by default), Frame Explorer, Playback Time Machine, Immersive Cinema Mode, PiP actions | Done (1.5.0) |
| 13 | Network folders and servers: resume from the server's position (Jellyfin, Emby, Plex), SMB share list, several SMB and WebDAV folders | Done (1.6.0) |
| 14 | Speed and battery pass: faster launch (lazy start-up, cached Keystore reads, startup profile), quicker first frame, fewer player wake-ups, screen sleeps when paused | Done (1.6.0) |
| 15 | Android foundation: media session (notification, lock screen, Bluetooth, Wear OS controls), headphone resume, USB-C/HDMI second screen, tablet side rail and title-page split, This device profile, playback session model | Done (1.7.0) |
| 16 | Android TV, Google TV, Fire TV: TV launcher and banner, D-pad focus, remote keys in the player | **Built** (v1.8.0), not tried on a TV |
| 17 | Google Cast (Chromecast) with mini and full controllers | **Built** (v1.8.0), not tried on a Chromecast |
| 18 | Phone as remote and Screen Handoff between Cinemora devices (pairing code, encrypted, local network only) | **Built** (v1.8.0), tested over a local socket, not between two devices |
| 19 | Continuity sync between paired devices; optional encrypted sync file in your own WebDAV folder | **Built** (v1.8.0), tested against a test server |

## Technical risks

- **Debrid matching**: debrid services unrestrict links and torrents the user adds. They don't offer "find this movie" search. Matching a title to playable files needs a legitimate index (the user's own library or a user-configured indexer) and careful filename parsing. Cached-availability checks differ by provider; Real-Debrid has restricted its instant-availability endpoint before.
- **Provider terms and rate limits**: every provider needs its own error, backoff and expired-link handling. Tokens must never be logged.
- **Playback compatibility**: ExoPlayer has no built-in decoders for some audio (DTS, TrueHD, some AC3/EAC3 on certain devices) or for ASS styling. Options: FFmpeg extension (licensing and APK size), audio passthrough, or handing off to an external player. MKV with HEVC/Dolby Vision depends on the device's hardware decoders.
- **Metadata**: Cinemeta is keyless but unofficial. TMDB requires each user's own API key and attribution under its terms; a key is never bundled in the app.
- **Skip intro/credits** needs reliable chapter or marker data (e.g. from Jellyfin, or embedded chapters). It won't be faked.
- **No emulator in the build sandbox**: UI is verified with Robolectric/Roborazzi screenshots, and device testing is done by hand.

## Build

```bash
./gradlew assembleRelease              # app/build/outputs/apk/release/app-release.apk
./gradlew recordRoborazziDebug         # screen renders in app/build/outputs/roborazzi/
```
Release signing: set `SIGNING_STORE_FILE`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD`. Otherwise the debug key is used.
