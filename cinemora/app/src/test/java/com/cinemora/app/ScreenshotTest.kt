package com.cinemora.app

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cinemora.app.core.data.library.LibraryEntry
import com.cinemora.app.core.data.settings.AppSettings
import com.cinemora.app.core.data.settings.ThemeMode
import com.cinemora.app.core.design.Accent
import com.cinemora.app.core.design.CinemoraTheme
import com.cinemora.app.core.model.Episode
import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleDetails
import com.cinemora.app.core.model.TitleType
import com.cinemora.app.feature.details.DetailsContent
import com.cinemora.app.feature.details.DetailsState
import com.cinemora.app.feature.discover.BrowseContent
import com.cinemora.app.feature.discover.BrowseState
import com.cinemora.app.feature.discover.DiscoverContent
import com.cinemora.app.feature.discover.DiscoverState
import com.cinemora.app.feature.home.HomeContent
import com.cinemora.app.feature.home.HomeFeeds
import com.cinemora.app.feature.home.HomeUiState
import com.cinemora.app.feature.library.LibraryContent
import com.cinemora.app.feature.library.LibraryState
import com.cinemora.app.feature.settings.SettingsContent
import com.cinemora.app.feature.watch.WatchContent
import com.cinemora.app.feature.watch.WatchState
import com.cinemora.app.core.data.playback.PlaybackEntry
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.wrapContentHeight
import com.github.takahirom.roborazzi.captureRoboImage
import com.cinemora.app.core.data.addons.Addon
import com.cinemora.app.core.data.addons.AddonEntry
import com.cinemora.app.core.data.addons.AddonManifest
import com.cinemora.app.core.data.addons.AddonResource
import com.cinemora.app.core.data.addons.AddonStream
import com.cinemora.app.core.data.addons.AddonStreams
import com.cinemora.app.core.data.debrid.DebridAccount
import com.cinemora.app.core.data.debrid.DebridUser
import com.cinemora.app.core.data.debrid.DeviceCode
import com.cinemora.app.feature.addons.AddonsContent
import com.cinemora.app.feature.addons.AddonsState
import com.cinemora.app.feature.debrid.DebridScreenState
import com.cinemora.app.feature.debrid.RealDebridContent
import com.cinemora.app.feature.streams.StreamTarget
import com.cinemora.app.feature.streams.StreamsContent
import com.cinemora.app.feature.streams.StreamsState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders each screen on the JVM (no device needed) so layout can be reviewed.
 * Images are written to app/build/outputs/roborazzi. Artwork is absent offline, so placeholders show.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {
    private companion object {
        // Where each opened Settings section starts, for the cropped shots.
        const val SUBS_OFFSET = 230
        const val SOUND_OFFSET = 300
        const val PLAYER_OFFSET = 380
        const val DEVICE_OFFSET = 450
    }

    @get:Rule val compose = createComposeRule()

    private val pad = PaddingValues(bottom = 80.dp)
    private fun title(i: Int, type: TitleType = TitleType.Movie) = Title(
        id = "tt$i", type = type, name = listOf("The Long Night", "Northern Lights", "Paper Moons", "Glass City", "The Quiet Year", "Salt & Silver", "Echoes")[i % 7],
        year = (2018 + i % 7).toString(), rating = 6.5 + (i % 30) / 10.0, genres = listOf("Drama", "Thriller"),
        overview = "A sweeping story about memory, distance and the people who carry us home.",
    )
    private val movies = (1..10).map { title(it) }
    private val series = (11..20).map { title(it, TitleType.Series) }

    private fun shot(name: String, dark: Boolean = true, content: @Composable () -> Unit) {
        compose.setContent { CinemoraTheme(if (dark) ThemeMode.Obsidian else ThemeMode.Lumiere, Accent.Signature) { content() } }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test fun home() = shot("home") {
        HomeContent(
            HomeUiState(HomeFeeds(loading = false, featured = movies.take(3), tonightsPick = series[0], trendingMovies = movies, trendingSeries = series, topRated = movies), watchlist = movies.take(4)),
            pad, {}, {}, {},
        )
    }

    @Test fun homeLoading() = shot("home_loading") { HomeContent(HomeUiState(), pad, {}, {}, {}) }

    @Test fun homeLight() = shot("home_light", dark = false) {
        HomeContent(HomeUiState(HomeFeeds(loading = false, featured = movies.take(3), tonightsPick = series[0], trendingMovies = movies, trendingSeries = series)), pad, {}, {}, {})
    }

    @Test fun discover() = shot("discover") {
        DiscoverContent(DiscoverState(), BrowseState(items = movies + series), listOf("Action", "Adventure", "Animation", "Comedy", "Crime", "Drama", "Fantasy", "Horror", "Mystery", "Romance", "Sci-Fi", "Thriller"), pad, {}, {}, {}, {}, {}, {})
    }

    @Test fun discoverSearch() = shot("discover_search") {
        DiscoverContent(DiscoverState(query = "night", movieResults = movies.take(5), seriesResults = series.take(3)), BrowseState(), emptyList(), pad, {}, {}, {}, {}, {}, {})
    }

    @Test fun browse() = shot("browse") { BrowseContent("Something thrilling", BrowseState(items = movies + series), pad, {}, {}, {}, {}) }

    @Test fun details() = shot("details") { detailsSample() }

    @Test fun detailsLight() = shot("details_light", dark = false) { detailsSample() }

    @Test fun settingsLight() = shot("settings_light", dark = false) { SettingsContent(AppSettings(), "Cinemeta", "0.1.0", pad, {}, {}, {}, openSections = setOf("Appearance")) }

    @Composable private fun detailsSample() {
        val t = series[0].copy(name = "Northern Lights")
        DetailsContent(
            DetailsState(
                loading = false,
                details = TitleDetails(
                    t, "52 min", listOf("Ava Stone", "Noah Brandt", "Lena Ito"), listOf("Mara Quinn"), emptyList(),
                    (1..6).map { Episode("e$it", if (it <= 4) 1 else 2, it, "Chapter $it", "The crew follows a signal north.", null, "2024-03-0$it") },
                    "abc",
                ),
                entry = LibraryEntry(t.id, "series", t.name, null, null, null, null, watchlist = true, favourite = false, updatedAt = 0),
            ),
            pad, {}, {}, {}, {}, { _, _ -> }, {},
        )
    }

    private val played = listOf(
        PlaybackEntry("k1", "content://x", "Holiday in Lisbon", "Local file", 1_250_000, 3_600_000, false, 2),
        PlaybackEntry("k2", "https://x/y.mp4", "Conference keynote", "Link", 0, 2_400_000, true, 1),
    )

    @Test fun watch() = shot("watch") {
        WatchContent(
            WatchState(played.take(1), played.drop(1)), pad, {}, {}, {},
            sources = listOf(Triple("jellyfin", "Jellyfin", "me · 192.168.1.10:8096"), Triple("emby", "Emby", null), Triple("plex", "Plex", null), Triple("webdav", "WebDAV", null), Triple("smb", "Network folder", null)),
            playlistCount = 2,
        )
    }

    private val fakeSource = object : com.cinemora.app.core.data.sources.BrowsableSource {
        override val id = "jellyfin"
        override val title = "Jellyfin"
        override val status = kotlinx.coroutines.flow.MutableStateFlow<String?>("me · 192.168.1.10:8096")
        override suspend fun root() = listOf(
            com.cinemora.app.core.data.sources.SourceNode("1", "Films", true, com.cinemora.app.core.data.sources.NodeStyle.Row, detail = "Movies"),
            com.cinemora.app.core.data.sources.SourceNode("2", "Shows", true, com.cinemora.app.core.data.sources.NodeStyle.Row, detail = "Tvshows"),
        )
        override suspend fun children(node: com.cinemora.app.core.data.sources.SourceNode) = emptyList<com.cinemora.app.core.data.sources.SourceNode>()
        override suspend fun playable(node: com.cinemora.app.core.data.sources.SourceNode) = error("not used")
        override fun headersFor(url: String) = emptyMap<String, String>()
        override fun signOut() {}
    }

    @Test fun sourceFiles() = shot("source_files") {
        val vm = com.cinemora.app.feature.sources.SourceBrowserViewModel(fakeSource)
        com.cinemora.app.feature.sources.SourceBrowserContent(
            fakeSource,
            com.cinemora.app.feature.sources.SourceBrowserState(
                status = "me · nas.local\\Movies", stack = listOf(com.cinemora.app.core.data.sources.SourceNode("m", "Movies", true, com.cinemora.app.core.data.sources.NodeStyle.File)),
                items = listOf(
                    com.cinemora.app.core.data.sources.SourceNode("a", "Classics", true, com.cinemora.app.core.data.sources.NodeStyle.File),
                    com.cinemora.app.core.data.sources.SourceNode("b", "Heat (1995).mkv", false, com.cinemora.app.core.data.sources.NodeStyle.File, detail = "14.2 GB"),
                    com.cinemora.app.core.data.sources.SourceNode("c", "Arrival (2016).mp4", false, com.cinemora.app.core.data.sources.NodeStyle.File, detail = "4.1 GB"),
                ),
            ),
            pad, {}, vm,
        )
    }

    @Test fun plexSignIn() = shot("plex_signin") {
        val plex = com.cinemora.app.core.data.sources.Plex(okhttp3.OkHttpClient(), com.cinemora.app.core.security.MemorySecretStore())
        com.cinemora.app.feature.sources.SourceBrowserContent(plex, com.cinemora.app.feature.sources.SourceBrowserState(), pad, {}, com.cinemora.app.feature.sources.SourceBrowserViewModel(plex))
    }

    @Test fun smbSignIn() = shot("smb_signin") {
        val smb = com.cinemora.app.core.data.sources.Smb(com.cinemora.app.core.security.MemorySecretStore())
        com.cinemora.app.feature.sources.SourceBrowserContent(smb, com.cinemora.app.feature.sources.SourceBrowserState(), pad, {}, com.cinemora.app.feature.sources.SourceBrowserViewModel(smb))
    }

    @Test fun smbFindShares() = shot("smb_shares") {
        val smb = com.cinemora.app.core.data.sources.Smb(com.cinemora.app.core.security.MemorySecretStore())
        com.cinemora.app.feature.sources.SourceBrowserContent(
            smb, com.cinemora.app.feature.sources.SourceBrowserState(shares = listOf("Films", "Music", "TV Shows")), pad, {},
            com.cinemora.app.feature.sources.SourceBrowserViewModel(smb),
        )
    }

    @Test fun traktSetup() = shot("trakt_setup") {
        com.cinemora.app.feature.settings.TraktContent(com.cinemora.app.feature.settings.TraktState(), pad, {}, { _, _ -> }, {}, {}, {}, {}, {})
    }

    @Test fun traktCode() = shot("trakt_code") {
        com.cinemora.app.feature.settings.TraktContent(
            com.cinemora.app.feature.settings.TraktState(hasApp = true, code = com.cinemora.app.core.data.sync.TraktDeviceCode("d", "7F3K9QX2", "https://trakt.tv/activate", 5, Long.MAX_VALUE)),
            pad, {}, { _, _ -> }, {}, {}, {}, {}, {},
        )
    }

    @Test fun watchEmpty() = shot("watch_empty") { WatchContent(WatchState(), pad, {}, {}, {}) }

    @Test fun homeContinue() = shot("home_continue") {
        HomeContent(HomeUiState(HomeFeeds(loading = false, trendingMovies = movies), continueWatching = listOf(
            PlaybackEntry("tt1234567:1:2", "https://x", "Northern Lights · S1 E2 · The Signal", "Comet | RD", 1_083_000, 3_120_000, false, 3),
            PlaybackEntry("tt7654321", "https://y", "The Hunchback, Soul of Paris", "Comet | TB", 1_083_000, 6_374_000, false, 2),
        ) + played.take(1)), pad, {}, {}, {})
    }

    /** End-to-end image check: Coil + OkHttp fetch a poster through a redirect from a local server and draw it. */
    @Test fun artworkLoadsThroughRedirect() {
        val png = java.io.ByteArrayOutputStream().also { out ->
            val bmp = android.graphics.Bitmap.createBitmap(60, 90, android.graphics.Bitmap.Config.ARGB_8888)
            bmp.eraseColor(android.graphics.Color.rgb(200, 60, 40))
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }.toByteArray()
        val server = okhttp3.mockwebserver.MockWebServer()
        server.enqueue(okhttp3.mockwebserver.MockResponse().setResponseCode(302).setHeader("Location", "/real.png"))
        server.enqueue(okhttp3.mockwebserver.MockResponse().setHeader("Content-Type", "image/png").setBody(okio.Buffer().write(png)))
        server.start()
        try {
            val url = server.url("/poster/medium/tt1/img").toString()
            shot("artwork_loaded") {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.size(120.dp, 180.dp)) {
                    com.cinemora.app.core.design.components.Artwork(url, "Fallback", androidx.compose.ui.Modifier.size(120.dp, 180.dp))
                }
            }
            val first = server.takeRequest(10, java.util.concurrent.TimeUnit.SECONDS)
            val second = server.takeRequest(10, java.util.concurrent.TimeUnit.SECONDS)
            org.junit.Assert.assertNotNull("poster request not made", first)
            org.junit.Assert.assertNotNull("redirect not followed", second)
            org.junit.Assert.assertTrue("User-Agent should look like a browser", first!!.getHeader("User-Agent")!!.contains("Mozilla"))
            Thread.sleep(1500)
            compose.mainClock.advanceTimeBy(2_000)
            compose.waitForIdle()
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/artwork_loaded_after.png")
        } finally { server.shutdown() }
    }

    @Test fun libraryEmpty() = shot("library_empty") { LibraryContent(LibraryState(), pad, {}, {}, {}, {}) }

    @Test fun library() = shot("library") { LibraryContent(LibraryState(watchlist = movies.take(7)), pad, {}, {}, {}, {}) }

    @Test fun settings() = shot("settings") { SettingsContent(AppSettings(), "Cinemeta", "0.1.0", pad, {}, {}, {}, openSections = emptySet()) }

    private fun addon(n: Int, name: String, enabled: Boolean = true) = Addon(
        AddonEntry("https://addon$n.example/cfg/manifest.json", "", n, enabled, 0),
        AddonManifest("id$n", name, "1.$n.0", "Streams and catalogs for films and series.", null, listOf("movie", "series"), listOf("tt"),
            listOf(AddonResource("stream", null, null), AddonResource("catalog", null, null)), false),
    )

    @Test fun addons() = shot("addons") {
        AddonsContent(AddonsState(listOf(addon(1, "Community Streams"), addon(2, "Public Domain Films", enabled = false)), message = "Installed Public Domain Films"), pad, {}, { _, _ -> }, {}, { _, _ -> }, { _, _ -> })
    }

    @Test fun addonsEmpty() = shot("addons_empty") { AddonsContent(AddonsState(), pad, {}, { _, _ -> }, {}, { _, _ -> }, { _, _ -> }) }

    @Test fun debridSignIn() = shot("debrid_signin") { RealDebridContent(DebridScreenState(), pad, {}, {}, {}, {}, {}, {}, {}) }

    @Test fun debridCode() = shot("debrid_code") {
        RealDebridContent(DebridScreenState(code = DeviceCode("d", "XK4T9QPL", "https://real-debrid.com/device", 5, 0)), pad, {}, {}, {}, {}, {}, {}, {})
    }

    @Test fun debridConnected() = shot("debrid_connected") {
        RealDebridContent(DebridScreenState(account = DebridAccount.Connected(DebridUser("viewer", true, "2027-01-31", 120), false)), pad, {}, {}, {}, {}, {}, {}, {})
    }

    private fun stream(name: String, desc: String, url: String? = null, hash: String? = null) =
        AddonStream("Community Streams", name, desc, url, hash, null, null, null, null, emptyMap(), emptyList())

    @Composable private fun page(state: StreamsState, dv: Boolean = false) =
        StreamsContent(state, pad, {}, {}, {}, {}, {}, {}, {}, deviceSupportsDolbyVision = dv)

    @Test fun streamsBadges() = shot("streams_badges") {
        page(
            StreamsState(
                StreamTarget(TitleType.Series, "tt1:1:1", "Northern Lights · S1 E1 · Pilot", 1 to 1, "Northern Lights", "Pilot"),
                listOf(
                    AddonStreams("Torrentio", false, listOf(
                        stream("[TB⚡] Torrentio\n4k DV | HDR", "Northern.Lights.S01E01.2160p.UHD.BluRay.REMUX.DV.HDR10P.HEVC.TrueHD.Atmos.7.1-FraMeSToR\n💾 58.2 GB", url = "https://x/1"),
                        stream("[TB⚡] Torrentio\n4k DV", "Northern.Lights.S01E01.2160p.NF.WEB-DL.DDP5.1.DV.H.265\n💾 9.8 GB", url = "https://x/2"),
                        stream("[TB+] Torrentio\n1080p", "Northern.Lights.S01E01.1080p.AMZN.WEB-DL.DDP5.1.H.264\n💾 3.1 GB", url = "https://x/3"),
                    )),
                    AddonStreams("Comet", false, listOf(stream("Comet\n720p", "Northern.Lights.S01E01.720p.HDTV.x264.AAC 850 MB", hash = "c".repeat(40)))),
                ),
                debridName = "TorBox", cached = emptySet(),
            ),
        )
    }

    @Test fun streams() = shot("streams") { streamsSample() }

    @Test fun streamsLight() = shot("streams_light", dark = false) { streamsSample() }

    @Composable private fun streamsSample() {
        page(
            StreamsState(
                StreamTarget(TitleType.Series, "tt1:1:2", "Northern Lights · S1 E2 · The Signal", 1 to 2),
                listOf(
                    AddonStreams("Community Streams", false, listOf(
                        stream("CS\n1080p", "Northern.Lights.S01E02.1080p.WEB.mkv\n2.1 GB", url = "https://x"),
                        stream("CS\n4K", "Northern.Lights.S01E02.2160p.HDR.mkv\n8.4 GB", hash = "a".repeat(40)),
                    )),
                    AddonStreams("Public Domain Films", true),
                    AddonStreams("Archive", false, error = "Timed out"),
                ),
                debridName = null,
            ),
        )
    }

    @Test fun streamsNoAddons() = shot("streams_none") {
        page(StreamsState(StreamTarget(TitleType.Movie, "tt1", "The Long Night"), hasStreamAddons = false))
    }

    @Test fun settingsConnected() = shot("settings_streaming") {
        SettingsContent(AppSettings(), "Cinemeta", "0.3.0", pad, {}, {}, {}, debridStatus = "Connected as viewer", addonCount = 2, openSections = setOf("Streaming"))
    }

    @Test fun settingsPlayer() = shot("settings_player") {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.wrapContentHeight(androidx.compose.ui.Alignment.Top, unbounded = true).requiredHeight(3000.dp).offset(y = (-PLAYER_OFFSET).dp)) {
            SettingsContent(AppSettings(), "Cinemeta", "1.2.0", pad, {}, {}, {}, openSections = setOf("Player"))
        }
    }

    @Test fun settingsSound() = shot("settings_sound") {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.wrapContentHeight(androidx.compose.ui.Alignment.Top, unbounded = true).requiredHeight(3000.dp).offset(y = (-SOUND_OFFSET).dp)) {
            SettingsContent(AppSettings(audio = com.cinemora.app.core.data.settings.AudioPrefs(dialogue = true, eq = com.cinemora.app.core.data.settings.EqPreset.Movie, bass = 40)), "Cinemeta", "1.3.0", pad, {}, {}, {}, openSections = setOf("Sound"))
        }
    }

    @Test fun settingsSubtitles() = shot("settings_subtitles") {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.wrapContentHeight(androidx.compose.ui.Alignment.Top, unbounded = true).requiredHeight(3000.dp).offset(y = (-SUBS_OFFSET).dp)) {
            SettingsContent(
                AppSettings(subtitles = com.cinemora.app.core.data.settings.SubtitleStyle(
                    com.cinemora.app.core.data.settings.SubtitleSize.Large, com.cinemora.app.core.data.settings.SubtitleColor.Yellow,
                    com.cinemora.app.core.data.settings.SubtitleEdge.Box,
                )),
                "Cinemeta", "0.4.0", pad, {}, {}, {}, openSections = setOf("Subtitles"),
            )
        }
    }

    @Test fun streamsTorBox() = shot("streams_torbox") {
        val hash1 = "a".repeat(40); val hash2 = "b".repeat(40)
        page(
            StreamsState(
                StreamTarget(TitleType.Movie, "tt1", "A Talent for Murder"),
                listOf(AddonStreams("Comet | TB", false, listOf(
                    AddonStream("Comet | TB", "[TB🔄] Comet\nSync", "Sync debrid account library now.\nSelect this stream, then retry this title in a few seconds.", "https://c/sync", null, null, null, null, null, emptyMap(), emptyList()),
                    stream("[TB⚡] Comet\n2160p", "A.Talent.For.Murder.2026.2160p.WEB-DL.mkv\nhevc · HDR", url = "https://c/1"),
                    stream("Comet\n1080p", "A.Talent.For.Murder.2026.1080p.WEB-DL.mkv", hash = hash1),
                    stream("Comet\n720p", "A.Talent.For.Murder.2026.720p.WEB.mkv", hash = hash2),
                ))),
                debridName = "TorBox", cached = setOf(hash1), notice = "Synced. The list has been refreshed.",
            ),
        )
    }

    @Test fun torBox() = shot("torbox") { com.cinemora.app.feature.debrid.TorBoxContent(DebridScreenState(), pad, {}, {}, {}) }

    @Test fun torBoxConnected() = shot("torbox_connected") {
        com.cinemora.app.feature.debrid.TorBoxContent(DebridScreenState(account = DebridAccount.Connected(DebridUser("viewer@example.com", true, "2027-02-01", null, "Pro"), true)), pad, {}, {}, {})
    }

    @Test fun settingsBothDebrid() = shot("settings_both_debrid") {
        SettingsContent(AppSettings(preferredDebrid = "tb"), "Cinemeta", "0.5.0", pad, {}, {}, {},
            debridStatus = "Connected as viewer", torBoxStatus = "Connected as viewer@example.com", connectedDebrid = listOf("rd" to "Real-Debrid", "tb" to "TorBox", "pm" to "Premiumize"), premiumizeStatus = "Connected as Customer 1", addonCount = 3, openSections = setOf("Streaming"))
    }

    @Test fun homeAddonRows() = shot("home_addon_rows") {
        val cat = com.cinemora.app.core.data.addons.AddonCatalog("https://a/manifest.json", "Anime Hub", TitleType.Series, "top", "Top Anime", true)
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.offset(y = (-200).dp)) {
            HomeContent(
                HomeUiState(HomeFeeds(loading = false, topRated = movies), addonRows = listOf(com.cinemora.app.feature.home.AddonRow(cat, series))),
                pad, {}, {}, {},
            )
        }
    }

    @Test fun discoverAddons() = shot("discover_addons") {
        DiscoverContent(
            DiscoverState(type = TitleType.Series, catalog = com.cinemora.app.feature.discover.CatalogChoice("addon", "k", "Top Anime · Anime Hub")), BrowseState(items = series), listOf("Action", "Drama"), pad, {}, {}, {}, {}, {}, {},
            listOf(com.cinemora.app.core.data.addons.AddonCatalog("https://a/manifest.json", "Anime Hub", TitleType.Series, "top", "Top Anime", true),
                com.cinemora.app.core.data.addons.AddonCatalog("https://a/manifest.json", "Anime Hub", TitleType.Series, "new", "New Episodes", true)),
        )
    }

    // ---------- v0.7.0: TMDB, watched episodes, Continue Series ----------

    @Test @Config(qualifiers = "w411dp-h2300dp-xxhdpi") fun detailsTmdb() = shot("details_tmdb") {
        val t = series[0].copy(name = "Northern Lights")
        val eps = (1..6).map { Episode("tt11:1:$it", 1, it, "Chapter $it", "The crew follows a signal north.", null, "2024-03-0$it") }
        DetailsContent(
            DetailsState(
                loading = false,
                details = TitleDetails(t, "52 min", emptyList(), emptyList(), emptyList(), eps, null),
                extras = com.cinemora.app.core.data.metadata.TmdbExtras(
                    1,
                    cast = listOf("Ava Stone" to "Mara", "Noah Brandt" to "Eli", "Lena Ito" to "Captain Ro", "Sam Okafor" to "Dr. Hale").mapIndexed { i, (n, r) ->
                        com.cinemora.app.core.data.metadata.Person(i, n, r, null)
                    },
                    crew = listOf(com.cinemora.app.core.data.metadata.Person(9, "Mara Quinn", "Creator", null)),
                    recommendations = movies.take(6), similar = series.take(6),
                    seasons = listOf(com.cinemora.app.core.data.metadata.SeasonInfo(1, "Season 1", null, "Six strangers answer a distress call from the far north.", 6, "2024-03-01")),
                ),
                watched = setOf(1 to 1, 1 to 2),
                nextUp = com.cinemora.app.core.data.playback.NextUp.Pick(eps[2], resume = false),
            ),
            pad, {}, {}, {}, {}, { _, _ -> }, {},
        )
    }

    // ---------- Phase 15: tablets ----------

    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun tabletHome() = shot("tablet_home") {
        androidx.compose.foundation.layout.Row {
            com.cinemora.app.navigation.SideRail(com.cinemora.app.navigation.Tab.Home.route, androidx.navigation.compose.rememberNavController())
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) {
                HomeContent(
                    HomeUiState(HomeFeeds(loading = false, featured = movies.take(3), tonightsPick = series[0], trendingMovies = movies, trendingSeries = series, topRated = movies), watchlist = movies.take(4)),
                    PaddingValues(), {}, {}, {},
                )
            }
        }
    }

    @Test @Config(qualifiers = "w1280dp-h1400dp-land-xhdpi") fun tabletDetails() = shot("tablet_details") {
        val t = series[0].copy(name = "Northern Lights")
        val eps = (1..6).map { Episode("tt11:1:$it", 1, it, "Chapter $it", "The crew follows a signal north.", null, "2024-03-0$it") }
        DetailsContent(
            DetailsState(
                loading = false,
                details = TitleDetails(t, "52 min", emptyList(), emptyList(), emptyList(), eps, null),
                extras = com.cinemora.app.core.data.metadata.TmdbExtras(
                    1,
                    cast = listOf("Ava Stone" to "Mara", "Noah Brandt" to "Eli", "Lena Ito" to "Captain Ro", "Sam Okafor" to "Dr. Hale").mapIndexed { i, (n, r) ->
                        com.cinemora.app.core.data.metadata.Person(i, n, r, null)
                    },
                    crew = listOf(com.cinemora.app.core.data.metadata.Person(9, "Mara Quinn", "Creator", null), com.cinemora.app.core.data.metadata.Person(10, "Jon Vale", "Writer", null)),
                    recommendations = movies.take(6), similar = series.take(6),
                ),
                nextUp = com.cinemora.app.core.data.playback.NextUp.Pick(eps[2], resume = false),
            ),
            PaddingValues(), {}, {}, {}, {}, { _, _ -> }, {},
        )
    }

    @Test fun settingsDevice() = shot("settings_device") {
        val device = com.cinemora.app.core.connect.DeviceProfile(
            "id", "Galaxy S24", com.cinemora.app.core.connect.DeviceKind.Phone, listOf("HDR10", "HLG", "HDR10+"),
            listOf("HEVC", "AV1", "VP9"), pictureInPicture = true, externalScreen = null,
        )
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.wrapContentHeight(androidx.compose.ui.Alignment.Top, unbounded = true).requiredHeight(3000.dp).offset(y = (-DEVICE_OFFSET).dp)) {
            SettingsContent(AppSettings(), "Cinemeta", "1.7.0", PaddingValues(), {}, {}, {}, device = device, openSections = setOf("This device"))
        }
    }

    private fun personSample(): com.cinemora.app.core.data.metadata.PersonDetails {
        val credits = (movies.take(7) + series.take(3)).mapIndexed { i, t ->
            com.cinemora.app.core.data.metadata.PersonCredit(t, listOf("Mara", "Captain Ro", "Dr. Hale", "Eli")[i % 4], "Acting", t.year, 10.0 - i)
        } + com.cinemora.app.core.data.metadata.PersonCredit(movies[8], "Director", "Directing", movies[8].year, 1.0)
        return com.cinemora.app.core.data.metadata.PersonDetails(
            1, "Ava Stone", null, "Acting", "Ava Stone is an actor known for quiet, intense roles in independent cinema and prestige television. She trained in theatre before her screen debut and has since worked across three continents, choosing small, character-led stories.",
            "1958-04-12", "Dublin, Ireland", credits.map { it.title }.distinctBy { it.id }, deathday = "2021-09-30",
            filmography = com.cinemora.app.core.data.metadata.PersonFilter.merge(credits), knownFor = movies.take(6),
        )
    }

    @Test fun person() = shot("person") {
        com.cinemora.app.feature.person.PersonContent(com.cinemora.app.feature.person.PersonState(loading = false, person = personSample()), pad, {}, {}, {})
    }

    @Test fun personFilmography() = shot("person_filmography") {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.wrapContentHeight(androidx.compose.ui.Alignment.Top, unbounded = true).requiredHeight(2400.dp).offset(y = (-700).dp)) {
            com.cinemora.app.feature.person.PersonContent(com.cinemora.app.feature.person.PersonState(loading = false, person = personSample()), PaddingValues(), {}, {}, {})
        }
    }

    @Test fun detailsAgeRating() = shot("details_age") {
        val t = movies[0].copy(name = "Northern Lights")
        DetailsContent(
            DetailsState(
                loading = false,
                details = TitleDetails(t, "2h 12m", listOf("Ava Stone", "Noah Brandt"), listOf("Mara Quinn"), emptyList(), emptyList(), "abc"),
                extras = com.cinemora.app.core.data.metadata.TmdbExtras(
                    1, certification = com.cinemora.app.core.data.metadata.ContentRating("UA 16+", "IN", listOf("Violence", "Strong language")),
                ),
            ),
            pad, {}, {}, {}, {}, { _, _ -> }, {},
        )
    }

    @Test fun discoverBestOf() = shot("discover_best") {
        DiscoverContent(DiscoverState(year = "2010s", genre = "Drama"), BrowseState(items = movies), listOf("Action", "Drama"), pad, {}, {}, {}, {}, {}, {})
    }

    @Test fun tmdbSettings() = shot("tmdb") { com.cinemora.app.feature.settings.TmdbContent(com.cinemora.app.feature.settings.TmdbState(), pad, {}, {}, {}, {}) }

    @Test fun tmdbConnected() = shot("tmdb_connected") {
        com.cinemora.app.feature.settings.TmdbContent(com.cinemora.app.feature.settings.TmdbState(connected = true, message = "The key works"), pad, {}, {}, {}, {})
    }

    @Test fun homeUpNext() = shot("home_upnext") {
        val show = series[1].copy(name = "Paper Moons")
        val ep = Episode("tt12:2:4", 2, 4, "The Long Way Round", null, null, null)
        HomeContent(
            HomeUiState(
                HomeFeeds(loading = false, trendingMovies = movies),
                continueWatching = listOf(PlaybackEntry("tt1234567:1:2", "https://x", "Northern Lights · S1 E2 · The Signal", "Comet | RD", 1_083_000, 3_120_000, false, 3)),
                upNext = listOf(com.cinemora.app.feature.home.UpNext(show, ep, com.cinemora.app.feature.streams.StreamTarget.forEpisode(show, ep, listOf(ep)))),
                because = listOf(com.cinemora.app.feature.home.BecauseRow("Northern Lights", series.take(6))),
            ),
            pad, {}, {}, {},
        )
    }

    @Test fun discoverPeople() = shot("discover_people") {
        DiscoverContent(
            DiscoverState(query = "ava", movieResults = movies.take(3), languagesAvailable = true, people = listOf(
                com.cinemora.app.core.data.metadata.PersonResult(1, "Ava Stone", null, "Acting", "Northern Lights"),
                com.cinemora.app.core.data.metadata.PersonResult(2, "Ava Marsh", null, "Directing", null),
            )),
            BrowseState(), emptyList(), pad, {}, {}, {}, {}, {}, {},
        )
    }

    @Test fun discoverLanguages() = shot("discover_languages") {
        DiscoverContent(DiscoverState(languagesAvailable = true, genre = "Drama"), BrowseState(loading = true), listOf("Action", "Drama"), pad, {}, {}, {}, {}, {}, {})
    }

    // ---------- 1.8: TV, Cast, Connect ----------

    @Test @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi") fun tvHome() = shot("tv_home") {
        HomeContent(
            HomeUiState(HomeFeeds(loading = false, featured = movies.take(3), tonightsPick = series[0], trendingMovies = movies, trendingSeries = series, topRated = movies), watchlist = movies.take(4)),
            PaddingValues(), {}, {}, {},
        )
    }

    private val castNow = com.cinemora.app.core.cast.CastState("Living Room TV", "Northern Lights", "tt1", playing = true, buffering = false, positionMs = 2_412_000, durationMs = 7_860_000)

    @Test fun castController() = shot("cast_controller") {
        com.cinemora.app.feature.cast.CastController(castNow, 10_000, {}, {}, {}, {}, {})
    }

    @Test fun castMiniBar() = shot("cast_mini") {
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Bottom) {
            com.cinemora.app.feature.cast.CastMiniBar(castNow, {}, {})
        }
    }

    private fun connectUi(pairing: com.cinemora.app.core.connect.PairingState) = com.cinemora.app.feature.connect.ConnectUi(
        enabled = true, deviceName = "Galaxy S24", pairing = pairing,
        nearby = listOf(
            com.cinemora.app.core.connect.NearbyDevice("tv", "Living Room TV", java.net.InetAddress.getLoopbackAddress(), 1, paired = true),
            com.cinemora.app.core.connect.NearbyDevice("tab", "Galaxy Tab S9", java.net.InetAddress.getLoopbackAddress(), 1, paired = false),
        ),
        paired = listOf("tv" to "Living Room TV", "pc" to "Bedroom TV"),
    )

    @Composable private fun connect(ui: com.cinemora.app.feature.connect.ConnectUi) = com.cinemora.app.feature.connect.ConnectContent(
        ui, pad, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, { _, _, _, _, _ -> }, {}, {},
    )

    @Test fun connectScreen() = shot("connect") { connect(connectUi(com.cinemora.app.core.connect.PairingState.Off)) }

    @Test fun connectShowCode() = shot("connect_code") { connect(connectUi(com.cinemora.app.core.connect.PairingState.ShowCode("482913", "Galaxy Tab S9"))) }

    @Test fun connectTypeCode() = shot("connect_type_code") {
        connect(connectUi(com.cinemora.app.core.connect.PairingState.Off).copy(code = com.cinemora.app.feature.connect.CodeEntry("Living Room TV")))
    }

    @Test fun connectSyncFile() = shot("connect_sync_file") {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.wrapContentHeight(androidx.compose.ui.Alignment.Top, unbounded = true).requiredHeight(2000.dp).offset(y = (-560).dp)) {
            com.cinemora.app.feature.connect.ConnectContent(connectUi(com.cinemora.app.core.connect.PairingState.Off), PaddingValues(), {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, { _, _, _, _, _ -> }, {}, {})
        }
    }

    @Test fun remote() = shot("remote") {
        com.cinemora.app.feature.connect.RemoteContent(
            "Living Room TV",
            com.cinemora.app.core.connect.PlaybackSession("s", "tt1:1:4", "Torrentio", "Northern Lights · S1 E4 · The Signal", 1_520_000, 3_120_000, playing = true, deviceId = "tv", deviceName = "Living Room TV", updatedAt = 0),
            null, 10_000, {}, { _, _ -> },
        )
    }

    @Test fun handoffCard() = shot("handoff") {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background)) {
            com.cinemora.app.feature.connect.HandoffCard("Northern Lights · S1 E4", "Galaxy S24", {}, {})
        }
    }

    // ---------- 1.8.1 ----------

    @Test fun detailsRatingsFit() = shot("details_ratings_fit") {
        val t = series[0].copy(name = "Party Night")
        val r = { src: com.cinemora.app.core.data.metadata.RatingSource, v: Double, d: String -> com.cinemora.app.core.data.metadata.ExternalRating(src, v, d) }
        DetailsContent(
            DetailsState(
                loading = false,
                details = TitleDetails(t, "28 min", listOf("Ava Stone"), listOf("Mara Quinn"), emptyList(), emptyList(), "abc"),
                extras = com.cinemora.app.core.data.metadata.TmdbExtras(1, certification = com.cinemora.app.core.data.metadata.ContentRating("TV-MA", "US", listOf("Sexual content", "Drugs"))),
                ratings = listOf(r(com.cinemora.app.core.data.metadata.RatingSource.Imdb, 8.2, "8.2"), r(com.cinemora.app.core.data.metadata.RatingSource.Tmdb, 7.4, "74%"), r(com.cinemora.app.core.data.metadata.RatingSource.Tomatoes, 93.0, "93%"), r(com.cinemora.app.core.data.metadata.RatingSource.Audience, 90.0, "90%"), r(com.cinemora.app.core.data.metadata.RatingSource.Metacritic, 78.0, "78")),
            ),
            pad, {}, {}, {}, {}, { _, _ -> }, {},
        )
    }

    @Test fun detailsEpisodesScrolled() {
        compose.setContent { CinemoraTheme(ThemeMode.Obsidian, Accent.Signature) { detailsSample() } }
        compose.onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction())[0].performScrollToIndex(2)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/details_episodes.png")
    }
}
