package com.cinemora.app

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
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
import com.github.takahirom.roborazzi.captureRoboImage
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
        compose.setContent { CinemoraTheme(if (dark) ThemeMode.Dark else ThemeMode.Light, Accent.Gold) { content() } }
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
        DiscoverContent(DiscoverState(), listOf("Action", "Adventure", "Animation", "Comedy", "Crime", "Drama", "Fantasy", "Horror", "Mystery", "Romance", "Sci-Fi", "Thriller"), pad, {}, {}, {}, {})
    }

    @Test fun discoverSearch() = shot("discover_search") {
        DiscoverContent(DiscoverState(query = "night", movieResults = movies.take(5), seriesResults = series.take(3)), emptyList(), pad, {}, {}, {}, {})
    }

    @Test fun browse() = shot("browse") { BrowseContent("Something thrilling", BrowseState(items = movies + series), pad, {}, {}, {}, {}) }

    @Test fun details() = shot("details") {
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

    @Test fun watch() = shot("watch") { WatchContent(pad) {} }

    @Test fun libraryEmpty() = shot("library_empty") { LibraryContent(LibraryState(), pad, {}, {}, {}, {}) }

    @Test fun library() = shot("library") { LibraryContent(LibraryState(watchlist = movies.take(7)), pad, {}, {}, {}, {}) }

    @Test fun settings() = shot("settings") { SettingsContent(AppSettings(), "Cinemeta", "0.1.0", pad, {}, {}, {}) }
}
