package com.cinemora.app.navigation

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.CompositionLocalProvider
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import com.cinemora.app.core.design.components.LocalNavScope
import com.cinemora.app.core.design.components.LocalSharedScope
import com.cinemora.app.core.design.components.SharedArt
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import kotlinx.coroutines.flow.first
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

enum class Tab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    Home("home", "Home", Icons.Outlined.Home, Icons.Filled.Home),
    Discover("discover", "Discover", Icons.Outlined.Search, Icons.Filled.Search),
    Watch("watch", "Watch", Icons.Outlined.PlayArrow, Icons.Filled.PlayArrow),
    Library("library", "Library", Icons.AutoMirrored.Outlined.List, Icons.AutoMirrored.Filled.List),
    Settings("settings", "Settings", Icons.Outlined.Settings, Icons.Filled.Settings),
}

private fun detailsRoute(t: Title) = "details/${t.type.key}/${Uri.encode(t.id)}"
private fun browseRoute(b: BrowseSpec) = "browse/${b.type.key}/${b.kind}/${Uri.encode(b.value.ifEmpty { "-" })}"

/** Screens with full-bleed artwork at the top, which need light status-bar icons whatever the theme. */
fun isArtworkScreen(route: String?) = route == Tab.Home.route || route?.startsWith("details/") == true || route == "streams"

@OptIn(ExperimentalSharedTransitionApi::class)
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

    // Tablets and wide screens get a side rail instead of the bottom bar, so posters use the full height.
    val rail = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= RAIL_MIN_WIDTH_DP
    // Chromecast: a mini bar while casting, the full controls on tap.
    val castState by container.cast.state.collectAsStateWithLifecycle()
    var castOpen by remember { mutableStateOf(false) }
    val appSettings by container.settings.settings.collectAsStateWithLifecycle(com.cinemora.app.core.data.settings.AppSettings())
    if (castState != null) LaunchedEffect(castOpen) { while (true) { container.cast.refresh(); kotlinx.coroutines.delay(if (castOpen) 1_000 else 5_000) } }
    if (castState == null) castOpen = false
    Box(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    if (rail && showBar) SideRail(route, nav)
    Scaffold(
        modifier = Modifier.weight(1f),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0.dp),
        bottomBar = {
            Column {
                castState?.let { cs -> com.cinemora.app.feature.cast.CastMiniBar(cs, onOpen = { castOpen = true }, onToggle = container.cast::togglePlay) }
                if (showBar && !rail) BottomBar(route, nav)
            }
        },
    ) { scaffoldPadding ->
        val padding = if (showBar) scaffoldPadding else WindowInsets.navigationBars.asPaddingValues()
        SharedTransitionLayout {
        CompositionLocalProvider(LocalSharedScope provides this) {
        NavHost(
            nav, startDestination = Tab.Home.route,
            enterTransition = { fadeIn(tween(320, easing = FastOutSlowInEasing)) }, exitTransition = { fadeOut(tween(200)) },
            popEnterTransition = { fadeIn(tween(320, easing = FastOutSlowInEasing)) }, popExitTransition = { fadeOut(tween(200)) },
        ) {
            screen(Tab.Home.route) {
                val vm = viewModel { HomeViewModel(container.metadata, container.library, container.playback, container.addons, container.tmdb) }
                val state by vm.state.collectAsStateWithLifecycle()
                // Owned by this entry so the stream page (pushed on top) shares it, as from a title page.
                val streamsVm = viewModel { StreamsViewModel(container.addons, container.debrid, container.settings, container.streamPrefetch) }
                val homeStreams by streamsVm.state.collectAsStateWithLifecycle()
                StreamHost(streamsVm, onShowList = { nav.navigate("streams") })
                CompositionLocalProvider(com.cinemora.app.feature.streams.LocalStartingId provides homeStreams.starting) {
                    HomeContent(
                        state, padding, open, vm::toggleWatchlist, vm::refresh, onPlay = { play(it.toPlayable()) },
                        onUpNext = { streamsVm.autoPlay(it.target) },
                        onWatch = { t ->
                            if (homeStreams.starting == t.id) streamsVm.cancelAuto()
                            else streamsVm.autoPlay(com.cinemora.app.feature.streams.StreamTarget.forMovie(t))
                        },
                    )
                }
            }
            screen(Tab.Discover.route) {
                val vm = viewModel { DiscoverViewModel(container.metadata, container.tmdb, container.addons, container.settings, seenTitles(container)) }
                val state by vm.state.collectAsStateWithLifecycle()
                val results by vm.results.collectAsStateWithLifecycle()
                val catalogs by container.addons.catalogs.collectAsStateWithLifecycle(emptyList())
                DiscoverContent(
                    state, results, vm.genres, padding, vm::setQuery, vm::setType, vm::setCatalog, vm::setGenre, vm::loadMore, open, catalogs,
                    onPerson = { nav.navigate("person/$it") }, onRegion = vm::setRegion, onYear = vm::setYear,
                )
            }
            screen(Tab.Watch.route) {
                val vm = viewModel { WatchViewModel(container.playback) }
                val state by vm.state.collectAsStateWithLifecycle()
                val playlists by container.playlists.playlists.collectAsStateWithLifecycle()
                val sourceTiles = container.sources.sources.map { src ->
                    val st by src.status.collectAsStateWithLifecycle()
                    Triple(src.id, src.title, st)
                }
                WatchContent(
                    state, padding, play, vm::remove, { switchTab(nav, Tab.Discover) },
                    sources = sourceTiles, playlistCount = playlists.size,
                    onSource = { nav.navigate("source/$it") }, onPlaylists = { nav.navigate("playlists") },
                )
            }
            screen(Tab.Library.route) {
                val vm = viewModel { LibraryViewModel(container.library) }
                val state by vm.state.collectAsStateWithLifecycle()
                LibraryContent(state, padding, vm::setShelf, vm::setFilter, open) { switchTab(nav, Tab.Discover) }
            }
            screen(Tab.Settings.route) {
                val vm = viewModel { SettingsViewModel(container.settings, container.library, container.playback, container.http, container.backup) }
                val traktUser by container.trakt.user.collectAsStateWithLifecycle()
                val backupMessage by vm.backupMessage.collectAsStateWithLifecycle()
                val resolver = androidx.compose.ui.platform.LocalContext.current.contentResolver
                val state by vm.state.collectAsStateWithLifecycle()
                val diagnostic by vm.diagnostic.collectAsStateWithLifecycle()
                val account by container.realDebrid.account.collectAsStateWithLifecycle()
                val tbAccount by container.torBox.account.collectAsStateWithLifecycle()
                val adAccount by container.allDebrid.account.collectAsStateWithLifecycle()
                val pmAccount by container.premiumize.account.collectAsStateWithLifecycle()
                val tmdbConnected by container.tmdb.connected.collectAsStateWithLifecycle()
                val mdbConnected by container.mdbList.connected.collectAsStateWithLifecycle()
                val osConnected by container.openSubtitles.connected.collectAsStateWithLifecycle()
                val addons by container.addons.addons.collectAsStateWithLifecycle(emptyList())
                val device by androidx.compose.runtime.produceState<com.cinemora.app.core.connect.DeviceProfile?>(null) {
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.cinemora.app.core.connect.DeviceProfile.read(context) }
                }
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
                    allDebridStatus = adAccount.statusLine(),
                    onAllDebrid = { nav.navigate("alldebrid") },
                    premiumizeStatus = pmAccount.statusLine(),
                    onPremiumize = { nav.navigate("premiumize") },
                    connectedDebrid = listOf(account to ("rd" to "Real-Debrid"), tbAccount to ("tb" to "TorBox"), adAccount to ("ad" to "AllDebrid"), pmAccount to ("pm" to "Premiumize"))
                        .filter { it.first is DebridAccount.Connected }.map { it.second },
                    onPreferredDebrid = vm::setPreferredDebrid,
                    addonCount = addons.size,
                    onDebrid = { nav.navigate("debrid") },
                    onAddons = { nav.navigate("addons") },
                    onSubtitles = vm::setSubtitles,
                    tmdbConnected = tmdbConnected,
                    mdbListConnected = mdbConnected,
                    onMdbList = { nav.navigate("mdblist") },
                    onTmdb = { nav.navigate("tmdb") },
                    onAudioLanguages = vm::setAudioLanguages,
                    onAutoSubtitles = vm::setAutoSubtitles,
                    openSubtitlesConnected = osConnected,
                    onOpenSubtitles = { nav.navigate("opensubtitles") },
                    onPlayer = vm::setPlayer,
                    onAudio = vm::setAudio,
                    traktUser = traktUser,
                    onTrakt = { nav.navigate("trakt") },
                    onConnect = { nav.navigate("connect") },
                    onBackup = { uri, include -> vm.backupTo(resolver, uri, include) },
                    onRestore = { uri -> vm.restoreFrom(resolver, uri) },
                    backupMessage = backupMessage,
                    onDismissBackupMessage = vm::dismissBackupMessage,
                    device = device,
                )
            }
            screen("details/{type}/{id}") { e ->
                val type = TitleType.from(e.arguments?.getString("type").orEmpty())
                val id = e.arguments?.getString("id").orEmpty()
                val vm = viewModel { DetailsViewModel(container.metadata, container.library, type, id, container.addons, container.tmdb, container.playback, container.mdbList, container.traktSync) }
                val state by vm.state.collectAsStateWithLifecycle()
                // Owned by the details entry so the stream page (pushed on top) can share it.
                val streamsVm = viewModel { StreamsViewModel(container.addons, container.debrid, container.settings, container.streamPrefetch) }
                val appSettings by container.settings.settings.collectAsStateWithLifecycle(null)
                val detailStreams by streamsVm.state.collectAsStateWithLifecycle()
                StreamHost(streamsVm, onShowList = { nav.navigate("streams") })
                DetailsContent(
                    state, padding, onBack = { nav.popBackStack() }, onRetry = vm::load,
                    onToggleWatchlist = vm::toggleWatchlist, onToggleFavourite = vm::toggleFavourite,
                    onGenre = { t, g -> browse(BrowseSpec(t, "genre", g)) },
                    onTrailer = { yt -> uri.openUri("https://www.youtube.com/watch?v=$yt") },
                    onPlay = { target -> if (detailStreams.starting == target.videoId) streamsVm.cancelAuto() else streamsVm.autoPlay(target) },
                    startingId = detailStreams.starting,
                    onPrefetch = streamsVm::prefetch,
                    onSources = { target -> streamsVm.open(target); nav.navigate("streams") },
                    onPerson = { nav.navigate("person/$it") },
                    onOpen = open,
                    onToggleWatched = vm::toggleWatched,
                    sharedKey = SharedArt.key(id),
                )
            }
            screen("person/{id}") { e ->
                val pid = e.arguments?.getString("id")?.toIntOrNull() ?: 0
                val vm = viewModel { PersonViewModel(container.tmdb, pid) }
                val state by vm.state.collectAsStateWithLifecycle()
                PersonContent(state, padding, { nav.popBackStack() }, vm::load, open)
            }
            screen("tmdb") {
                val vm = viewModel { TmdbViewModel(container.tmdb) }
                val state by vm.state.collectAsStateWithLifecycle()
                TmdbContent(state, padding, { nav.popBackStack() }, vm::connect, vm::test, vm::remove)
            }
            screen("source/{id}") { e ->
                val src = container.sources.byId(e.arguments?.getString("id").orEmpty())
                if (src == null) { LaunchedEffect(Unit) { nav.popBackStack() }; return@screen }
                val vm = viewModel(key = "source-${src.id}") { com.cinemora.app.feature.sources.SourceBrowserViewModel(src) }
                val state by vm.state.collectAsStateWithLifecycle()
                androidx.activity.compose.BackHandler(enabled = state.stack.isNotEmpty()) { vm.back() }
                LaunchedEffect(vm) {
                    vm.events.collect { ev ->
                        when (ev) {
                            is com.cinemora.app.feature.sources.SourceEvent.Play -> play(ev.playable)
                            is com.cinemora.app.feature.sources.SourceEvent.OpenUrl -> runCatching { uri.openUri(ev.url) }
                        }
                    }
                }
                com.cinemora.app.feature.sources.SourceBrowserContent(src, state, padding, { if (!vm.back()) nav.popBackStack() }, vm)
            }
            screen("playlists") {
                val vm = viewModel { com.cinemora.app.feature.sources.PlaylistsViewModel(container.playlists, container.epg) }
                val state by vm.state.collectAsStateWithLifecycle()
                androidx.activity.compose.BackHandler(enabled = state.open != null) { vm.back() }
                com.cinemora.app.feature.sources.PlaylistsContent(
                    state, padding, { if (!vm.back()) nav.popBackStack() }, vm::add, vm::remove, vm::open, vm::setQuery,
                    { e -> play(vm.playable(e)) }, onGuide = vm::loadGuide,
                )
            }
            screen("connect") {
                val vm = viewModel { com.cinemora.app.feature.connect.ConnectViewModel(container.connect, container.syncFile) }
                val local by vm.local.collectAsStateWithLifecycle()
                val c = container.connect
                val enabled by c.enabled.collectAsStateWithLifecycle()
                val pairing by c.pairing.collectAsStateWithLifecycle()
                val nearby by c.nearby.collectAsStateWithLifecycle()
                val paired by c.paired.collectAsStateWithLifecycle()
                com.cinemora.app.feature.connect.ConnectContent(
                    local.copy(enabled = enabled, deviceName = c.identity.name, pairing = pairing, nearby = nearby, paired = paired),
                    padding, { nav.popBackStack() }, c::setEnabled, c::openPairing, c::closePairing, vm::pair, vm::submitCode, vm::cancelCode,
                    onRemote = { nav.navigate("remote/${Uri.encode(it)}") }, onSync = vm::sync, onForget = c::forget,
                    onSetUpFile = vm::setUpFile, onSyncFile = vm::syncFileNow, onTurnOffFile = vm::turnOffFile,
                )
            }
            screen("remote/{id}") { e ->
                val id = e.arguments?.getString("id").orEmpty()
                val vm = viewModel { com.cinemora.app.feature.connect.RemoteViewModel(container.connect, id) }
                val ui by vm.ui.collectAsStateWithLifecycle()
                val st by container.settings.settings.collectAsStateWithLifecycle(com.cinemora.app.core.data.settings.AppSettings())
                com.cinemora.app.feature.connect.RemoteContent(vm.name, ui.session, ui.error, st.player.seekStepSec * 1000L, { nav.popBackStack() }, vm::command)
            }
            screen("trakt") {
                val vm = viewModel { com.cinemora.app.feature.settings.TraktViewModel(container.trakt, container.traktSync) }
                val state by vm.state.collectAsStateWithLifecycle()
                com.cinemora.app.feature.settings.TraktContent(state, padding, { nav.popBackStack() }, vm::saveApp, vm::signIn, vm::cancelSignIn, vm::importNow, vm::signOut, vm::forgetApp)
            }
            screen("opensubtitles") {
                val vm = viewModel { com.cinemora.app.feature.settings.OpenSubtitlesViewModel(container.openSubtitles) }
                val state by vm.state.collectAsStateWithLifecycle()
                com.cinemora.app.feature.settings.OpenSubtitlesContent(state, padding, { nav.popBackStack() }, vm::connect, vm::test, vm::remove)
            }
            screen("mdblist") {
                val vm = viewModel { com.cinemora.app.feature.settings.MdbListViewModel(container.mdbList) }
                val state by vm.state.collectAsStateWithLifecycle()
                com.cinemora.app.feature.settings.MdbListContent(state, padding, { nav.popBackStack() }, vm::connect, vm::test, vm::remove)
            }
            screen("streams") { e ->
                val owner = remember(e) { nav.previousBackStackEntry }
                if (owner == null) { LaunchedEffect(Unit) { nav.popBackStack() }; return@screen }
                val streamsVm = viewModel(owner) { StreamsViewModel(container.addons, container.debrid, container.settings, container.streamPrefetch) }
                streamsVm.deviceSupportsDolbyVision = DolbyVisionFallbackRenderer.deviceSupportsDolbyVision
                val streams by streamsVm.state.collectAsStateWithLifecycle()
                StreamHost(streamsVm, onShowList = {})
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
            screen("addons") {
                val vm = viewModel { AddonsViewModel(container.addons) }
                val state by vm.state.collectAsStateWithLifecycle()
                AddonsContent(state, padding, { nav.popBackStack() }, vm::install, vm::remove, vm::setEnabled, vm::move)
            }
            screen("debrid") {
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
            screen("torbox") {
                val vm = viewModel { TorBoxViewModel(container.torBox) }
                val state by vm.state.collectAsStateWithLifecycle()
                TorBoxContent(state, padding, { nav.popBackStack() }, vm::connect, vm::signOut)
            }
            screen("alldebrid") {
                val vm = viewModel { com.cinemora.app.feature.debrid.AllDebridViewModel(container.allDebrid) }
                val state by vm.state.collectAsStateWithLifecycle()
                com.cinemora.app.feature.debrid.AllDebridContent(
                    state, padding, { nav.popBackStack() },
                    onStartPin = { vm.startPin { url -> runCatching { uri.openUri(url) } } }, onCancelPin = vm::cancelPin,
                    onConnect = vm::connect, onSignOut = vm::signOut,
                )
            }
            screen("premiumize") {
                val vm = viewModel { com.cinemora.app.feature.debrid.PremiumizeViewModel(container.premiumize) }
                val state by vm.state.collectAsStateWithLifecycle()
                com.cinemora.app.feature.debrid.PremiumizeContent(state, padding, { nav.popBackStack() }, vm::connect, vm::signOut)
            }
            screen("browse/{type}/{kind}/{value}") { e ->
                val spec = BrowseSpec(
                    TitleType.from(e.arguments?.getString("type").orEmpty()),
                    e.arguments?.getString("kind").orEmpty(),
                    e.arguments?.getString("value").orEmpty().let { if (it == "-") "" else it },
                )
                val vm = viewModel { BrowseViewModel(container.metadata, spec, container.addons, container.tmdb, seenTitles(container)) }
                val state by vm.state.collectAsStateWithLifecycle()
                BrowseContent(spec.title, state, padding, { nav.popBackStack() }, open, vm::loadMore, vm::loadMore)
            }
        }
        }
        }
    }
    }
    // Screen Handoff: another device asked this one to continue a title.
    val handoff by container.connect.incoming.collectAsStateWithLifecycle()
    val handoffVm = viewModel(key = "handoff") { StreamsViewModel(container.addons, container.debrid, container.settings, container.streamPrefetch) }
    StreamHost(handoffVm, onShowList = {
        handoffVm.state.value.target?.let { t -> nav.navigate(detailsRoute(Title(t.videoId.substringBefore(':'), t.type, t.showName ?: t.title))) }
    })
    handoff?.let { h ->
        com.cinemora.app.feature.connect.HandoffCard(h.session.title, h.fromName, onCancel = container.connect::clearIncoming) {
            if (container.connect.incoming.value == null) return@HandoffCard
            container.connect.clearIncoming()
            val s = h.session
            val target = if (s.season != null && s.episode != null) com.cinemora.app.feature.streams.StreamTarget(
                TitleType.Series, s.contentId, s.title, s.season!! to s.episode!!, showName = s.title.substringBefore(" · "),
            ) else com.cinemora.app.feature.streams.StreamTarget(TitleType.Movie, s.contentId, s.title, showName = s.title)
            handoffVm.autoPlay(target)
        }
    }
    val cs = castState
    if (castOpen && cs != null) com.cinemora.app.feature.cast.CastController(
        cs, appSettings.player.seekStepSec * 1000L, onClose = { castOpen = false }, onToggle = container.cast::togglePlay,
        onSeekBy = container.cast::seekBy, onSeekTo = container.cast::seekTo, onStop = { container.cast.stop(); castOpen = false },
    )
    }
}

/**
 * Runs what a stream view model asks for: opens the player (keeping "Next episode" and "Sources" working
 * when it returns), opens web links, and shows the source list when one-tap Play couldn't start anything.
 */
@Composable
private fun StreamHost(streamsVm: StreamsViewModel, onShowList: () -> Unit) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    streamsVm.deviceSupportsDolbyVision = DolbyVisionFallbackRenderer.deviceSupportsDolbyVision
    val showList by androidx.compose.runtime.rememberUpdatedState(onShowList)
    val playerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val target = streamsVm.state.value.target ?: return@rememberLauncherForActivityResult
        when (r.resultCode) {
            // "Next episode" starts the next one straight away, the same way as Play.
            PlayerActivity.RESULT_NEXT -> target.next()?.let { streamsVm.autoPlay(it) }
            PlayerActivity.RESULT_SOURCES -> { streamsVm.open(target); showList() }
            // The link expired: a fresh one from the same source, resuming at the same second.
            PlayerActivity.RESULT_RELINK -> streamsVm.relink(target, r.data?.getLongExtra(PlayerActivity.EXTRA_POSITION, 0L) ?: 0L)
        }
    }
    LaunchedEffect(streamsVm) {
        streamsVm.events.collect { ev ->
            when (ev) {
                is StreamEvent.Play -> playerLauncher.launch(PlayerActivity.intent(context, ev.playable))
                is StreamEvent.Open -> runCatching { uri.openUri(ev.url) }
                StreamEvent.ShowList -> showList()
            }
        }
    }
}

/** A destination that hands its transition scope to shared artwork. */
private fun NavGraphBuilder.screen(route: String, content: @Composable (NavBackStackEntry) -> Unit) =
    composable(route) { entry -> CompositionLocalProvider(LocalNavScope provides this) { content(entry) } }

private fun switchTab(nav: NavHostController, tab: Tab) {
    nav.navigate(tab.route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Width from which the tabs move to a side rail (tablets, foldables open, landscape tablets). */
const val RAIL_MIN_WIDTH_DP = 720

/** The tab bar as a slim side rail for wide screens: same icons and accent, a marker beside the selected tab. */
@Composable
internal fun SideRail(route: String?, nav: NavHostController) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxHeight().background(c.background)) {
        Column(
            Modifier.fillMaxHeight().width(88.dp)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(androidx.compose.foundation.layout.WindowInsetsSides.Start + androidx.compose.foundation.layout.WindowInsetsSides.Vertical)),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            Tab.entries.forEach { tab ->
                val selected = route == tab.route
                val tint by animateColorAsState(if (selected) c.primary else c.onSurfaceVariant, tween(180), label = "rail")
                Row(
                    Modifier.fillMaxWidth().height(64.dp)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = androidx.compose.ui.semantics.Role.Tab) { if (!selected) switchTab(nav, tab) }
                        .semantics { this.selected = selected },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val h by animateDpAsState(if (selected) 18.dp else 0.dp, tween(220), label = "railMarker")
                    Box(Modifier.size(2.dp, h).clip(CircleShape).background(c.primary))
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(if (selected) tab.selectedIcon else tab.icon, null, tint = tint, modifier = Modifier.size(24.dp))
                        Text(tab.label, style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp), color = tint, modifier = Modifier.padding(top = 3.dp))
                    }
                }
            }
        }
        androidx.compose.material3.VerticalDivider(color = c.outline.copy(alpha = 0.45f), thickness = 0.5.dp)
    }
}

/** Solid, quiet tab bar: line icons, accent for the selected tab and a small marker under it. */
@Composable
private fun BottomBar(route: String?, nav: NavHostController) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(c.background)) {
        HorizontalDivider(color = c.outline.copy(alpha = 0.45f), thickness = 0.5.dp)
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(62.dp), verticalAlignment = Alignment.CenterVertically) {
            Tab.entries.forEach { tab ->
                val selected = route == tab.route
                val tint by animateColorAsState(if (selected) c.primary else c.onSurfaceVariant, tween(180), label = "tab")
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = androidx.compose.ui.semantics.Role.Tab) { if (!selected) switchTab(nav, tab) }
                        .semantics { this.selected = selected },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Icon(if (selected) tab.selectedIcon else tab.icon, null, tint = tint, modifier = Modifier.size(23.dp))
                    Text(tab.label, style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp), color = tint, modifier = Modifier.padding(top = 3.dp))
                    val w by animateDpAsState(if (selected) 14.dp else 0.dp, tween(220), label = "marker")
                    Box(Modifier.padding(top = 4.dp).size(w, 2.dp).clip(CircleShape).background(c.primary))
                }
            }
        }
    }
}

/** IMDb ids of titles finished in Cinemora, so mood pages don't suggest them again. */
private fun seenTitles(container: com.cinemora.app.AppContainer): suspend () -> Set<String> = {
    container.playback.recent.first().filter { it.finished && it.episode == null }.mapNotNull { it.imdbId }.toSet()
}

private fun DebridAccount.statusLine() = when (this) {
    is DebridAccount.Connected -> user?.let { "Connected as ${it.username}" } ?: "Connected"
    DebridAccount.Disconnected -> "Not connected"
}

@Suppress("unused")
private val NoPadding = PaddingValues(0.dp)
