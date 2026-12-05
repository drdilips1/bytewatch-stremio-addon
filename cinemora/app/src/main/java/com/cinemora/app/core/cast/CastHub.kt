package com.cinemora.app.core.cast

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A Cast device found on the Wi-Fi. */
data class CastDevice(val id: String, val name: String, val description: String?)

/** What the Chromecast is doing, for the mini and full controllers. */
data class CastState(
    val device: String,
    val title: String,
    val key: String,
    val playing: Boolean,
    val buffering: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val error: String? = null,
)

/** The video to send once a Cast session is up. */
data class CastMedia(val uri: String, val title: String, val subtitle: String?, val key: String, val origin: String, val startMs: Long, val poster: String?)

/**
 * Google Cast with the Default Media Receiver (Google's own receiver: no Cinemora receiver app, no account).
 * Everything starts on first use on the main thread, so phones without Google Play services simply don't offer Cast.
 * Devices are looked for only while the picker is open; while casting, progress is read once a second only while a
 * controller is on screen, and saved every 15 s.
 */
@UnstableApi
class CastHub(private val context: Context, private val onProgress: (CastMedia, Long, Long, Boolean) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var castContext: CastContext? = null
    private var player: CastPlayer? = null
    private var pending: CastMedia? = null
    private var current: CastMedia? = null
    private val selector by lazy { MediaRouteSelector.Builder().addControlCategory(CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)).build() }
    private val router by lazy { MediaRouter.getInstance(context) }

    private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())
    val devices: StateFlow<List<CastDevice>> = _devices
    private val _state = MutableStateFlow<CastState?>(null)
    /** Non-null while something is being cast. */
    val state: StateFlow<CastState?> = _state

    /** False on phones without Google Play services (or if Cast failed to start). Call on the main thread. */
    val available: Boolean get() = ensure() != null

    private fun ensure(): CastContext? {
        castContext?.let { return it }
        @Suppress("DEPRECATION")
        val c = runCatching { CastContext.getSharedInstance(context) }.getOrNull() ?: return null
        castContext = c
        player = CastPlayer(c).also { p ->
            p.setSessionAvailabilityListener(object : SessionAvailabilityListener {
                override fun onCastSessionAvailable() { pending?.let { load(it) } }
                override fun onCastSessionUnavailable() { finish() }
            })
            p.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) { publish() }
            })
        }
        return c
    }

    private val routeCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshRoutes()
        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshRoutes()
        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshRoutes()
    }

    private fun refreshRoutes() {
        _devices.value = router.routes.filter { !it.isDefault && it.isEnabled && it.matchesSelector(selector) }
            .map { CastDevice(it.id, it.name, it.description) }
    }

    /** Starts looking for Cast devices (only while a picker is open: scanning costs battery). */
    fun startDiscovery() {
        if (ensure() == null) return
        router.addCallback(selector, routeCallback, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
        refreshRoutes()
    }

    fun stopDiscovery() { if (castContext != null) router.removeCallback(routeCallback) }

    /** Sends [media] to the device; playback starts there once the session is up. */
    fun cast(device: CastDevice, media: CastMedia) {
        ensure() ?: return
        pending = media
        if (player?.isCastSessionAvailable == true) { load(media); return }
        router.routes.firstOrNull { it.id == device.id }?.let { router.selectRoute(it) }
    }

    private fun load(media: CastMedia) {
        val p = player ?: return
        pending = null
        current = media
        val item = MediaItem.Builder().setUri(media.uri).setMimeType(CastRules.mimeType(media.uri)).setMediaMetadata(
            MediaMetadata.Builder().setTitle(media.title).setSubtitle(media.subtitle)
                .apply { media.poster?.let { setArtworkUri(android.net.Uri.parse(it)) } }.build()
        ).build()
        p.setMediaItem(item, media.startMs)
        p.playWhenReady = true
        p.prepare()
        publish()
        main.removeCallbacks(saveTick); main.postDelayed(saveTick, SAVE_MS)
    }

    private fun deviceName() = castContext?.sessionManager?.currentCastSession?.castDevice?.friendlyName ?: "Chromecast"

    private fun publish() {
        val p = player ?: return
        val m = current ?: return
        val err = p.playerError?.let { "The Chromecast couldn't play this file" }
        _state.value = CastState(
            device = deviceName(), title = m.title, key = m.key, playing = p.isPlaying,
            buffering = p.playbackState == Player.STATE_BUFFERING, positionMs = p.currentPosition.coerceAtLeast(0),
            durationMs = p.duration.takeIf { it != C.TIME_UNSET } ?: 0, error = err,
        )
        if (p.playbackState == Player.STATE_ENDED) { save(ended = true); stop() }
    }

    private val saveTick = object : Runnable {
        override fun run() { if (current != null) { save(false); main.postDelayed(this, SAVE_MS) } }
    }

    private fun save(ended: Boolean) {
        val p = player ?: return
        val m = current ?: return
        val d = p.duration.takeIf { it != C.TIME_UNSET } ?: 0
        if (d > 0) onProgress(m, p.currentPosition, d, ended)
    }

    /** For controllers on screen: refresh the position (the Cast player doesn't push it). */
    fun refresh() = publish()

    fun togglePlay() { player?.let { if (it.isPlaying) it.pause() else it.play() } }
    fun seekBy(deltaMs: Long) { player?.let { p -> val d = p.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE; p.seekTo((p.currentPosition + deltaMs).coerceIn(0, d)) }; publish() }
    fun seekTo(ms: Long) { player?.seekTo(ms.coerceAtLeast(0)); publish() }

    /** Stops casting and disconnects from the device. */
    fun stop() {
        save(false)
        castContext?.sessionManager?.endCurrentSession(true)
        finish()
    }

    private fun finish() {
        if (current != null) save(false)
        main.removeCallbacks(saveTick)
        current = null
        pending = null
        _state.value = null
    }

    companion object { const val SAVE_MS = 15_000L }
}
