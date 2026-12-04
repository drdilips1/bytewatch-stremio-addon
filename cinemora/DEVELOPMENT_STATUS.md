# Development status

_Last updated: Phase 1 complete._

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

## Deliberately not shown yet (no fake controls)
- Watch tab shows an honest empty state until the player exists (Phase 2)
- Continue Watching, Continue Series, Watched and History appear once playback records progress
- Languages and actor/director search wait for TMDB (Cinemeta doesn't support them)
- Details screen states "No playback sources connected yet" instead of showing a Play button

## Next (Phase 2)
- `core/player`: Media3 ExoPlayer engine behind `PlaybackEngine`, player screen with custom controls, gestures, double-tap seek, lock, PiP
- Local files through the Storage Access Framework, and direct URLs
- Room tables for playback progress and history; resume rules (never marked watched just for opening it)

## Known issues
- No Continue Watching data until Phase 2
- Release builds aren't minified yet (APK about 12 MB); R8 comes in Phase 7
