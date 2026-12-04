# Development status

_Last updated: v0.2.1 (carousel and artwork speed fixes)._

## Build status
- `assembleRelease`: passes (JDK 21 locally, JDK 17 in CI)
- `recordRoborazziDebug`: 11 screen renders, all pass (Home, Home loading, Home light, Discover, Search, Browse, Details, Watch, Library, Library empty, Settings)
- Not yet tested on a physical device by the developer: the build sandbox has no emulator.

## Implemented (working, not placeholders)
- **Design system**: colour tokens (dark + light, 4 accents), typography scale, spacing, shapes, adaptive phone/tablet spacing, components (Artwork with graceful fallback, PosterCard, BackdropCard, PosterRow, Pill, Segmented, EmptyState, ErrorState, Shimmer, SettingsCard)
- **Edge-to-edge** done properly: artwork goes under the status bar; text and controls respect system bar insets; status-bar icon colour follows the theme and screen
- **Bottom navigation**: Home, Discover, Watch, Library, Settings, with state kept per tab
- **Home**: auto-advancing cinematic hero (logo artwork, meta, Details, Watchlist), Tonight's Pick (rotates daily from top-rated titles), Your Watchlist, Trending Movies, Trending Series, New This Year, All-Time Greats; loading skeletons and an offline error state with retry
- **Discover**: debounced search (movies and series), Movies/Series switch, Mood Cinema (6 moods mapped to genre blends), Popular / Top Rated / New, genres, decades. Every entry opens a paginated grid.
- **Details**: backdrop, logo, meta, overview, genres (tap to browse), director, writers and cast, trailer (opens YouTube), watchlist and favourite toggles, seasons and episodes with thumbnails and air dates
- **Library**: Watchlist and Favourites with All/Movies/Series filters, stored in Room
- **Settings**: theme (System/Dark/Light) and accent, persisted with DataStore; metadata provider info; privacy statement; clear library (with confirmation); about; a read-only "Coming next" list
- **Metadata**: Cinemeta behind the `MetadataProvider` interface, with lenient parsing and HTTP caching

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
- Gesture brightness/volume, double-tap seek, screen lock, custom controls styling, external subtitle files, subtitle styling

## Deliberately not shown yet (no fake controls)
- Continue Series needs titles linked to sources (Phase 4/5)
- Languages and actor/director search wait for TMDB (Cinemeta doesn't support them)
- Details screen states "No playback sources connected yet" instead of showing a Play button

## Next (Phase 2)
- `core/player`: Media3 ExoPlayer engine behind `PlaybackEngine`, player screen with custom controls, gestures, double-tap seek, lock, PiP
- Local files through the Storage Access Framework, and direct URLs
- Room tables for playback progress and history; resume rules (never marked watched just for opening it)

## Known issues
- Titles from the catalogue can't be played yet: that needs sources (Phase 4) or debrid (Phase 5)
- Release builds aren't minified yet (APK about 12 MB); R8 comes in Phase 7
