package com.cinemora.app

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.cinemora.app.core.data.library.CinemoraDatabase
import com.cinemora.app.core.data.library.LibraryRepository
import com.cinemora.app.core.data.metadata.CinemetaProvider
import com.cinemora.app.core.data.metadata.MetadataProvider
import com.cinemora.app.core.data.settings.SettingsRepository
import com.cinemora.app.core.network.Http

/** Manual dependency container: small enough that a DI framework would add more than it saves. */
class AppContainer(context: Context) {
    val http = Http.client(context)
    val metadata: MetadataProvider = CinemetaProvider(http)
    val library = LibraryRepository(CinemoraDatabase.create(context).library())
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
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { container.http })) }
        .crossfade(true)
        .build()
}

val Context.container: AppContainer get() = (applicationContext as CinemoraApp).container
