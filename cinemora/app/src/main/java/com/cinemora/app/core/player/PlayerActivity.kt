package com.cinemora.app.core.player

import android.app.AlertDialog
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Rational
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.cinemora.app.container
import com.cinemora.app.core.network.Http
import kotlinx.coroutines.launch

/** Something the player can open. Sources (later phases) resolve to this; the player never knows about them. */
data class Playable(
    val uri: String,
    val title: String,
    val key: String,
    val origin: String,
    /** Request headers some add-on streams require (behaviorHints.proxyHeaders). */
    val headers: Map<String, String> = emptyMap(),
    /** External subtitle files offered with the stream. */
    val subtitles: List<Pair<String, String?>> = emptyList(),
)

/**
 * Full-screen Media3 player: hardware decoding with software fallback, HLS/DASH/MP4/MKV/WebM,
 * embedded audio and subtitle tracks, speed, 10 s seek, picture-in-picture and resume.
 */
@UnstableApi
class PlayerActivity : ComponentActivity() {
    private lateinit var playable: Playable
    private lateinit var playerView: PlayerView
    private var player: ExoPlayer? = null
    private var ended = false
    private val handler = Handler(Looper.getMainLooper())
    private val saveTick = object : Runnable {
        override fun run() { save(); handler.postDelayed(this, 5000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        playable = Playable(
            uri = intent.getStringExtra(EXTRA_URI).orEmpty(),
            title = intent.getStringExtra(EXTRA_TITLE).orEmpty(),
            key = intent.getStringExtra(EXTRA_KEY) ?: intent.getStringExtra(EXTRA_URI).orEmpty(),
            origin = intent.getStringExtra(EXTRA_ORIGIN) ?: "Link",
            headers = intent.getStringArrayListExtra(EXTRA_HEADERS).orEmpty().chunked(2).filter { it.size == 2 }.associate { it[0] to it[1] },
            subtitles = intent.getStringArrayListExtra(EXTRA_SUBS).orEmpty().chunked(2).filter { it.size == 2 }.map { it[0] to it[1].ifEmpty { null } },
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        playerView = PlayerView(this).apply {
            setBackgroundColor(Color.BLACK)
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setShowSubtitleButton(true)
            setShowNextButton(false)
            setShowPreviousButton(false)
            keepScreenOn = true
        }
        val title = TextView(this).apply {
            text = playable.title
            setTextColor(Color.WHITE)
            textSize = 16f
            maxLines = 1
            setPadding(48, 32, 48, 32)
            setBackgroundColor(0x66000000)
        }
        val root = FrameLayout(this).apply {
            addView(playerView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(title, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))
        }
        playerView.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v -> title.visibility = v })
        setContentView(root)

        lifecycleScope.launch {
            val saved = container.playback.get(playable.key)
            val start = saved?.takeIf { !it.finished && it.positionMs > 30_000 }?.positionMs ?: 0L
            startPlayback(start)
        }
    }

    private fun startPlayback(startMs: Long) {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(Http.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(20_000)
            .setDefaultRequestProperties(playable.headers)
        val exo = ExoPlayer.Builder(this, DefaultRenderersFactory(this).setEnableDecoderFallback(true))
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http)))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
        player = exo
        playerView.player = exo

        val lower = playable.uri.lowercase()
        val item = MediaItem.Builder()
            .setUri(Uri.parse(playable.uri))
            .setMediaMetadata(MediaMetadata.Builder().setTitle(playable.title).build())
            .setSubtitleConfigurations(playable.subtitles.mapIndexed { i, (url, lang) ->
                val path = Uri.parse(url).path?.lowercase().orEmpty()
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(url))
                    .setMimeType(
                        when {
                            path.endsWith(".vtt") -> MimeTypes.TEXT_VTT
                            path.endsWith(".ass") || path.endsWith(".ssa") -> MimeTypes.TEXT_SSA
                            else -> MimeTypes.APPLICATION_SUBRIP
                        }
                    )
                    .setLanguage(lang)
                    .setLabel(lang?.let { "$it ${i + 1}" } ?: "Subtitle ${i + 1}")
                    .build()
            })
            .apply {
                when {
                    "m3u8" in lower -> setMimeType(MimeTypes.APPLICATION_M3U8)
                    ".mpd" in lower -> setMimeType(MimeTypes.APPLICATION_MPD)
                }
            }
            .build()
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) { ended = true; save(); finish() }
            }
            override fun onPlayerError(error: PlaybackException) = showError(error)
        })
        exo.setMediaItem(item, startMs)
        exo.prepare()
        exo.playWhenReady = true
        playerView.requestFocus()
        if (startMs > 0) Toast.makeText(this, "Resuming at ${formatTime(startMs)}", Toast.LENGTH_SHORT).show()
        handler.postDelayed(saveTick, 5000)
    }

    private fun save() {
        val p = player ?: return
        val duration = p.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        val position = p.currentPosition
        val pl = playable
        val done = ended
        container.appScope.launch { container.playback.save(pl.key, pl.uri, pl.title, pl.origin, position, duration, done) }
    }

    private fun showError(error: PlaybackException) {
        if (isFinishing) return
        AlertDialog.Builder(this)
            .setTitle("Can’t play this")
            .setMessage("${error.errorCodeName}\n\n${error.cause?.message ?: error.message.orEmpty()}")
            .setPositiveButton("Close") { _, _ -> finish() }
            .setCancelable(false)
            .show()
    }

    private fun pipParams(): PictureInPictureParams {
        val size = player?.videoSize
        val ratio = if (size != null && size.width > 0 && size.height > 0)
            Rational(size.width, size.height).let { r -> if (r.toFloat() > 2.39f) Rational(239, 100) else if (r.toFloat() < 0.42f) Rational(42, 100) else r }
        else Rational(16, 9)
        return PictureInPictureParams.Builder().setAspectRatio(ratio).build()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (player?.isPlaying == true && packageManager.hasSystemFeature("android.software.picture_in_picture")) {
            runCatching { enterPictureInPictureMode(pipParams()) }
        }
    }

    override fun onPictureInPictureModeChanged(isInPip: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPip, newConfig)
        playerView.useController = !isInPip
    }

    override fun onPause() { super.onPause(); save() }

    override fun onStop() {
        super.onStop()
        if (!isInPictureInPictureMode) player?.pause()
    }

    override fun onDestroy() {
        handler.removeCallbacks(saveTick)
        save()
        player?.release()
        player = null
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_URI = "uri"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_KEY = "key"
        private const val EXTRA_ORIGIN = "origin"
        private const val EXTRA_HEADERS = "headers"
        private const val EXTRA_SUBS = "subtitles"

        fun start(context: Context, p: Playable) {
            context.startActivity(
                Intent(context, PlayerActivity::class.java)
                    .putExtra(EXTRA_URI, p.uri).putExtra(EXTRA_TITLE, p.title)
                    .putExtra(EXTRA_KEY, p.key).putExtra(EXTRA_ORIGIN, p.origin)
                    .putStringArrayListExtra(EXTRA_HEADERS, ArrayList(p.headers.flatMap { listOf(it.key, it.value) }))
                    .putStringArrayListExtra(EXTRA_SUBS, ArrayList(p.subtitles.flatMap { listOf(it.first, it.second.orEmpty()) }))
            )
        }

        fun formatTime(ms: Long): String {
            val s = ms / 1000
            return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
        }
    }
}

