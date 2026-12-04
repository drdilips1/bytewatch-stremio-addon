package com.cinemora.app.navigation

import android.net.Uri
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.cinemora.app.feature.person.PersonContent
import com.cinemora.app.feature.person.PersonViewModel
import com.cinemora.app.feature.settings.TmdbContent
import com.cinemora.app.feature.settings.TmdbViewModel
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.cinemora.app.container
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.cinemora.app.core.data.debrid.DebridAccount
import com.cinemora.app.feature.addons.AddonsContent
import com.cinemora.app.feature.addons.AddonsViewModel
import com.cinemora.app.feature.debrid.RealDebridContent
import com.cinemora.app.feature.debrid.RealDebridViewModel
import com.cinemora.app.feature.debrid.TorBoxContent
import com.cinemora.app.feature.debrid.TorBoxViewModel
import com.cinemora.app.feature.streams.StreamEvent
import com.cinemora.app.feature.streams.StreamsContent
import com.cinemora.app.core.player.DolbyVisionFallbackRenderer
import com.cinemora.app.feature.streams.StreamsViewModel
import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleType
import com.cinemora.app.feature.details.DetailsContent
import com.cinemora.app.feature.details.DetailsViewModel
import com.cinemora.app.feature.discover.BrowseContent
import com.cinemora.app.feature.discover.BrowseSpec
import com.cinemora.app.feature.discover.BrowseViewModel
import com.cinemora.app.feature.discover.DiscoverContent
import com.cinemora.app.feature.discover.DiscoverViewModel
import com.cinemora.app.feature.home.HomeContent
import com.cinemora.app.feature.home.HomeViewModel
import com.cinemora.app.feature.library.LibraryContent
import com.cinemora.app.feature.library.LibraryViewModel
import com.cinemora.app.feature.settings.SettingsContent
import com.cinemora.app.feature.settings.SettingsViewModel
import com.cinemora.app.feature.watch.WatchContent
import com.cinemora.app.feature.watch.WatchViewModel
import com.cinemora.app.feature.watch.toPlayable
import com.cinemora.app.core.player.Playable
import com.cinemora.app.core.player.PlayerActivity

enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    Home("home", "Home", Icons.Filled.Home),
    Discover("discover", "Discover", Icons.Filled.Search),
    Watch("watch", "Watch", Icons.Filled.PlayArrow),
    Library("library", "Library", Icons.AutoMirrored.Filled.List),
    Settings("settings", "Settings", Icons.Filled.Settings),
}

private fun detailsRoute(t: Title) = "details/${t.type.key}/${Uri.encode(t.id)}"
private fun browseRoute(b: BrowseSpec) = "browse/${b.type.key}/${b.kind}/${Uri.encode(b.value.ifEmpty { "-" })}"

/** Screens with full-bleed artwork at the top, which need light status-bar icons whatever the theme. */
fun isArtworkScreen(route: String?) = route == Tab.Home.route || route?.startsWith("details/") == true || route == "streams"

@Composable
fun CinemoraNav(version: String, onRouteChange: (String?) -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    LaunchedEffect(route) { onRouteChange(route) }
    val showBar = Tab.entries.any { it.route == route }
    val container = LocalContext.current.container
    val uri = LocalUriHandler.current
    val open: (Title) -> Unit = { nav.navigate(detailsRoute(it)) }
    val browse: (BrowseSpec) -> Unit = { nav.navigate(browseRoute(it)) }
    val context = LocalContext.current
    val play: (Playable) -> Unit = { PlayerActivity.start(context, it) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0.dp),
        bottomBar = { if (showBar) BottomBar(route, nav) },
    ) { scaffoldPadding ->
        val padding = if (showBar) scaffoldPadding else WindowInsets.navigationBars.asPaddingValues()
        NavHost(
            nav, startDestination = Tab.Home.route,
            enterTransition = { fadeIn(tween(220)) }, exitTransition = { fadeOut(tween(160)) },
            popEnterTransition = { fadeIn(tween(220)) }, popExitTransition = { fadeOut(tween(160)) },
        ) {
            composable(Tab.Home.route) {
                val vm = viewModel { HomeViewModel(container.metadata, container.library, container.playback, container.addons, container.tmdb) }
                val state by vm.state.collectAsStateWithLifecycle()
                // Owned by this entry so the stream page (pushed on top) shares it, as from a title page.
                val streamsVm = viewModel { StreamsViewModel(container.addons, container.debrid, container.settings) }
                HomeContent(
                    state, padding, open, vm::toggleWatchlist, vm::refresh, onPlay = { play(it.toPlayable()) },
                    onUpNext = { streamsVm.open(it.target); nav.navigate("streams") },
                )
            }
            composable(Tab.Discover.route) {
                val vm = viewModel { DiscoverViewModel(container.metadata, container.tmdb) }
                val state by vm.state.collectAsStateWithLifecycle()
                val catalogs by container.addons.catalogs.collectAsStateWithLifecycle(emptyList())
                DiscoverContent(state, vm.genres, padding, vm::setQuery, vm::setType, browse, open, catalogs, onPerson = { nav.navigate("person/$it") })
            }
            composable(Tab.Watch.route) {
                val vm = viewModel { WatchViewModel(container.playback) }
                val state by vm.state.collectAsStateWithLifecycle()
                WatchContent(state, padding, play, vm::remove) { switchTab(nav, Tab.Discover) }
            }
            composable(Tab.Library.route) {
                val vm = viewModel { LibraryViewModel(container.library) }
                val state by vm.state.collectAsStateWithLifecycle()
                LibraryContent(state, padding, vm::setShelf, vm::setFilter, open) { switchTab(nav, Tab.Discover) }
            }
            composable(Tab.Settings.route) {
                val vm = viewModel { SettingsViewModel(container.settings, container.library, container.playback, container.http) }
                val state by vm.state.collectAsStateWithLifecycle()
                val diagnostic by vm.diagnostic.collectAsStateWithLifecycle()
                val account by container.realDebrid.account.collectAsStateWithLifecycle()
                val tbAccount by container.torBox.account.collectAsStateWithLifecycle()
                val tmdbConnected by container.tmdb.connected.collectAsStateWithLifecycle()
                val addons by container.addons.addons.collectAsStateWithLifecycle(emptyList())
                SettingsContent(
                    state, container.metadata.name, version, padding, vm::setTheme, vm::setAccent, vm::clearLibrary,
                    vm::clearHistory, diagnostic, vm::testImages, vm::dismissDiagnostic,
                    debridStatus = when (val a = account) {
                        is DebridAccount.Connected -> a.user?.let { "Connected as ${it.username}" } ?: "Connected"
                        DebridAccount.Disconnected -> "Not connected"
                    },
                    torBoxStatus = when (val a = tbAccount) {
                        is DebridAccount.Connected -> a.user?.let { "Connected as ${it.username}" } ?: "Connected"
                        DebridAccount.Disconnected -> "Not connected"
                    },
                    onTorBox = { nav.navigate("torbox") },
                    bothDebridConnected = account is DebridAccount.Connected && tbAccount is DebridAccount.Connected,
                    onPreferredDebrid = vm::setPreferredDebrid,
                    addonCount = addons.size,
                    onDebrid = { nav.navigate("debrid") },
                    onAddons = { nav.navigate("addons") },
                    onSubtitles = vm::setSubtitles,
                    tmdbConnected = tmdbConnected,
                    onTmdb = { nav.navigate("tmdb") },
                )
            }
            composable("details/{type}/{id}") { e ->
                val type = TitleType.from(e.arguments?.getString("type").orEmpty())
                val id = e.arguments?.getString("id").orEmpty()
                val vm = viewModel { DetailsViewModel(container.metadata, container.library, type, id, container.addons, container.tmdb, container.playback) }
                val state by vm.state.collectAsStateWithLifecycle()
                // Owned by the details entry so the stream page (pushed on top) can share it.
                val streamsVm = viewModel { StreamsViewModel(container.addons, container.debrid, container.settings) }
                DetailsContent(
                    state, padding, onBack = { nav.popBackStack() }, onRetry = vm::load,
                    onToggleWatchlist = vm::toggleWatchlist, onToggleFavourite = vm::toggleFavourite,
                    onGenre = { t, g -> browse(BrowseSpec(t, "genre", g)) },
                    onTrailer = { yt -> uri.openUri("https://www.youtube.com/watch?v=$yt") },
                    onPlay = { target -> streamsVm.open(target); nav.navigate("streams") },
                    onPerson = { nav.navigate("person/$it") },
                    onOpen = open,
                    onToggleWatched = vm::toggleWatched,
                )
            }
            composable("person/{id}") { e ->
                val pid = e.arguments?.getString("id")?.toIntOrNull() ?: 0
                val vm = viewModel { PersonViewModel(container.tmdb, pid) }
                val state by vm.state.collectAsStateWithLifecycle()
                PersonContent(state, padding, { nav.popBackStack() }, vm::load, open)
            }
            composable("tmdb") {
                val vm = viewModel { TmdbViewModel(container.tmdb) }
                val state by vm.state.collectAsStateWithLifecycle()
                TmdbContent(state, padding, { nav.popBackStack() }, vm::connect, vm::test, vm::remove)
            }
            composable("streams") { e ->
                val owner = remember(e) { nav.previousBackStackEntry }
                if (owner == null) { LaunchedEffect(Unit) { nav.popBackStack() }; return@composable }
                val streamsVm = viewModel(owner) { StreamsViewModel(container.addons, container.debrid, container.settings) }
                val streams by streamsVm.state.collectAsStateWithLifecycle()
                // "Next episode" in the player comes back here and opens that episode's streams (the user still picks one).
                val playerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
                    if (r.resultCode == PlayerActivity.RESULT_NEXT) streamsVm.state.value.target?.next()?.let { streamsVm.open(it) }
                }
                LaunchedEffect(streamsVm) {
                    streamsVm.events.collect { ev ->
                        when (ev) {
                            is StreamEvent.Play -> playerLauncher.launch(PlayerActivity.intent(context, ev.playable))
                            is StreamEvent.Open -> runCatching { uri.openUri(ev.url) }
                        }
                    }
                }
                StreamsContent(
                    streams, padding,
                    onBack = { nav.popBackStack() },
                    onPick = streamsVm::pick, onFilter = streamsVm::setFilter, onRefresh = streamsVm::refresh,
                    onCancelResolve = streamsVm::cancelResolve,
                    onManageAddons = { nav.navigate("addons") },
                    onConnectDebrid = { nav.navigate("debrid") },
                    deviceSupportsDolbyVision = DolbyVisionFallbackRenderer.deviceSupportsDolbyVision,
                )
            }
            composable("addons") {
                val vm = viewModel { AddonsViewModel(container.addons) }
                val state by vm.state.collectAsStateWithLifecycle()
                AddonsContent(state, padding, { nav.popBackStack() }, vm::install, vm::remove, vm::setEnabled, vm::move)
            }
            composable("debrid") {
                val vm = viewModel { RealDebridViewModel(container.realDebrid) }
                val state by vm.state.collectAsStateWithLifecycle()
                val clipboard = LocalClipboardManager.current
                RealDebridContent(
                    state, padding, { nav.popBackStack() }, vm::startLogin, vm::cancelLogin,
                    onOpenUrl = { runCatching { uri.openUri(it) } },
                    onCopy = { clipboard.setText(AnnotatedString(it)) },
                    onUseToken = vm::useToken, onSignOut = vm::signOut,
                )
            }
            composable("torbox") {
                val vm = viewModel { TorBoxViewModel(container.torBox) }
                val state by vm.state.collectAsStateWithLifecycle()
                TorBoxContent(state, padding, { nav.popBackStack() }, vm::connect, vm::signOut)
            }
            composable("browse/{type}/{kind}/{value}") { e ->
                val spec = BrowseSpec(
                    TitleType.from(e.arguments?.getString("type").orEmpty()),
                    e.arguments?.getString("kind").orEmpty(),
                    e.arguments?.getString("value").orEmpty().let { if (it == "-") "" else it },
                )
                val vm = viewModel { BrowseViewModel(container.metadata, spec, container.addons, container.tmdb) }
                val state by vm.state.collectAsStateWithLifecycle()
                BrowseContent(spec.title, state, padding, { nav.popBackStack() }, open, vm::loadMore, vm::loadMore)
            }
        }
    }
}

private fun switchTab(nav: NavHostController, tab: Tab) {
    nav.navigate(tab.route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun BottomBar(route: String?, nav: NavHostController) {
    val c = MaterialTheme.colorScheme
    NavigationBar(containerColor = c.surface.copy(alpha = 0.97f), tonalElevation = 0.dp) {
        Tab.entries.forEach { tab ->
            NavigationBarItem(
                selected = route == tab.route,
                onClick = { if (route != tab.route) switchTab(nav, tab) },
                icon = { Icon(tab.icon, null) },
                label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = c.primary, selectedTextColor = c.primary,
                    indicatorColor = c.primary.copy(alpha = 0.14f),
                    unselectedIconColor = c.onSurfaceVariant, unselectedTextColor = c.onSurfaceVariant,
                ),
            )
        }
    }
}

@Suppress("unused")
private val NoPadding = PaddingValues(0.dp)
