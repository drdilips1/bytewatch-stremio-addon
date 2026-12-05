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
import kotlinx.coroutines.SupervisorJob

/** Manual dependency container: small enough that a DI framework would add more than it saves. */
class AppContainer(context: Context) {
    val http = Http.client(context)
    val imageHttp = Http.imageClient(http)
    val metadata: MetadataProvider = CinemetaProvider(http)
    private val db = CinemoraDatabase.create(context)
    val library = LibraryRepository(db.library())
    val playback = PlaybackRepository(db.playback())
    val addons = AddonRepository(db.addons(), http)
    private val secrets: SecretStore = KeystoreSecretStore(context)
    val realDebrid = RealDebrid(http, secrets)
    val torBox = TorBox(http, secrets)
    val debrid = DebridRegistry(listOf(realDebrid, torBox))
    /** Optional: only used once the user adds their own TMDB key. */
    val tmdb = Tmdb(http, secrets)
    val mdbList = com.cinemora.app.core.data.metadata.MdbList(http, secrets)
    val playlists = com.cinemora.app.core.data.sources.PlaylistRepository(http, secrets)
    val jellyfin = com.cinemora.app.core.data.sources.Jellyfin(http, secrets)
    /** For work that must finish even if the screen that started it closes (e.g. saving playback position). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val settings = SettingsRepository(context)
}

class CinemoraApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { container.imageHttp })) }
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.25).build() }
        .diskCache { DiskCache.Builder().directory(context.cacheDir.resolve("artwork").toOkioPath()).maxSizeBytes(400L * 1024 * 1024).build() }
        // No Coil crossfade: Artwork fades images in itself, which also keeps screenshot tests deterministic.
        .build()
}

val Context.container: AppContainer get() = (applicationContext as CinemoraApp).container
