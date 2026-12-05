package com.cinemora.app.core.player

import android.app.AlertDialog
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Rational
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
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
import androidx.media3.common.Tracks
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.DefaultTimeBar
import androidx.core.content.res.ResourcesCompat
import androidx.media3.ui.SubtitleView
import com.cinemora.app.R
import com.cinemora.app.container
import com.cinemora.app.core.data.settings.SubtitleColor
import com.cinemora.app.core.data.settings.SubtitleEdge
import com.cinemora.app.core.data.settings.SubtitleSize
import com.cinemora.app.core.data.settings.SubtitleStyle
import com.cinemora.app.core.network.Http
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Something the player can open. Sources resolve to this; the player never knows about them. */
data class Playable(
    val uri: String,
    val title: String,
    val key: String,
    val origin: String,
    /** Request headers some add-on streams require (behaviorHints.proxyHeaders). */
    val headers: Map<String, String> = emptyMap(),
    /** External subtitle files offered with the stream: (url, language). */
    val subtitles: List<Pair<String, String?>> = emptyList(),
    /** e.g. "S1 E4" when there's a next episode to offer near the end. */
    val nextLabel: String? = null,
    /** e.g. "1080p · TorBox", shown briefly when playback starts. */
    val note: String? = null,
    /** Opened from a title's streams, so the player can offer "Sources" to switch file. */
    val canSwitch: Boolean = false,
)

/**
 * Full-screen Media3 player: hardware decoding with software fallback, HLS/DASH/MP4/MKV/WebM,
 * embedded and external subtitles, speed, picture-in-picture and resume. Touch: tap for controls,
 * double-tap left/right to seek 10 s, swipe the left/right half for brightness/volume, and a screen lock.
 */
@UnstableApi
class PlayerActivity : ComponentActivity(), GestureLayer.Callbacks {
    private lateinit var playable: Playable
    private lateinit var playerView: PlayerView
    private var audioLanguages: List<String> = emptyList()
    private lateinit var topBar: View
    private lateinit var indicator: TextView
    private lateinit var unlockButton: ImageButton
    private var player: ExoPlayer? = null
    private var ended = false
    private var controlsShowing = false
    private var isLocked = false
    private var noPictureShown = false
    private var subtitleStyle = SubtitleStyle()
    private var brightness = -1f
    private var volume = -1f
    private var seekTotal = 0L
    private val extraSubtitles = mutableListOf<MediaItem.SubtitleConfiguration>()
    private val subtitleDelay = SubtitleDelay()
    private lateinit var nextButton: TextView
    private lateinit var skipButton: TextView
    /** Under the title: what is playing ("1080p · WEB-DL · 4.2 GB · TorBox"), then what the decoder really gets. */
    private lateinit var streamLine: TextView
    private var autoSubtitles = false
    /** The intro's start and end (ms) when the user's server marks it. */
    private var intro: LongRange? = null
    /** Shows and episodes share a delay: "Show · S1 E2" → "Show". */
    private val delayKey by lazy { playable.title.substringBefore(" · ").trim() }
    private val audio by lazy { getSystemService(AudioManager::class.java) }

    private val handler = Handler(Looper.getMainLooper())
    private val saveTick = object : Runnable {
        override fun run() { save(); handler.postDelayed(this, 5000) }
    }
    /** Shows "Next episode" once the credits are likely rolling (90% in, or the last 90 seconds). */
    private val nextTick = object : Runnable {
        override fun run() {
            val p = player
            if (p != null && playable.nextLabel != null) {
                val d = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
                val show = d > 0 && (p.currentPosition >= d * 0.9 || d - p.currentPosition <= 90_000) && !isLocked && !isInPictureInPictureMode
                nextButton.visibility = if (show) View.VISIBLE else View.GONE
            }
            val r = intro
            if (p != null && r != null) {
                val inIntro = p.currentPosition in r.first until (r.last - 1500) && !isLocked && !isInPictureInPictureMode
                skipButton.visibility = if (inIntro) View.VISIBLE else View.GONE
            }
            handler.postDelayed(this, 1000)
        }
    }
    private val hideIndicator = Runnable { indicator.visibility = View.GONE; seekTotal = 0 }
    private val hideUnlock = Runnable { unlockButton.visibility = View.GONE }

    private val pickSubtitle = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::addSubtitleFile) }

    private val lockedBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { flashUnlock(); toast("Screen locked: tap the lock to unlock") }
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
            nextLabel = intent.getStringExtra(EXTRA_NEXT),
            note = intent.getStringExtra(EXTRA_NOTE),
            canSwitch = intent.getBooleanExtra(EXTRA_SWITCH, false),
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        onBackPressedDispatcher.addCallback(this, lockedBack)
        setContentView(buildViews())

        // Follow the saved subtitle style live, so changes apply to the video that is playing.
        lifecycleScope.launch {
            container.settings.settings.map { it.subtitles }.distinctUntilChanged().collect { subtitleStyle = it; applySubtitleStyle(it) }
        }
        lifecycleScope.launch {
            val prefs = container.settings.settings.first()
            applySubtitleStyle(prefs.subtitles)
            audioLanguages = prefs.audioLanguages
            autoSubtitles = prefs.autoSubtitles
            subtitleDelay.us = container.settings.subtitleDelay(delayKey) * 1000
            val saved = container.playback.get(playable.key)
            val start = saved?.takeIf { !it.finished && it.positionMs > 30_000 }?.positionMs ?: 0L
            startPlayback(start)
            // Intro markers from the user's own server, when it has them; asked once, after playback has started.
            intro = container.sources.intro(playable.key)?.takeIf { it.last - it.first in 5_000..600_000 }
        }
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).roundToInt()

    private fun iconButton(icon: Int, description: String, onClick: (View) -> Unit) = ImageButton(this).apply {
        setImageResource(icon)
        contentDescription = description
        // Quiet round glass buttons, in the app's style.
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x33FFFFFF) }
        setColorFilter(Color.WHITE)
        setPadding(dp(11), dp(11), dp(11), dp(11))
        setOnClickListener { onClick(it) }
    }

    private fun roundSlot(v: View) = LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginStart = dp(10) }

    private val uiFont: Typeface? by lazy { runCatching { ResourcesCompat.getFont(this, R.font.manrope) }.getOrNull() }
    private val titleFont: Typeface? by lazy { runCatching { ResourcesCompat.getFont(this, R.font.dm_serif_display) }.getOrNull() }

    private fun buildViews(): View {
        playerView = PlayerView(this).apply {
            setBackgroundColor(Color.BLACK)
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setShowSubtitleButton(true)
            setShowNextButton(false)
            setShowPreviousButton(false)
            keepScreenOn = true
        }
        // "Show · S1 E2 · Episode" reads as a serif heading with a quieter line under it.
        val heading = playable.title.substringBefore(" · ")
        val subline = playable.title.substringAfter(" · ", "").ifEmpty { null }
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@PlayerActivity).apply {
                text = heading
                setTextColor(Color.WHITE)
                textSize = 20f
                titleFont?.let { typeface = it }
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            if (subline != null) addView(TextView(this@PlayerActivity).apply {
                text = subline
                setTextColor(0xCCF1EEE7.toInt())
                textSize = 13f
                uiFont?.let { typeface = it }
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
        }
        streamLine = TextView(this).apply {
            text = playable.note.orEmpty()
            setTextColor(0xFFD6BD91.toInt())
            textSize = 12f
            uiFont?.let { typeface = it }
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            visibility = if (playable.note.isNullOrEmpty()) View.GONE else View.VISIBLE
        }
        titles.addView(streamLine)
        val back = iconButton(androidx.media3.ui.R.drawable.exo_ic_chevron_left, "Back") { finish() }.apply { background = null; setPadding(dp(8), dp(8), dp(8), dp(8)) }
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            // A soft fade from the top instead of a flat grey band.
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xB3000000.toInt(), 0x00000000))
            setPadding(dp(8), dp(10), dp(16), dp(28))
            addView(back, LinearLayout.LayoutParams(dp(44), dp(44)))
            addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(4) })
            if (playable.canSwitch) addView(iconButton(R.drawable.ic_sources, "Sources") { openSources() }, roundSlot(this))
            addView(iconButton(R.drawable.ic_audio, "Audio track") { showAudioMenu(it) }, roundSlot(this))
            addView(iconButton(R.drawable.ic_subtitles, "Subtitles") { showSubtitleMenu(it) }, roundSlot(this))
            addView(iconButton(R.drawable.ic_lock, "Lock screen") { lock() }, roundSlot(this))
        }
        // Keep the top bar clear of the camera cutout and status bar area.
        ViewCompat.setOnApplyWindowInsetsListener(topBar) { v, insets ->
            val i = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            v.setPadding(dp(8) + i.left, dp(10) + i.top, dp(16) + i.right, dp(28))
            insets
        }
        playerView.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v ->
            controlsShowing = v == View.VISIBLE
            topBar.visibility = if (isLocked) View.GONE else v
        })
        val gestures = GestureLayer(this, this).apply {
            addView(playerView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(topBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))
        }
        indicator = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = uiFont?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
            setPadding(dp(22), dp(12), dp(22), dp(12))
            background = GradientDrawable().apply { cornerRadius = dp(22).toFloat(); setColor(0xCC101116.toInt()) }
            visibility = View.GONE
        }
        unlockButton = iconButton(R.drawable.ic_lock_open, "Unlock screen") { unlock() }.apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xCC101116.toInt()) }
            visibility = View.GONE
        }
        nextButton = TextView(this).apply {
            text = "Next episode · ${playable.nextLabel.orEmpty()}  ›"
            setTextColor(0xFF101116.toInt())
            textSize = 15f
            typeface = uiFont?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
            setPadding(dp(22), dp(13), dp(22), dp(13))
            // Champagne pill: the one accent on screen.
            background = GradientDrawable().apply { cornerRadius = dp(26).toFloat(); setColor(0xFFD6BD91.toInt()) }
            visibility = View.GONE
            setOnClickListener { playNext() }
        }
        skipButton = TextView(this).apply {
            text = "Skip intro  ›"
            setTextColor(0xFF101116.toInt())
            textSize = 15f
            typeface = uiFont?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
            setPadding(dp(22), dp(13), dp(22), dp(13))
            background = GradientDrawable().apply { cornerRadius = dp(26).toFloat(); setColor(0xFFD6BD91.toInt()) }
            visibility = View.GONE
            setOnClickListener { intro?.let { r -> player?.seekTo(r.last) }; visibility = View.GONE }
        }
        playerView.findViewById<DefaultTimeBar>(androidx.media3.ui.R.id.exo_progress)?.apply {
            setPlayedColor(0xFFD6BD91.toInt())
            setScrubberColor(0xFFF1EEE7.toInt())
            setBufferedColor(0x66F1EEE7)
            setUnplayedColor(0x33F1EEE7)
        }
        return FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(gestures, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(nextButton, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                marginEnd = dp(32); bottomMargin = dp(96)
            })
            addView(skipButton, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                marginEnd = dp(32); bottomMargin = dp(96)
            })
            addView(indicator, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            addView(unlockButton, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER_VERTICAL or Gravity.START).apply { marginStart = dp(32) })
        }
    }

    private fun applySubtitleStyle(st: SubtitleStyle) {
        playerView.subtitleView?.apply {
            // The user's choice wins over colours and sizes written into the subtitle file.
            setApplyEmbeddedStyles(false)
            setApplyEmbeddedFontSizes(false)
            setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * st.size.scale)
            setStyle(
                CaptionStyleCompat(
                    st.color.argb,
                    if (st.edge == SubtitleEdge.Box) 0x99000000.toInt() else Color.TRANSPARENT,
                    Color.TRANSPARENT,
                    when (st.edge) {
                        SubtitleEdge.Shadow -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
                        SubtitleEdge.Outline -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
                        SubtitleEdge.Box -> CaptionStyleCompat.EDGE_TYPE_NONE
                    },
                    Color.BLACK,
                    Typeface.DEFAULT_BOLD,
                )
            )
        }
    }

    private fun buildItem(): MediaItem {
        val lower = playable.uri.lowercase()
        val streamSubs = playable.subtitles.mapIndexed { i, (url, lang) ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(url))
                .setMimeType(PlayerMath.subtitleMime(Uri.parse(url).path.orEmpty()) ?: MimeTypes.APPLICATION_SUBRIP)
                .setLanguage(lang)
                .setLabel(lang?.let { "$it ${i + 1}" } ?: "Subtitle ${i + 1}")
                .build()
        }
        return MediaItem.Builder()
            .setUri(Uri.parse(playable.uri))
            .setMediaMetadata(MediaMetadata.Builder().setTitle(playable.title).build())
            .setSubtitleConfigurations(streamSubs + extraSubtitles)
            .apply {
                when {
                    "m3u8" in lower -> setMimeType(MimeTypes.APPLICATION_M3U8)
                    ".mpd" in lower -> setMimeType(MimeTypes.APPLICATION_MPD)
                }
            }
            .build()
    }

    private fun startPlayback(startMs: Long) {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(Http.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(20_000)
            // Streams from the user's own servers need their session header, also when resumed from history.
            .setDefaultRequestProperties(container.sources.headersFor(playable.uri) + playable.headers)
        // Network-folder (smb://) files are read by Cinemora's SMB reader; everything else as usual.
        val data: androidx.media3.datasource.DataSource.Factory =
            if (playable.uri.startsWith("smb://")) com.cinemora.app.core.data.sources.SmbDataSource.Factory(container.smb)
            else DefaultDataSource.Factory(this, http)
        val exo = ExoPlayer.Builder(this, CinemoraRenderersFactory(this, subtitleDelay))
            .setMediaSourceFactory(DefaultMediaSourceFactory(data))
            // A deeper buffer than the default rides out slow patches on debrid and server streams. Memory stays
            // capped by the default byte limit, so big REMUX files simply buffer fewer seconds.
            .setLoadControl(
                androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    .setBufferDurationsMs(30_000, 90_000, 2_000, 4_000)
                    .build()
            )
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
        // Start with the preferred audio language (e.g. English, else the Hindi dub); the audio menu can still switch.
        if (audioLanguages.isNotEmpty()) {
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setPreferredAudioLanguages(*audioLanguages.toTypedArray()).build()
        }
        // Subtitles on from the start, in the user's languages, when they asked for that.
        if (autoSubtitles && audioLanguages.isNotEmpty()) {
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                .setPreferredTextLanguages(*audioLanguages.toTypedArray())
                .setSelectUndeterminedTextLanguage(false)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .build()
        }
        player = exo
        playerView.player = exo
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY && !reportedStart) { reportedStart = true; report(com.cinemora.app.core.data.sources.PlaybackEvent.Start) }
                if (state == Player.STATE_ENDED) { ended = true; save(); finish() }
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (reportedStart && !isPlaying && !ended) report(com.cinemora.app.core.data.sources.PlaybackEvent.Pause)
            }
            override fun onPlayerError(error: PlaybackException) = showError(error)

            // A video track that no decoder can handle would otherwise play as sound only.
            override fun onTracksChanged(tracks: Tracks) {
                showPlaying(tracks)
                val video = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
                if (video.isEmpty() || video.any { it.isSelected } || noPictureShown) return
                noPictureShown = true
                exo.pause()
                val f = video.first().getTrackFormat(0)
                val what = listOfNotNull(f.sampleMimeType?.substringAfter('/')?.uppercase(), f.codecs, if (f.height > 0) "${f.height}p" else null).joinToString(" · ")
                showNoPicture(what)
            }
        })
        exo.setMediaItem(buildItem(), startMs)
        exo.prepare()
        exo.playWhenReady = true
        playerView.requestFocus()
        val opening = listOfNotNull(playable.note, if (startMs > 0) "Resuming at ${formatTime(startMs)}" else null).joinToString("  ·  ")
        if (opening.isNotEmpty()) flashNote(opening)
        handler.postDelayed(saveTick, 5000)
        handler.post(nextTick)
    }

    /** Adds what the player actually decodes ("playing 1080p HEVC") to the stream line, so the truth is always on screen. */
    private fun showPlaying(tracks: Tracks) {
        val g = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected } ?: return
        val f = (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it) } ?: return
        val res = when {
            f.height <= 0 -> null
            f.width >= 3200 || f.height >= 1800 -> "4K"
            f.width >= 1800 || f.height >= 1000 -> "1080p"
            f.width >= 1200 || f.height >= 700 -> "720p"
            else -> "${f.height}p"
        }
        val codec = when (f.sampleMimeType) {
            MimeTypes.VIDEO_H265 -> "HEVC"; MimeTypes.VIDEO_H264 -> "H.264"; MimeTypes.VIDEO_AV1 -> "AV1"
            MimeTypes.VIDEO_VP9 -> "VP9"; MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"; else -> f.sampleMimeType?.substringAfter('/')?.uppercase()
        }
        val mbps = f.bitrate.takeIf { it > 0 }?.let { "%.0f Mbps".format(it / 1_000_000.0) }
        val playing = "playing " + listOfNotNull(res, codec, mbps).joinToString(" ")
        streamLine.text = listOfNotNull(playable.note?.takeIf { it.isNotEmpty() }, playing).joinToString("  ·  ")
        streamLine.visibility = View.VISIBLE
    }

    /** A quiet line in the middle of the screen for two seconds, instead of a system toast. */
    private fun flashNote(text: String) {
        indicator.text = text
        indicator.visibility = View.VISIBLE
        handler.removeCallbacks(hideIndicator)
        handler.postDelayed(hideIndicator, 2200)
    }

    /** Keeps the position and goes back to this title's source list to pick another file. */
    private fun openSources() {
        save()
        setResult(RESULT_SOURCES)
        finish()
    }

    /** Ends this episode (counted as watched) and asks the app to open the next one's streams: the user still picks. */
    private fun playNext() {
        ended = true
        save()
        setResult(RESULT_NEXT)
        finish()
    }

    /** Lists the file's audio tracks (language, format, channels) and switches between them. */
    private fun showAudioMenu(anchor: View) {
        val exo = player ?: return
        val groups = exo.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        val options = groups.flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { g to it } }
        if (options.isEmpty()) { toast("No audio tracks to choose from"); return }
        val menu = PopupMenu(this, anchor)
        options.forEachIndexed { i, (g, t) ->
            menu.menu.add(0, i, i, PlayerMath.audioLabel(g.getTrackFormat(t), i)).isChecked = g.isTrackSelected(t)
        }
        menu.menu.setGroupCheckable(0, true, true)
        menu.setOnMenuItemClickListener { item ->
            val (g, t) = options[item.itemId]
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, t))
                .build()
            true
        }
        menu.show()
    }

    private fun showDelayDialog() {
        val label = TextView(this).apply { textSize = 22f; gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(4)) }
        val hint = TextView(this).apply { textSize = 13f; gravity = Gravity.CENTER; setTextColor(Color.GRAY) }
        fun refresh() {
            val ms = subtitleDelay.us / 1000
            label.text = if (ms == 0L) "0.0 s" else "%+.1f s".format(ms / 1000.0)
            hint.text = when { ms > 0 -> "Subtitles appear later"; ms < 0 -> "Subtitles appear earlier"; else -> "In sync with the file" }
        }
        fun change(stepMs: Long?) {
            subtitleDelay.us = if (stepMs == null) 0 else (subtitleDelay.us + stepMs * 1000).coerceIn(-30_000_000, 30_000_000)
            refresh()
            player?.let { it.seekTo(it.currentPosition) } // re-pick cues with the new offset
            val ms = subtitleDelay.us / 1000
            container.appScope.launch { container.settings.setSubtitleDelay(delayKey, ms) }
        }
        val buttons = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            listOf("−1 s" to -1000L, "−0.1" to -100L, "+0.1" to 100L, "+1 s" to 1000L).forEach { (t, step) ->
                addView(android.widget.Button(this@PlayerActivity).apply { text = t; isAllCaps = false; setOnClickListener { change(step) } })
            }
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), 0)
            addView(label); addView(hint); addView(buttons)
        }
        refresh()
        AlertDialog.Builder(this).setTitle("Subtitle delay").setView(body)
            .setPositiveButton("Done", null)
            .setNeutralButton("Reset") { _, _ -> change(null) }
            .show()
    }

    /** Adds a subtitle file picked from the device and switches to it, keeping the current position. */
    private fun addSubtitleFile(uri: Uri) {
        val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment.orEmpty()
        val mime = PlayerMath.subtitleMime(name) ?: run { toast("Unsupported subtitle file. Use .srt, .vtt, .ass or .ttml"); return }
        addSubtitle(uri, name.substringBeforeLast('.'), mime)
        toast("Subtitles: $name")
    }

    /** Adds a subtitle (a file or an address) and switches to it, keeping the current position. */
    private fun addSubtitle(uri: Uri, label: String, mime: String, lang: String? = null) {
        val exo = player ?: return
        extraSubtitles.forEachIndexed { i, s -> extraSubtitles[i] = s.buildUpon().setSelectionFlags(0).build() }
        extraSubtitles += MediaItem.SubtitleConfiguration.Builder(uri)
            .setMimeType(mime)
            .setLabel(label)
            .setLanguage(lang)
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT or C.SELECTION_FLAG_FORCED)
            .build()
        val position = exo.currentPosition
        val wasPlaying = exo.playWhenReady
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
        exo.setMediaItem(buildItem(), position)
        exo.prepare()
        exo.playWhenReady = wasPlaying
    }

    /** Searches subtitle add-ons and (with the user's key) OpenSubtitles for this title, then loads the chosen one. */
    private fun findSubtitlesOnline() {
        val q = com.cinemora.app.core.data.subtitles.SubtitleQuery.fromKey(playable.key) ?: return
        val finder = container.subtitleFinder
        val progress = AlertDialog.Builder(this).setTitle("Finding subtitles…")
            .setView(android.widget.ProgressBar(this).apply { setPadding(0, dp(16), 0, dp(16)) })
            .setNegativeButton("Cancel", null).create()
        val job = lifecycleScope.launch {
            if (!finder.available()) {
                progress.dismiss()
                AlertDialog.Builder(this@PlayerActivity).setTitle("No subtitle sources")
                    .setMessage("Install a subtitles add-on (Settings → Add-ons), or add your own OpenSubtitles API key in Settings → Subtitles.")
                    .setPositiveButton("OK", null).show()
                return@launch
            }
            val found = finder.find(q, audioLanguages.ifEmpty { listOf("en") }).take(60)
            progress.dismiss()
            if (found.isEmpty()) { flashNote("No subtitles found for this title"); return@launch }
            val labels = found.map { r -> "${com.cinemora.app.core.data.subtitles.SubLang.name(r.lang)} · ${r.source}\n${r.label}" }.toTypedArray()
            AlertDialog.Builder(this@PlayerActivity).setTitle("Subtitles online")
                .setItems(labels) { _, i -> loadOnline(found[i], finder) }
                .setNegativeButton("Cancel", null).show()
        }
        progress.setOnDismissListener { if (job.isActive) job.cancel() }
        progress.show()
    }

    private fun loadOnline(r: com.cinemora.app.core.data.subtitles.SubtitleResult, finder: com.cinemora.app.core.data.subtitles.SubtitleFinder) {
        lifecycleScope.launch {
            try {
                val url = finder.resolve(r)
                val mime = PlayerMath.subtitleMime(Uri.parse(url).path.orEmpty()) ?: PlayerMath.subtitleMime(r.label) ?: MimeTypes.APPLICATION_SUBRIP
                addSubtitle(Uri.parse(url), "${com.cinemora.app.core.data.subtitles.SubLang.name(r.lang)} · ${r.source}", mime, r.lang)
                flashNote("Subtitles: ${com.cinemora.app.core.data.subtitles.SubLang.name(r.lang)}")
            } catch (e: Exception) {
                toast(e.message ?: "Couldn't load that subtitle")
            }
        }
    }

    /** Load a file, or change the subtitle style without leaving the video (saved for next time too). */
    private fun showSubtitleMenu(anchor: View) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add(0, 1, 0, "Load subtitle file…")
        val online = com.cinemora.app.core.data.subtitles.SubtitleQuery.fromKey(playable.key) != null
        if (online) menu.menu.add(0, 6, 0, "Find subtitles online…")
        val delayMs = subtitleDelay.us / 1000
        menu.menu.add(0, 5, 4, "Delay…" + if (delayMs != 0L) "  (%+.1f s)".format(delayMs / 1000.0) else "")
        val size = menu.menu.addSubMenu(0, 2, 1, "Size")
        SubtitleSize.entries.forEachIndexed { i, v -> size.add(1, 100 + i, i, v.longLabel).isChecked = v == subtitleStyle.size }
        size.setGroupCheckable(1, true, true)
        val color = menu.menu.addSubMenu(0, 3, 2, "Colour")
        SubtitleColor.entries.forEachIndexed { i, v -> color.add(2, 200 + i, i, v.label).isChecked = v == subtitleStyle.color }
        color.setGroupCheckable(2, true, true)
        val edge = menu.menu.addSubMenu(0, 4, 3, "Background")
        SubtitleEdge.entries.forEachIndexed { i, v -> edge.add(3, 300 + i, i, v.label).isChecked = v == subtitleStyle.edge }
        edge.setGroupCheckable(3, true, true)
        menu.setOnMenuItemClickListener { item ->
            val next = when (item.itemId) {
                1 -> { pickSubtitle.launch(arrayOf("*/*")); null }
                5 -> { showDelayDialog(); null }
                6 -> { findSubtitlesOnline(); null }
                in 100..199 -> subtitleStyle.copy(size = SubtitleSize.entries[item.itemId - 100])
                in 200..299 -> subtitleStyle.copy(color = SubtitleColor.entries[item.itemId - 200])
                in 300..399 -> subtitleStyle.copy(edge = SubtitleEdge.entries[item.itemId - 300])
                else -> null
            }
            if (next != null) {
                subtitleStyle = next
                applySubtitleStyle(next)
                container.appScope.launch { container.settings.setSubtitleStyle(next) }
            }
            next != null || item.itemId in listOf(1, 5, 6)
        }
        menu.show()
    }

    // ---------- gestures ----------

    override fun controlsVisible() = controlsShowing
    override fun locked() = isLocked

    override fun onTap() {
        if (isLocked) flashUnlock() else playerView.showController()
    }

    override fun onDoubleTap(forward: Boolean) {
        val exo = player ?: return
        val step = if (forward) 10_000L else -10_000L
        // Repeated double-taps add up while the label is still showing.
        seekTotal = if (indicator.visibility == View.VISIBLE && (seekTotal > 0) == forward && seekTotal != 0L) seekTotal + step else step
        val duration = exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        exo.seekTo(PlayerMath.seekTarget(exo.currentPosition, step, duration))
        showIndicator(PlayerMath.seekLabel(seekTotal), keepSeek = true)
    }

    override fun onBrightness(delta: Float) {
        if (brightness < 0) {
            brightness = window.attributes.screenBrightness.takeIf { it >= 0 }
                ?: (Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
        }
        brightness = (brightness + delta).coerceIn(0.01f, 1f)
        window.attributes = window.attributes.apply { screenBrightness = brightness }
        showIndicator("Brightness ${(brightness * 100).roundToInt()}%")
    }

    override fun onVolume(delta: Float) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).toFloat()
        if (volume < 0) volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
        volume = (volume + delta * max).coerceIn(0f, max)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, volume.roundToInt(), 0)
        showIndicator(if (volume.roundToInt() == 0) "Muted" else "Volume ${(volume / max * 100).roundToInt()}%")
    }

    override fun onGestureEnd() { volume = -1f }

    private fun showIndicator(text: String, keepSeek: Boolean = false) {
        if (!keepSeek) seekTotal = 0
        indicator.text = text
        indicator.visibility = View.VISIBLE
        handler.removeCallbacks(hideIndicator)
        handler.postDelayed(hideIndicator, 800)
    }

    // ---------- lock ----------

    private fun lock() {
        isLocked = true
        playerView.hideController()
        playerView.useController = false
        topBar.visibility = View.GONE
        lockedBack.isEnabled = true
        flashUnlock()
    }

    private fun unlock() {
        isLocked = false
        lockedBack.isEnabled = false
        unlockButton.visibility = View.GONE
        playerView.useController = true
        playerView.showController()
    }

    private fun flashUnlock() {
        unlockButton.visibility = View.VISIBLE
        handler.removeCallbacks(hideUnlock)
        handler.postDelayed(hideUnlock, 3000)
    }

    // ---------- lifecycle ----------

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private fun save() {
        val p = player ?: return
        val duration = p.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        val position = p.currentPosition
        val pl = playable
        val done = ended
        container.appScope.launch { container.playback.save(pl.key, pl.uri, pl.title, pl.origin, position, duration, done) }
        // Tell the user's server (Jellyfin, Emby, Plex) every 30 s at most: cheap on battery and data.
        if (reportedStart && android.os.SystemClock.elapsedRealtime() - lastReport > 30_000) report(com.cinemora.app.core.data.sources.PlaybackEvent.Progress)
    }

    private var reportedStart = false
    private var lastReport = 0L

    /** Passes playback state to the source the video came from, if it keeps its own progress. */
    private fun report(event: com.cinemora.app.core.data.sources.PlaybackEvent) {
        val p = player ?: return
        lastReport = android.os.SystemClock.elapsedRealtime()
        val position = p.currentPosition
        val duration = p.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        val key = playable.key
        container.sources.reporter(key)?.let { reporter -> container.appScope.launch { reporter.report(key, event, position, duration) } }
        // Trakt scrobbling (only when signed in, and only for titles with an IMDb id). Progress ticks aren't sent: Trakt doesn't need them.
        val trakt = container.trakt
        val action = when (event) {
            com.cinemora.app.core.data.sources.PlaybackEvent.Start -> com.cinemora.app.core.data.sync.Trakt.Scrobble.Start
            com.cinemora.app.core.data.sources.PlaybackEvent.Pause -> com.cinemora.app.core.data.sync.Trakt.Scrobble.Pause
            com.cinemora.app.core.data.sources.PlaybackEvent.Stop -> com.cinemora.app.core.data.sync.Trakt.Scrobble.Stop
            else -> null
        }
        if (action != null && trakt.isConnected && duration > 0) {
            val percent = if (ended) 100.0 else position * 100.0 / duration
            container.appScope.launch { runCatching { trakt.scrobble(key, action, percent) } }
        }
    }

    private fun showError(error: PlaybackException) {
        if (isFinishing) return
        AlertDialog.Builder(this)
            .setTitle("Can’t play this")
            .setMessage("${error.errorCodeName}\n\n${error.cause?.message ?: error.message.orEmpty()}")
            .setPositiveButton("Close") { _, _ -> finish() }
            .setNeutralButton("Other player") { _, _ -> openExternally() }
            .setCancelable(false)
            .show()
    }

    private fun showNoPicture(format: String) {
        if (isFinishing) return
        AlertDialog.Builder(this)
            .setTitle("This phone can’t show the picture")
            .setMessage(
                "There's no decoder on this phone for this video ($format), so only the sound would play.\n\n" +
                    "Try another version of the stream (WEB-DL or HDR10 usually work), or open it in another player."
            )
            .setPositiveButton("Close") { _, _ -> finish() }
            .setNeutralButton("Other player") { _, _ -> openExternally() }
            .setNegativeButton("Sound only") { _, _ -> player?.play() }
            .setCancelable(false)
            .show()
    }

    /** Hands the stream to another installed player (VLC, MX Player, Just Player…). */
    private fun openExternally() {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(playable.uri), "video/*")
            putExtra("title", playable.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            save()
            startActivity(Intent.createChooser(intent, "Open with"))
            finish()
        } catch (e: android.content.ActivityNotFoundException) {
            toast("No other video player is installed")
        }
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
        playerView.useController = !isInPip && !isLocked
        if (isInPip) { topBar.visibility = View.GONE; unlockButton.visibility = View.GONE; indicator.visibility = View.GONE; nextButton.visibility = View.GONE; skipButton.visibility = View.GONE }
    }

    override fun onPause() { super.onPause(); save() }

    override fun onStop() {
        super.onStop()
        if (!isInPictureInPictureMode) player?.pause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        save()
        if (reportedStart) report(com.cinemora.app.core.data.sources.PlaybackEvent.Stop)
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
        private const val EXTRA_NEXT = "next"
        private const val EXTRA_NOTE = "note"
        private const val EXTRA_SWITCH = "switch"
        /** Result when the user chose "Next episode". */
        const val RESULT_NEXT = 2
        const val RESULT_SOURCES = 3

        fun start(context: Context, p: Playable) { context.startActivity(intent(context, p)) }

        fun intent(context: Context, p: Playable): Intent =
                Intent(context, PlayerActivity::class.java)
                    .putExtra(EXTRA_URI, p.uri).putExtra(EXTRA_TITLE, p.title)
                    .putExtra(EXTRA_KEY, p.key).putExtra(EXTRA_ORIGIN, p.origin)
                    .putStringArrayListExtra(EXTRA_HEADERS, ArrayList(p.headers.flatMap { listOf(it.key, it.value) }))
                    .putStringArrayListExtra(EXTRA_SUBS, ArrayList(p.subtitles.flatMap { listOf(it.first, it.second.orEmpty()) }))
                    .putExtra(EXTRA_NEXT, p.nextLabel)
                    .putExtra(EXTRA_NOTE, p.note).putExtra(EXTRA_SWITCH, p.canSwitch)

        fun formatTime(ms: Long): String {
            val s = ms / 1000
            return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
        }
    }
}
