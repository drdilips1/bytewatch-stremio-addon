package com.cinemora.app

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import okio.Path.Companion.toOkioPath
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.cinemora.app.core.data.addons.AddonRepository
import com.cinemora.app.core.data.debrid.RealDebrid
import com.cinemora.app.core.data.debrid.TorBox
import com.cinemora.app.core.data.debrid.DebridRegistry
import com.cinemora.app.core.security.KeystoreSecretStore
import com.cinemora.app.core.security.SecretStore
import com.cinemora.app.core.data.library.CinemoraDatabase
import com.cinemora.app.core.data.library.LibraryRepository
import com.cinemora.app.core.data.metadata.CinemetaProvider
import com.cinemora.app.core.data.metadata.MetadataProvider
import com.cinemora.app.core.data.metadata.Tmdb
import com.cinemora.app.core.data.settings.SettingsRepository
import com.cinemora.app.core.network.Http
import com.cinemora.app.core.data.playback.PlaybackRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob

/** Manual dependency container: small enough that a DI framework would add more than it saves. */
class AppContainer(context: Context) {
    private val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "1"
    val http = Http.client(context)
    // Artwork from the user's own servers (e.g. Plex) needs the server's session header; other images get none.
    val imageHttp = Http.imageClient(http).newBuilder().addInterceptor { chain ->
        val req = chain.request()
        val extra = sources.headersFor(req.url.toString())
        chain.proceed(if (extra.isEmpty()) req else req.newBuilder().apply { extra.forEach { (k, v) -> header(k, v) } }.build())
    }.build()
    val metadata: MetadataProvider = CinemetaProvider(http)
    private val db = CinemoraDatabase.create(context)
    val library = LibraryRepository(db.library())
    val playback = PlaybackRepository(db.playback())
    val addons = AddonRepository(db.addons(), http)
    private val secrets: SecretStore = KeystoreSecretStore(context)
    val realDebrid = RealDebrid(http, secrets)
    val torBox = TorBox(http, secrets)
    val allDebrid = com.cinemora.app.core.data.debrid.AllDebrid(http, secrets)
    val premiumize = com.cinemora.app.core.data.debrid.Premiumize(http, secrets)
    val debrid = DebridRegistry(listOf(torBox, realDebrid, allDebrid, premiumize)) // TorBox first when several are connected
    /** Optional: only used once the user adds their own TMDB key. */
    val tmdb = Tmdb(http, secrets)
    val mdbList = com.cinemora.app.core.data.metadata.MdbList(http, secrets, dir = context.cacheDir.resolve("ratings"))
    val playlists = com.cinemora.app.core.data.sources.PlaylistRepository(http, secrets)
    val jellyfin = com.cinemora.app.core.data.sources.Jellyfin(http, secrets, version)
    val emby = com.cinemora.app.core.data.sources.Jellyfin(http, secrets, version, com.cinemora.app.core.data.sources.MediaServerKind.Emby)
    val plex = com.cinemora.app.core.data.sources.Plex(http, secrets, version)
    val webDav = com.cinemora.app.core.data.sources.WebDav(http, secrets)
    val smb = com.cinemora.app.core.data.sources.Smb(secrets)
    /** The user's own servers and folders, for the Watch tab, the player (headers, progress) and artwork. */
    val sources = com.cinemora.app.core.data.sources.SourceRegistry(listOf(jellyfin, emby, plex, webDav, smb))
    val epg = com.cinemora.app.core.data.sources.Epg(http)
    val openSubtitles = com.cinemora.app.core.data.subtitles.OpenSubtitles(http, secrets, version)
    val trakt = com.cinemora.app.core.data.sync.Trakt(http, secrets)
    val traktSync = com.cinemora.app.core.data.sync.TraktSync(trakt, library, playback)
    val backup by lazy { com.cinemora.app.core.data.sync.Backup(library, playback, settings, addons, playlists) }
    val subtitleFinder = com.cinemora.app.core.data.subtitles.SubtitleFinder(addons, openSubtitles)
    /** For work that must finish even if the screen that started it closes (e.g. saving playback position). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val settings = SettingsRepository(context)
    /** Stream answers shared by title pages, one-tap Play and the source list. */
    val streamPrefetch = com.cinemora.app.core.data.addons.StreamPrefetch(addons, debrid, settings, appScope)
}

class CinemoraApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Covers Cinemeta's image server lacks come from TMDB when the user has added a key.
        com.cinemora.app.core.design.components.ArtworkFallback.resolver = { id, kind -> container.tmdb.artworkFor(id, kind) }
        // Trakt history and watchlist, at most every six hours, only when signed in.
        container.appScope.launch { container.traktSync.importIfDue() }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { container.imageHttp })) }
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.25).build() }
        .diskCache { DiskCache.Builder().directory(context.cacheDir.resolve("artwork").toOkioPath()).maxSizeBytes(400L * 1024 * 1024).build() }
        // No Coil crossfade: Artwork fades images in itself, which also keeps screenshot tests deterministic.
        .build()
}

val Context.container: AppContainer get() = (applicationContext as CinemoraApp).container
