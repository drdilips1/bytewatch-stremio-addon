package com.bytewatch.player

import android.app.AlertDialog
import android.app.PictureInPictureParams
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.util.Rational
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import org.json.JSONObject
import java.util.Locale

/**
 * Full-screen ExoPlayer. Takes a JSON request {url, title, key, start (s), live, hasNext, subtitles:[{url, lang}]}
 * and returns {position, duration (ms), ended, next} as the activity result.
 */
@UnstableApi
class PlayerActivity : ComponentActivity() {

    private lateinit var playerView: PlayerView
    private lateinit var topBar: View
    private var player: ExoPlayer? = null
    private lateinit var request: JSONObject
    private var ended = false
    private var wantNext = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        request = JSONObject(intent.getStringExtra(EXTRA_REQUEST) ?: "{}")
        playerView = findViewById(R.id.playerView)
        topBar = findViewById(R.id.topBar)
        findViewById<TextView>(R.id.title).text = request.optString("title")
        findViewById<Button>(R.id.nextBtn).apply {
            visibility = if (request.optBoolean("hasNext")) View.VISIBLE else View.GONE
            setOnClickListener { wantNext = true; finishWithResult() }
        }
        playerView.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v ->
            topBar.visibility = v
        })

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = finishWithResult()
        })

        startPlayback()
    }

    private fun startPlayback() {
        val url = request.optString("url")
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(20000)
            .setReadTimeoutMs(20000)
        val renderers = DefaultRenderersFactory(this).setEnableDecoderFallback(true)
        val exo = ExoPlayer.Builder(this, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http)))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
        player = exo
        playerView.player = exo
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setPreferredAudioLanguage(Locale.getDefault().language)
            .build()

        val subtitles = mutableListOf<MediaItem.SubtitleConfiguration>()
        request.optJSONArray("subtitles")?.let { arr ->
            for (i in 0 until arr.length()) {
                val s = arr.optJSONObject(i) ?: continue
                val subUrl = s.optString("url").takeIf { it.startsWith("http") } ?: continue
                val lang = s.optString("lang")
                subtitles += MediaItem.SubtitleConfiguration.Builder(Uri.parse(subUrl))
                    .setMimeType(subtitleMime(subUrl))
                    .setLanguage(lang.ifEmpty { null })
                    .setLabel(if (lang.isEmpty()) "Subtitle ${i + 1}" else "$lang ${i + 1}")
                    .setSelectionFlags(0)
                    .build()
            }
        }

        val lower = url.lowercase()
        val item = MediaItem.Builder()
            .setUri(url)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(request.optString("title")).build())
            .setSubtitleConfigurations(subtitles)
            .apply {
                when {
                    "m3u8" in lower -> setMimeType(MimeTypes.APPLICATION_M3U8)
                    ".mpd" in lower -> setMimeType(MimeTypes.APPLICATION_MPD)
                }
            }
            .build()

        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    ended = true
                    if (request.optBoolean("hasNext")) {
                        playerView.showController()
                        findViewById<Button>(R.id.nextBtn).requestFocus()
                    }
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) = updatePipParams()

            override fun onPlayerError(error: PlaybackException) = showError(error)
        })

        val startMs = (request.optDouble("start", 0.0) * 1000).toLong()
        exo.setMediaItem(item, startMs)
        exo.prepare()
        exo.playWhenReady = true
        playerView.requestFocus()
        if (startMs > 0) Toast.makeText(this, "Resuming at ${formatTime(startMs)}", Toast.LENGTH_SHORT).show()
    }

    private fun subtitleMime(url: String): String {
        val path = Uri.parse(url).path?.lowercase() ?: ""
        return when {
            path.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            path.endsWith(".ass") || path.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            path.endsWith(".ttml") || path.endsWith(".dfxp") -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP // Stremio subtitle addons serve SRT
        }
    }

    private fun showError(error: PlaybackException) {
        if (isFinishing) return
        AlertDialog.Builder(this)
            .setTitle(R.string.cant_play)
            .setMessage("${error.errorCodeName}\n\n${error.cause?.message ?: error.message ?: ""}\n\nTry another source, or open it in an external player.")
            .setPositiveButton(R.string.external_player) { _, _ ->
                openInExternalPlayer(this, request.optString("url"), request.optString("title"))
                finishWithResult()
            }
            .setNegativeButton(R.string.close) { _, _ -> finishWithResult() }
            .setCancelable(false)
            .show()
    }

    private fun result(): String {
        val p = player
        val duration = p?.duration?.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
        return JSONObject()
            .put("position", p?.currentPosition ?: 0L)
            .put("duration", duration)
            .put("ended", ended)
            .put("next", wantNext)
            .toString()
    }

    private fun finishWithResult() {
        setResult(RESULT_OK, Intent().putExtra(EXTRA_RESULT, result()))
        finish()
    }

    // ----- picture-in-picture -----
    private fun pipParams(): PictureInPictureParams {
        val size = player?.videoSize
        val ratio = if (size != null && size.width > 0 && size.height > 0) {
            // Android only allows ratios between 1:2.39 and 2.39:1
            val r = (size.width.toFloat() / size.height).coerceIn(0.42f, 2.38f)
            Rational((r * 1000).toInt(), 1000)
        } else Rational(16, 9)
        return PictureInPictureParams.Builder().setAspectRatio(ratio).build()
    }

    private fun updatePipParams() {
        try { setPictureInPictureParams(pipParams()) } catch (_: Exception) { }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (player?.isPlaying == true && packageManager.hasSystemFeature("android.software.picture_in_picture")) {
            try { enterPictureInPictureMode(pipParams()) } catch (_: Exception) { }
        }
    }

    override fun onPictureInPictureModeChanged(isInPip: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPip, newConfig)
        playerView.useController = !isInPip
        topBar.visibility = if (isInPip) View.GONE else topBar.visibility
    }

    override fun onPause() {
        super.onPause()
        // Keep the latest position as the result in case the system closes us without finish().
        setResult(RESULT_OK, Intent().putExtra(EXTRA_RESULT, result()))
    }

    override fun onStop() {
        super.onStop()
        if (isInPictureInPictureMode) return
        player?.pause()
    }

    override fun onDestroy() {
        player?.release()
        player = null
        super.onDestroy()
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    companion object {
        const val EXTRA_REQUEST = "request"
        const val EXTRA_RESULT = "result"
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36 ByteWatch"

        fun formatTime(ms: Long): String {
            val s = ms / 1000
            return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
        }

        /** Hands the stream to any installed video player (VLC, MX Player, mpv, Just Player…). */
        fun openInExternalPlayer(context: Context, url: String, title: String) {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(url), "video/*")
                putExtra("title", title)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(Intent.createChooser(intent, "Open with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(context, "No external video player installed", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
