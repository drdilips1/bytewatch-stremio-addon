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
import android.view.KeyEvent
import android.view.MotionEvent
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
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlin.math.abs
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
    /** Exact place to start (a refetched link resumes where the old one stopped); null uses saved progress. */
    val startMs: Long? = null,
    /** The file's release name, so online subtitles made for the same release come first. */
    val release: String? = null,
    /** The official age rating, "UA 16+|Violence|Language" (see [AgeRating]); shown briefly when the video starts. */
    val ageRating: String? = null,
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
    /** The user's subtitle look, applied to each line as the player hands it over (see [SubtitleLook]). */
    private val subtitleLook = SubtitleLook()
    private lateinit var nextButton: TextView
    private lateinit var skipButton: TextView
    /** Under the title: what is playing ("1080p · WEB-DL · 4.2 GB · TorBox"), then what the decoder really gets. */
    private lateinit var streamLine: TextView
    private var autoSubtitles = false
    /** Intro, recap, credits, chapters and timeline pictures from the user's own server, when it has them. */
    private var markers = com.cinemora.app.core.data.sources.PlaybackMarkers()
    private var skipTarget: com.cinemora.app.core.data.sources.Segment? = null
    /** Shows and episodes share a delay: "Show · S1 E2" → "Show". */
    private val delayKey by lazy { playable.title.substringBefore(" · ").trim() }
    private val audio by lazy { getSystemService(AudioManager::class.java) }

    // ---------- 1.7.1: age rating at the start ----------
    private var ageRating: AgeRating? = null
    private val ageSchedule = AgeSchedule()
    /** The first picture is on screen (not just "ready", which can come while the screen is still black). */
    private var pictureUp = false
    private lateinit var agePlate: LinearLayout
    private val ageTick = Runnable { refreshAge() }

    /** Shows, keeps or hides the rating in the top-left corner (see [AgeSchedule]). */
    private fun refreshAge() {
        val r = ageRating ?: return
        if (!::agePlate.isInitialized) return
        val can = pictureUp && player?.isPlaying == true && !controlsShowing && !isLocked && !isInPictureInPictureMode
        val wasVisible = ageSchedule.visible
        val ms = ageSchedule.update(android.os.SystemClock.uptimeMillis(), can)
        handler.removeCallbacks(ageTick)
        if (ms > 0) {
            if (!wasVisible) {
                AgePlate.bind(agePlate, r)
                agePlate.animate().cancel()
                agePlate.alpha = 0f
                agePlate.visibility = View.VISIBLE
                agePlate.animate().alpha(1f).setDuration(400).start()
            }
            handler.postDelayed(ageTick, ms)
        } else if (wasVisible || agePlate.visibility == View.VISIBLE) {
            agePlate.animate().cancel()
            if (!can) agePlate.visibility = View.GONE  // covered by the controls: away at once, back later
            else agePlate.animate().alpha(0f).setDuration(500).withEndAction { agePlate.visibility = View.GONE }.start()
        }
    }

    // ---------- Phase 15: devices ----------
    /** What the notification, lock screen, Bluetooth buttons and watches control (see [SessionPlayer]). */
    private var sessionPlayer: SessionPlayer? = null
    private val headphones = HeadphoneResume()
    private var screen = SecondScreen()
    private var presentation: ScreenPresentation? = null
    private lateinit var screenPill: TextView
    private lateinit var screenCover: TextView
    private val displays by lazy { getSystemService(android.hardware.display.DisplayManager::class.java) }
    private val hideScreenPill = Runnable { if (::screenPill.isInitialized) screenPill.visibility = View.GONE }
    private fun onScreen() = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) || isInPictureInPictureMode

    private val headphoneWatch = object : android.media.AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>) {
            if (!prefs.resumeOnHeadphones || !headphones.pending) return
            val back = addedDevices.any { it.isSink && HeadphoneResume.isHeadphone(it.type) }
            val p = player ?: return
            if (headphones.shouldResume(android.os.SystemClock.elapsedRealtime(), back, !p.playWhenReady, onScreen())) {
                // Give Bluetooth a moment to take the audio route, so the first second doesn't come out of the speaker.
                handler.postDelayed({ if (player === p && !p.playWhenReady) { p.play(); flashNote("Headphones back · playing") } }, 700)
            }
        }
    }

    private val displayWatch = object : android.hardware.display.DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = checkScreens(announce = true)
        override fun onDisplayRemoved(displayId: Int) = checkScreens(announce = false)
        override fun onDisplayChanged(displayId: Int) {}
    }

    // ---------- Phase 10: subtitle and sound studio ----------
    private lateinit var panel: CinemaPanel
    private val sound = SoundSettings()
    private val effects = SoundEffects()
    private var audioPrefs = com.cinemora.app.core.data.settings.AudioPrefs()
    private var savedTracks: com.cinemora.app.core.data.settings.TrackChoice? = null
    /** Delay belongs to this file only (else to the whole series). */
    private var delayForFile = false
    /** When recent subtitle lines started, for "Repeat last line". */
    private val cueStarts = ArrayDeque<Long>()
    private var lastRepeatAt = 0L
    private var repeatDepth = 0
    private var samplePreview = false
    private var onlineResults: List<com.cinemora.app.core.data.subtitles.SubtitleResult>? = null
    private var onlineJob: kotlinx.coroutines.Job? = null
    private val panelBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { panel.back() }
    }

    // ---------- Phase 12: expert tools ----------
    private val trail = WatchTrail()
    private var bookmarks: List<Long> = emptyList()
    /** Where the last session of this video stopped, when it was resumed from there. */
    private var lastSessionMs: Long? = null
    private var color = ColorAdjust()
    /** True while the GPU colour pipeline runs (set up before prepare, so switching it needs a quick restart). */
    private var effectsRunning = false
    private var colorBlocked = false
    private var videoDecoder: String? = null
    private var audioDecoder: String? = null
    private var bandwidth = 0L
    private lateinit var statsView: TextView
    private val statsTick = object : Runnable {
        override fun run() {
            handler.removeCallbacks(this)
            val showOverlay = prefs.statsOverlay && !isInPictureInPictureMode && player != null
            statsView.visibility = if (showOverlay) View.VISIBLE else View.GONE
            if (showOverlay) statsView.text = statsText()
            val infoOpen = ::panel.isInitialized && panel.current?.title == INFO_TITLE
            if (infoOpen) panel.refresh()
            if (showOverlay || infoOpen) handler.postDelayed(this, 1000)
        }
    }
    private val applyColorSoon = Runnable { applyColorLive() }
    private val pipReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.getIntExtra(PIP_CMD, 0)) {
                1 -> seekBy(-seekStepMs)
                2 -> player?.let { if (it.isPlaying) it.pause() else it.play() }
                3 -> seekBy(seekStepMs)
            }
            updatePipActions()
        }
    }

    // ---------- Phase 11: navigation and tools ----------
    private val ab = AbRepeat()
    private val dream = DreamTimer()
    private lateinit var abPill: TextView
    private lateinit var nextRow: LinearLayout
    private lateinit var stayButton: TextView
    private lateinit var preview: LinearLayout
    private lateinit var previewImage: android.widget.ImageView
    private lateinit var previewTime: TextView
    private var previewJob: kotlinx.coroutines.Job? = null
    private var previewWanted = -1L
    /** Seconds left on the next-episode countdown, or −1 when none is running. */
    private var countdown = -1
    private var countdownDismissed = false
    private val nextText by lazy { "Next episode · ${playable.nextLabel.orEmpty()}  ›" }
    private val abTick = object : Runnable {
        override fun run() {
            val p = player ?: return
            if (!ab.active || !p.isPlaying) return
            ab.loopTarget(p.currentPosition)?.let { p.seekTo(it) }
            // Sleep until B is due instead of checking ten times a second.
            val toB = ((ab.b!! - p.currentPosition) / p.playbackParameters.speed).toLong()
            handler.postDelayed(this, toB.coerceIn(16, 1000))
        }
    }
    private val dreamTick = object : Runnable {
        override fun run() {
            val p = player ?: return
            if (dream.choice == null) { p.volume = 1f; updateTimerLabel(); return }
            val rem = dreamRemaining()
            if (dream.due(rem)) {
                p.volume = 1f
                p.pause()
                dream.set(null, android.os.SystemClock.elapsedRealtime())
                save()
                updateTimerLabel()
                // Let the phone sleep: nothing is playing any more.
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); playerView.keepScreenOn = false
                flashNote("Dream Timer · paused")
                return
            }
            p.volume = dream.volume(rem)
            updateTimerLabel()
            val delay = when {
                rem != null && rem < DreamTimer.FADE_MS -> 250L
                // The countdown label is only on screen with the controls; otherwise wake just before the fade.
                !controlsShowing && rem != null -> (rem - DreamTimer.FADE_MS).coerceIn(1_000, 60_000)
                else -> 1_000L
            }
            handler.postDelayed(this, delay)
        }
    }

    // ---------- Phase 9: everyday control ----------
    private var prefs = com.cinemora.app.core.data.settings.PlayerPrefs()
    private lateinit var gestures: GestureLayer
    private lateinit var speedLabel: TextView
    private lateinit var fitLabel: TextView
    private lateinit var remaining: TextView
    private var showTotal = false
    private var speed = 1f
    private var boostFrom = -1f
    private val seekHistory = SeekHistory()
    private var seekDragStart = -1L
    private var seekDragOffset = 0L
    private var scrubFrom = -1L
    private var picture = PictureMode.Fit
    private var customScale = 1f
    private var panX = 0f
    private var panY = 0f
    private var retries = 0
    private var softwareDecoder = false
    private val seekStepMs get() = prefs.seekStepSec * 1000L
    private val contentFrame by lazy { playerView.findViewById<androidx.media3.ui.AspectRatioFrameLayout>(androidx.media3.ui.R.id.exo_content_frame) }
    private val retry = Runnable { player?.let { if (it.playerError != null) it.prepare() } }
    private val progressTick = object : Runnable {
        override fun run() { updateTimes(); if (controlsShowing && player?.isPlaying == true) handler.postDelayed(this, 500) }
    }
    private val network = object : android.net.ConnectivityManager.NetworkCallback() {
        // Back online: try straight away instead of waiting for the next retry.
        override fun onAvailable(n: android.net.Network) { handler.post { if (player?.playerError != null) { handler.removeCallbacks(retry); retry.run() } } }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val saveTick = object : Runnable {
        override fun run() {
            val p = player ?: return
            if (!p.isPlaying) return
            trail.sample(p.currentPosition)
            // The database write is the costly part: every 15 s while playing, and once on every pause.
            if (android.os.SystemClock.elapsedRealtime() - lastSaveAt >= 15_000) save()
            handler.postDelayed(this, 5000)
        }
    }
    /**
     * The corner pill: "Skip intro / recap / preview" in marked parts, "Next episode" at the credits (or near the end
     * when nothing is marked), and the opt-in countdown.
     */
    private val nextTick = object : Runnable {
        override fun run() {
            val p = player
            if (p != null) {
                val d = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
                val pos = p.currentPosition
                val hidden = isLocked || isInPictureInPictureMode || (::panel.isInitialized && panel.isOpen)
                when (val action = if (hidden) null else CornerLogic.at(markers, pos, d, playable.nextLabel != null)) {
                    is CornerAction.Skip -> {
                        skipTarget = action.segment
                        skipButton.text = action.segment.kind.skipLabel + "  ›"
                        skipButton.visibility = View.VISIBLE
                        nextRow.visibility = View.GONE
                        resetCountdown()
                    }
                    CornerAction.Next -> {
                        skipButton.visibility = View.GONE
                        nextRow.visibility = View.VISIBLE
                        updateCountdown(p, d, pos)
                    }
                    null -> { skipButton.visibility = View.GONE; nextRow.visibility = View.GONE; resetCountdown() }
                }
            }
            handler.removeCallbacks(this)
            // Only while playing, and only as often as something can change: seeks and play/pause re-run it.
            if (p != null && p.isPlaying) {
                val d = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
                val hidden = isLocked || isInPictureInPictureMode || (::panel.isInitialized && panel.isOpen)
                val wait = if (hidden) 1_000L else CornerSchedule.nextCheckIn(markers, p.currentPosition, d, playable.nextLabel != null, p.playbackParameters.speed)
                if (wait != null) handler.postDelayed(this, wait)
            }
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
            startMs = intent.getLongExtra(EXTRA_START, -1).takeIf { it >= 0 },
            release = intent.getStringExtra(EXTRA_RELEASE),
            ageRating = intent.getStringExtra(EXTRA_AGE),
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        onBackPressedDispatcher.addCallback(this, lockedBack)
        onBackPressedDispatcher.addCallback(this, panelBack)
        setContentView(buildViews())

        // Follow the saved subtitle style live, so changes apply to the video that is playing.
        lifecycleScope.launch {
            container.settings.settings.map { it.subtitles }.distinctUntilChanged().collect { subtitleStyle = it; applySubtitleStyle(it) }
        }
        lifecycleScope.launch {
            container.settings.settings.map { it.player }.distinctUntilChanged().collect { applyPlayerPrefs(it) }
        }
        lifecycleScope.launch {
            container.settings.settings.map { it.audio }.distinctUntilChanged().collect { applySound(it) }
        }
        runCatching { getSystemService(android.net.ConnectivityManager::class.java).registerDefaultNetworkCallback(network) }
        androidx.core.content.ContextCompat.registerReceiver(this, pipReceiver, android.content.IntentFilter(PIP_ACTION), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        audio.registerAudioDeviceCallback(headphoneWatch, handler)
        displays.registerDisplayListener(displayWatch, handler)
        lifecycleScope.launch {
            // The resume position comes from the database: ask for it now, alongside the settings reads.
            val savedAsync = async(kotlinx.coroutines.Dispatchers.IO) { container.playback.get(playable.key) }
            // Where the user's own server says they stopped (e.g. on the TV): asked at the same time, waited for 0.8 s at most.
            val serverAsync = async(kotlinx.coroutines.Dispatchers.IO) {
                if (playable.startMs != null) null else kotlinx.coroutines.withTimeoutOrNull(800) { container.sources.resumePoint(playable.key) }
            }
            val prefs = container.settings.settings.first()
            applySubtitleStyle(prefs.subtitles)
            audioLanguages = prefs.audioLanguages
            autoSubtitles = prefs.autoSubtitles
            applyPlayerPrefs(prefs.player)
            softwareDecoder = prefs.player.softwareDecoder
            // Custom framing belongs to one video; a new one starts from Fit.
            picture = PictureMode.parse(prefs.player.pictureMode).takeIf { it != PictureMode.Custom } ?: PictureMode.Fit
            speed = if (prefs.player.rememberSpeed) container.settings.speed(delayKey) else 1f
            audioPrefs = prefs.audio
            sound.apply(prefs.audio)
            if (prefs.audio.rememberTracks) savedTracks = container.settings.tracks(delayKey)
            val fileDelay = container.settings.fileSubtitleDelay(playable.key)
            delayForFile = fileDelay != null
            subtitleDelay.us = (fileDelay ?: container.settings.subtitleDelay(delayKey)) * 1000
            color = ColorAdjust.decode(prefs.player.color)
            bookmarks = container.settings.bookmarks(playable.key)
            ageRating = AgeRating.decode(playable.ageRating)
            AgeRating.titleOf(playable.key)?.let { id ->
                // Remember it, so resuming from Watch shows it too; or find the one remembered from an earlier play.
                if (playable.ageRating != null) container.settings.setAgeRating(id, playable.ageRating!!)
                else ageRating = AgeRating.decode(container.settings.ageRating(id))
                // Never played from its page before: ask TMDB once, in the background, and remember it.
                if (ageRating == null) lifecycleScope.launch {
                    val type = if (playable.key.count { it == ':' } >= 2) com.cinemora.app.core.model.TitleType.Series else com.cinemora.app.core.model.TitleType.Movie
                    val found = runCatching { container.tmdb.certificationFor(type, id) }.getOrNull() ?: return@launch
                    val code = AgeRating.encode(found.code, found.reasons)
                    container.settings.setAgeRating(id, code)
                    if (ageRating == null) { ageRating = AgeRating.decode(code); refreshAge() }
                }
            }
            val saved = savedAsync.await()
            val choice = com.cinemora.app.core.data.sources.ResumeChoice.pick(playable.startMs, saved?.positionMs, saved?.finished == true, saved?.updatedAt, serverAsync.await())
            val start = choice.positionMs
            if (choice.fromServer) resumeFrom = playable.origin
            lastSessionMs = saved?.takeIf { !it.finished && it.positionMs > 30_000 }?.positionMs
            startPlayback(start)
            checkScreens(announce = true)
            // Markers from the user's own server, when it has them; asked once, after playback has started.
            loadMarkers()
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
        playerView = (layoutInflater.inflate(R.layout.cinemora_player, null) as PlayerView).apply { keepScreenOn = true }
        bindControls()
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
            setTextColor(0xFFE6C27A.toInt())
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
        }
        // Keep the top bar clear of the camera cutout and status bar area.
        ViewCompat.setOnApplyWindowInsetsListener(topBar) { v, insets ->
            val i = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            v.setPadding(dp(8) + i.left, dp(10) + i.top, dp(16) + i.right, dp(28))
            insets
        }
        playerView.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v ->
            controlsShowing = v == View.VISIBLE
            if (controlsShowing) refreshAge() else handler.postDelayed({ refreshAge() }, 300)
            topBar.visibility = if (isLocked || prefs.immersive) View.GONE else v
            handler.removeCallbacks(progressTick)
            if (controlsShowing) handler.post(progressTick)
            if (controlsShowing && dream.choice != null) { handler.removeCallbacks(dreamTick); handler.post(dreamTick) }
            updateSubtitlePosition()
        })
        gestures = GestureLayer(this, this).apply {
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
            text = nextText
            setTextColor(0xFF101116.toInt())
            textSize = 15f
            typeface = uiFont?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
            setPadding(dp(22), dp(13), dp(22), dp(13))
            // Champagne pill: the one accent on screen.
            background = GradientDrawable().apply { cornerRadius = dp(26).toFloat(); setColor(0xFFE6C27A.toInt()) }
            visibility = View.GONE
            setOnClickListener { playNext() }
        }
        skipButton = TextView(this).apply {
            text = "Skip intro  ›"
            setTextColor(0xFF101116.toInt())
            textSize = 15f
            typeface = uiFont?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
            setPadding(dp(22), dp(13), dp(22), dp(13))
            background = GradientDrawable().apply { cornerRadius = dp(26).toFloat(); setColor(0xFFE6C27A.toInt()) }
            visibility = View.GONE
            setOnClickListener {
                skipTarget?.let { seg -> player?.let { p -> seekHistory.record(p.currentPosition, seg.endMs); p.seekTo(seg.endMs) } }
                visibility = View.GONE
            }
        }
        stayButton = TextView(this).apply {
            text = "Stay"
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = uiFont?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
            setPadding(dp(20), dp(13), dp(20), dp(13))
            background = GradientDrawable().apply { cornerRadius = dp(26).toFloat(); setColor(0xCC101116.toInt()); setStroke(dp(1), 0x40F1EEE7) }
            visibility = View.GONE
            setOnClickListener { countdownDismissed = true; resetCountdown() }
        }
        nextRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            addView(stayButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(10) })
            addView(nextButton)
        }
        nextButton.visibility = View.VISIBLE
        abPill = TextView(this).apply {
            setTextColor(0xFF101116.toInt())
            textSize = 13f
            typeface = uiFont?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(0xE6E6C27A.toInt()) }
            visibility = View.GONE
            contentDescription = "A-B repeat. Tap to stop"
            setOnClickListener { ab.clear(); updateAb(); flashNote("A-B repeat off") }
        }
        statsView = TextView(this).apply {
            setTextColor(0xFFE8E6E1.toInt())
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            setLineSpacing(0f, 1.1f)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(0xB3000000.toInt()) }
            visibility = View.GONE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        previewImage = android.widget.ImageView(this).apply {
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) { outline.setRoundRect(0, 0, view.width, view.height, dp(10).toFloat()) }
            }
            visibility = View.GONE
        }
        previewTime = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
            typeface = uiFont?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
            maxLines = 2
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }
        preview = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(2))
            background = GradientDrawable().apply { cornerRadius = dp(13).toFloat(); setColor(0xE6121318.toInt()) }
            visibility = View.INVISIBLE
            addView(previewImage, LinearLayout.LayoutParams(dp(176), dp(99)))
            addView(previewTime, LinearLayout.LayoutParams(dp(184), ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        screenPill = TextView(this).apply {
            setTextColor(0xFF101116.toInt())
            textSize = 14f
            typeface = uiFont?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = GradientDrawable().apply { cornerRadius = dp(22).toFloat(); setColor(0xFFE6C27A.toInt()) }
            visibility = View.GONE
            setOnClickListener { visibility = View.GONE; showOnScreen(true) }
        }
        agePlate = AgePlate.build(this, uiFont)
        screenCover = TextView(this).apply {
            setTextColor(0xCCF1EEE7.toInt())
            textSize = 15f
            gravity = Gravity.CENTER
            uiFont?.let { typeface = it }
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
        }
        contentFrame.addView(screenCover, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(gestures, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(statsView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply { topMargin = dp(14); marginStart = dp(14) })
            addView(preview, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START))
            addView(abPill, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(18) })
            addView(agePlate, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply { topMargin = dp(28); marginStart = dp(36) })
            addView(screenPill, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply { topMargin = dp(76); marginEnd = dp(24) })
            addView(nextRow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                marginEnd = dp(32); bottomMargin = dp(96)
            })
            addView(skipButton, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                marginEnd = dp(32); bottomMargin = dp(96)
            })
            addView(indicator, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            addView(unlockButton, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER_VERTICAL or Gravity.START).apply { marginStart = dp(32) })
        }.also { root ->
            panel = CinemaPanel(this, root).apply {
                onClosed = {
                    panelBack.isEnabled = false
                    if (samplePreview) { samplePreview = false; playerView.subtitleView?.setCues(player?.currentCues?.cues ?: emptyList()) }
                }
            }
        }
    }

    private fun applySubtitleStyle(st: SubtitleStyle) {
        subtitleLook.extraSpacing = st.spacing.extra
        if (!::playerView.isInitialized) return
        playerView.subtitleView?.let { styleSubtitles(it, st) }
        presentation?.subtitles?.let { styleSubtitles(it, st) }
        updateSubtitlePosition()
    }

    private fun styleSubtitles(view: SubtitleView, st: SubtitleStyle) {
        view.apply {
            // The user's choice wins over colours and sizes written into the subtitle file: [SubtitleLook] has already
            // removed the file's styling from each line, and keeps the line spacing it added.
            setApplyEmbeddedStyles(true)
            setApplyEmbeddedFontSizes(false)
            setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * st.size.scale)
            val w = if (st.bold) Typeface.BOLD else Typeface.NORMAL
            val face = when (st.font) {
                com.cinemora.app.core.data.settings.SubtitleFont.Sans -> Typeface.create(Typeface.DEFAULT, w)
                com.cinemora.app.core.data.settings.SubtitleFont.Rounded -> Typeface.create(uiFont ?: Typeface.DEFAULT, w)
                com.cinemora.app.core.data.settings.SubtitleFont.Serif -> Typeface.create(Typeface.SERIF, w)
                com.cinemora.app.core.data.settings.SubtitleFont.Condensed -> Typeface.create("sans-serif-condensed", w)
            }
            val box = ((st.boxOpacity.coerceIn(0, 100) * 255 / 100) shl 24) or st.box.rgb
            setStyle(
                CaptionStyleCompat(
                    st.color.argb,
                    if (st.edge == SubtitleEdge.Box) box else Color.TRANSPARENT,
                    Color.TRANSPARENT,
                    when (st.edge) {
                        SubtitleEdge.Shadow -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
                        SubtitleEdge.Outline -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
                        SubtitleEdge.Raised -> CaptionStyleCompat.EDGE_TYPE_RAISED
                        SubtitleEdge.Box, SubtitleEdge.None -> CaptionStyleCompat.EDGE_TYPE_NONE
                    },
                    Color.BLACK,
                    face,
                )
            )
        }
    }

    /** The chosen height, raised above the time bar and buttons while they show, so lines never sit behind them. */
    private fun updateSubtitlePosition() {
        if (!::playerView.isInitialized) return
        val view = playerView.subtitleView ?: return
        val base = subtitleStyle.position / 100f
        val bar = playerView.findViewById<View>(androidx.media3.ui.R.id.exo_bottom_bar)
        val lift = if (controlsShowing && !isLocked && bar != null && playerView.height > 0) (bar.height + dp(6)).toFloat() / playerView.height else 0f
        view.setBottomPaddingFraction(maxOf(base, lift))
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
            // The notification, lock screen and watches show "Show" over "S1 E2 · Episode" (or the source for films).
            .setMediaMetadata(MediaMetadata.Builder()
                .setTitle(playable.title.substringBefore(" · "))
                .setArtist(playable.title.substringAfter(" · ", "").ifEmpty { playable.origin })
                .setDisplayTitle(playable.title)
                .build())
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
        handler.removeCallbacks(saveTick); handler.removeCallbacks(nextTick); handler.removeCallbacks(retry)
        handler.removeCallbacks(abTick); handler.removeCallbacks(dreamTick)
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
        val exo = ExoPlayer.Builder(this, CinemoraRenderersFactory(this, subtitleDelay, softwareDecoder, sound, subtitleLook))
            .setMediaSourceFactory(DefaultMediaSourceFactory(data))
            // A deeper buffer than the default rides out slow patches on debrid and server streams. Memory stays
            // capped by the default byte limit, so big REMUX files simply buffer fewer seconds. Playback starts after
            // 1 s is buffered (Media3's default; was 2 s) for a quicker first frame; after a stall it waits for 4 s.
            .setLoadControl(
                androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    .setBufferDurationsMs(30_000, 90_000, 1_000, 4_000)
                    .build()
            )
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(seekStepMs)
            .setSeekForwardIncrementMs(seekStepMs)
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
        // This series' own choice (e.g. English audio, subtitles off) wins over the general preference.
        savedTracks?.let { t ->
            val b = exo.trackSelectionParameters.buildUpon()
            t.audio?.let { b.setPreferredAudioLanguages(*(listOf(it) + audioLanguages).distinct().toTypedArray()) }
            if (!t.textOn) b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            else {
                b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                t.text?.let { b.setPreferredTextLanguage(it) }
            }
            exo.trackSelectionParameters = b.build()
        }
        player = exo
        playerView.player = exo
        if (screen.playingThere) presentation?.let { exo.setVideoSurfaceView(it.surface) }
        sessionPlayer = SessionPlayer(exo) { onScreen() }.also { PlaybackService.attach(this, it) }
        exo.setPlaybackSpeed(speed)
        exo.skipSilenceEnabled = audioPrefs.skipSilence
        effects.attach(exo.audioSessionId, audioPrefs)
        cueStarts.clear()
        exo.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) { effects.attach(audioSessionId, audioPrefs) }
            override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                presentation?.subtitles?.setCues(cueGroup.cues)
                if (cueGroup.cues.isEmpty()) return
                val pos = exo.currentPosition
                // Seeking back drops lines after the new position; a new line is one that starts at least 0.4 s later.
                while (cueStarts.isNotEmpty() && cueStarts.last() > pos + 500) cueStarts.removeLast()
                if (cueStarts.isEmpty() || pos - cueStarts.last() > 400) { cueStarts.addLast(pos); while (cueStarts.size > 40) cueStarts.removeFirst() }
            }
            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) { presentation?.setVideoSize(videoSize); handler.post { applyPicture() } }
            override fun onPlaybackStateChanged(state: Int) {
                updateScreenOn()
                if (state == Player.STATE_READY && retries > 0) { retries = 0; flashNote("Back on") }
                if (state == Player.STATE_READY && !reportedStart) { reportedStart = true; report(com.cinemora.app.core.data.sources.PlaybackEvent.Start) }
                if (state == Player.STATE_ENDED) {
                    // The opt-in countdown carries on to the next episode; the Dream Timer's "end of video" stops here.
                    if (prefs.autoNext && !countdownDismissed && playable.nextLabel != null && dream.choice != DreamTimer.END_OF_VIDEO) playNext()
                    else { ended = true; save(); finish() }
                }
            }
            override fun onRenderedFirstFrame() { pictureUp = true; refreshAge() }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updatePipActions()
                refreshAge()
                handler.removeCallbacks(saveTick)
                if (isPlaying) handler.postDelayed(saveTick, 5000) else save()
                handler.post(nextTick)
                if (isPlaying && ab.active) { handler.removeCallbacks(abTick); handler.post(abTick) }
                if (isPlaying && controlsShowing) { handler.removeCallbacks(progressTick); handler.post(progressTick) }
                if (reportedStart && !isPlaying && !ended) report(com.cinemora.app.core.data.sources.PlaybackEvent.Pause)
            }
            override fun onPlayerError(error: PlaybackException) = handleError(error)
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                updateScreenOn()
                when (reason) {
                    Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> headphones.onUnplugPause(android.os.SystemClock.elapsedRealtime())
                    Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST -> headphones.onUserChoice()
                }
            }
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) { handler.removeCallbacks(nextTick); handler.post(nextTick) }
            }

            // A video track that no decoder can handle would otherwise play as sound only.
            override fun onTracksChanged(tracks: Tracks) {
                showPlaying(tracks)
                // The colour pipeline would flatten HDR to SDR: drop it for HDR and Dolby Vision video.
                val vf = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it) } }
                if (effectsRunning && !ColorAdjust.supported(vf)) { colorBlocked = true; handler.post { restartPlayer(); flashNote("Colour is off for HDR video") } }
                val video = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
                if (video.isEmpty() || video.any { it.isSelected } || noPictureShown) return
                noPictureShown = true
                exo.pause()
                val f = video.first().getTrackFormat(0)
                val what = listOfNotNull(f.sampleMimeType?.substringAfter('/')?.uppercase(), f.codecs, if (f.height > 0) "${f.height}p" else null).joinToString(" · ")
                showNoPicture(what)
            }
        })
        effectsRunning = false
        if (color.active && !colorBlocked) effectsRunning = runCatching { exo.setVideoEffects(colorEffects()) }.isSuccess
        exo.addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
            override fun onVideoDecoderInitialized(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) { videoDecoder = decoderName }
            override fun onAudioDecoderInitialized(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) { audioDecoder = decoderName }
            override fun onBandwidthEstimate(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, totalLoadTimeMs: Int, totalBytesLoaded: Long, bitrateEstimate: Long) { bandwidth = bitrateEstimate }
        })
        exo.setMediaItem(buildItem(), startMs)
        exo.prepare()
        exo.playWhenReady = true
        playerView.requestFocus()
        val resumeLine = if (startMs > 0) "Resuming at ${formatTime(startMs)}" + (resumeFrom?.let { " (from $it)" } ?: "") else null
        resumeFrom = null
        val opening = listOfNotNull(playable.note, resumeLine).joinToString("  ·  ")
        if (opening.isNotEmpty() && !prefs.immersive) flashNote(opening)
        handler.post(statsTick)
        handler.postDelayed(saveTick, 5000)
        handler.post(nextTick)
        if (ab.active) handler.post(abTick)
        if (dream.choice != null) handler.post(dreamTick)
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
        val hdr = when (f.colorInfo?.colorTransfer) {
            C.COLOR_TRANSFER_ST2084 -> "HDR"; C.COLOR_TRANSFER_HLG -> "HLG"; else -> null
        }.takeIf { f.sampleMimeType != MimeTypes.VIDEO_DOLBY_VISION }
        val playing = "playing " + listOfNotNull(res, hdr, codec, mbps).joinToString(" ")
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

    // ---------- Cinema panel pages ----------

    private fun openPanel(page: CinemaPanel.Page) {
        playerView.hideController()
        panelBack.isEnabled = true
        panel.open(page)
    }

    /** Refreshes the panel shortly after a track change, once the player reports the new selection. */
    private fun refreshPanelSoon() { handler.postDelayed({ panel.refresh() }, 350) }

    private fun toolsPage() = CinemaPanel.Page("Cinema Tools") {
        section("Picture and sound")
        row("Speed", Speed.label(speed), R.drawable.ic_speed) { panel.push(speedPage()) }
        row("Picture", picture.label, R.drawable.ic_fit) { panel.push(picturePage()) }
        row("Colour", if (colorBlocked) "Off for HDR" else color.summary(), R.drawable.ic_palette) { panel.push(colorPage()) }
        row("Sound", soundSummary(), R.drawable.ic_equalizer) { panel.push(soundPage()) }
        row("Subtitle style", subtitleStyle.let { "${it.size.longLabel} · ${it.color.label}" }, R.drawable.ic_style) { panel.push(subtitleStylePage()) }
        section("Find your place")
        row("Time Machine", if (bookmarks.isEmpty()) null else "${bookmarks.size} bookmark" + if (bookmarks.size == 1) "" else "s", R.drawable.ic_history) { panel.push(timeMachinePage()) }
        row("Repeat last line", null, R.drawable.ic_repeat_line, chevron = false) { panel.close(); repeatLine() }
        if (markers.chapters.isNotEmpty()) row("Chapters", markers.chapterAt(player?.currentPosition ?: 0)?.title ?: "${markers.chapters.size}", R.drawable.ic_chapters) { panel.push(chaptersPage()) }
        row("A-B repeat", abSummary(), R.drawable.ic_ab) { panel.push(abPage()) }
        row("Frame Explorer", null, R.drawable.ic_frame) { panel.push(framePage()) }
        section("Viewing")
        row("Sleep timer", timerSummary(), R.drawable.ic_timer) { panel.push(timerPage()) }
        if (screen.available) row("Second screen", screen.summary, R.drawable.ic_screen) { panel.push(screenPage()) }
        if (AgeRating.titleOf(playable.key) != null && container.connect.enabled.value && container.connect.paired.value.isNotEmpty())
            row("Play on another device", null, R.drawable.ic_screen) { panel.push(handoffPage()) }
        if (container.cast.available) row("Cast", (castVerdict() as? com.cinemora.app.core.cast.CastRules.Verdict.No)?.let { "Not for this video" }, R.drawable.ic_cast) { panel.push(castPage()) }
        toggle("Immersive Cinema Mode", "No title bar, controls hide sooner, no info notes", prefs.immersive) { on -> savePlayerPrefs(prefs.copy(immersive = on)) }
        row("Controls", ControlMode.parse(prefs.controls).label, R.drawable.ic_tools) { panel.push(controlsPage()) }
        section("Expert")
        row(INFO_TITLE, null, R.drawable.ic_stats) { panel.push(infoPage()); handler.post(statsTick) }
        row("Decoder", if (softwareDecoder) "Software" else "Hardware", R.drawable.ic_chip) { panel.push(decoderPage()) }
        note("Gestures and the seek step are in Settings → Player.")
    }

    // ---------- Phase 11 pages ----------

    private fun loadMarkers() {
        lifecycleScope.launch {
            val m = runCatching { container.sources.markers(playable.key) }.getOrNull() ?: return@launch
            // Very short or very long "intro" segments are usually wrong; credits can be any length.
            markers = m.copy(segments = m.segments.filter {
                it.kind == com.cinemora.app.core.data.sources.SegmentKind.Credits || (it.endMs - it.startMs) in 3_000..900_000
            })
            val starts = markers.chapters.map { it.startMs }.filter { it > 0 }
            playerView.setExtraAdGroupMarkers(starts.toLongArray(), BooleanArray(starts.size))
            applyControlMode()
            handler.removeCallbacks(nextTick); handler.post(nextTick)
        }
    }

    private fun chaptersPage() = CinemaPanel.Page("Chapters") {
        val pos = player?.currentPosition ?: 0L
        val current = markers.chapterAt(pos)
        markers.chapters.forEach { c ->
            choice(c.title, formatTime(c.startMs), selected = c == current) {
                player?.let { p -> seekHistory.record(p.currentPosition, c.startMs); p.seekTo(c.startMs) }
                panel.close()
            }
        }
    }

    private fun dreamRemaining(): Long? {
        val p = player ?: return null
        val left = p.duration.takeIf { it != C.TIME_UNSET && it > 0 }?.let { it - p.currentPosition } ?: -1L
        return dream.remaining(android.os.SystemClock.elapsedRealtime(), left, speed)
    }

    private fun timerSummary(): String = when (dream.choice) {
        null -> "Off"
        DreamTimer.END_OF_VIDEO -> "End of video"
        else -> dreamRemaining()?.let { DreamTimer.clock(it) + " left" } ?: "On"
    }

    private fun updateTimerLabel() {
        val label = playerView.findViewById<TextView>(R.id.cin_timer_label) ?: return
        label.text = when (dream.choice) {
            null -> "Sleep"
            DreamTimer.END_OF_VIDEO -> "End"
            else -> dreamRemaining()?.let { DreamTimer.clock(it) } ?: "Sleep"
        }
    }

    private fun timerPage() = CinemaPanel.Page("Sleep timer") {
        if (dream.choice != null) big(timerSummary())
        DreamTimer.choices.forEach { c ->
            choice(DreamTimer.label(c), if (c == DreamTimer.END_OF_VIDEO) "Stops when this video ends" else null, selected = dream.choice == c) { setDreamTimer(c) }
        }
        note("Dream Timer lowers the sound over the last 30 seconds, then pauses and saves your place.")
    }

    private fun setDreamTimer(c: Int?) {
        dream.set(c, android.os.SystemClock.elapsedRealtime())
        handler.removeCallbacks(dreamTick)
        player?.volume = 1f
        if (c != null) handler.post(dreamTick) else updateTimerLabel()
        flashNote(if (c == null) "Sleep timer off" else "Sleep timer · ${DreamTimer.label(c)}")
        panel.refresh()
    }

    private fun abSummary(): String {
        val a = ab.a ?: return "Off"
        val b = ab.b ?: return "A ${formatTime(a)}"
        return "${formatTime(a)} – ${formatTime(b)}"
    }

    private fun updateAb() {
        abPill.text = when {
            ab.active -> "A-B  ${formatTime(ab.a!!)} – ${formatTime(ab.b!!)}   ✕"
            ab.a != null -> "A  ${formatTime(ab.a!!)}  · set B"
            else -> ""
        }
        abPill.visibility = if (ab.a != null && !isInPictureInPictureMode) View.VISIBLE else View.GONE
        playerView.findViewById<TextView>(R.id.cin_ab_label)?.text = when { ab.active -> "A-B on"; ab.a != null -> "Set B"; else -> "A-B" }
        handler.removeCallbacks(abTick)
        if (ab.active) handler.post(abTick)
    }

    private fun pressAb() {
        val p = player ?: return
        flashNote(ab.press(p.currentPosition))
        updateAb()
    }

    private fun abPage() = CinemaPanel.Page("A-B repeat") {
        val pos = player?.currentPosition ?: 0L
        if (ab.a != null) big(abSummary())
        row("Set A here", formatTime(pos), chevron = false) { ab.setA(player?.currentPosition ?: 0L); updateAb(); panel.refresh() }
        row("Set B here", formatTime(pos), chevron = false) {
            if (ab.setB(player?.currentPosition ?: 0L)) { updateAb(); panel.close(); flashNote("Repeating A-B") }
            else flashNote(if (ab.a == null) "Set A first" else "B must be at least 1 s after A")
        }
        if (ab.a != null) row("Clear", null, chevron = false) { ab.clear(); updateAb(); panel.refresh() }
        note("Plays the part between A and B over and over: for a scene, a song or a line you want to catch.")
    }

    private fun preciseTime(ms: Long) = formatTime(ms) + ".%03d".format(ms % 1000)

    private fun stepFrames(n: Int) {
        val p = player ?: return
        p.pause()
        val d = p.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        p.seekTo(FrameStep.target(p.currentPosition, n, p.videoFormat?.frameRate ?: -1f, d))
        handler.postDelayed({ panel.refresh() }, 200)
    }

    private fun framePage() = CinemaPanel.Page("Frame Explorer") {
        val p = player
        val pos = p?.currentPosition ?: 0L
        val fps = p?.videoFormat?.frameRate?.takeIf { it > 0 }
        big(preciseTime(pos))
        note("Frame ${"%,d".format((pos / 1000.0 * (fps ?: 24f)).toLong())} · " + (if (fps != null) "%.3f fps".format(fps) else "24 fps assumed (this file doesn't say)") + " · playback pauses while you step")
        chips(listOf("−10", "−1", "+1", "+10"), -1) { stepFrames(listOf(-10, -1, 1, 10)[it]) }
        markers.thumbnails?.let { view(thumbStrip(pos)) }
        if (android.os.Build.VERSION.SDK_INT >= 29) row("Save frame", "Pictures/Cinemora", R.drawable.ic_camera, chevron = false) { captureFrame(share = false) }
        row("Share frame", null, R.drawable.ic_share, chevron = false) { captureFrame(share = true) }
    }

    /** Five of the server's timeline pictures around this moment, 10 s apart; tap one to go there. */
    private fun thumbStrip(pos: Long): View {
        val source = markers.thumbnails
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(6), 0, dp(6), 0)
            for (k in -2..2) {
                val t = (pos / 10_000 * 10_000 + k * 10_000L).coerceAtLeast(0)
                val img = android.widget.ImageView(this@PlayerActivity).apply {
                    scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                    background = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setColor(0xFF22242B.toInt()); if (k == 0) setStroke(dp(2), 0xFFE6C27A.toInt()) }
                    clipToOutline = true
                    setPadding(if (k == 0) dp(2) else 0, if (k == 0) dp(2) else 0, if (k == 0) dp(2) else 0, if (k == 0) dp(2) else 0)
                    contentDescription = "Go to ${formatTime(t)}"
                    setOnClickListener { player?.let { pl -> pl.pause(); pl.seekTo(t) }; handler.postDelayed({ panel.refresh() }, 200) }
                }
                addView(img, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(3); marginEnd = dp(3) })
                if (source != null) lifecycleScope.launch {
                    val bmp = runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { source.at(t) } }.getOrNull()
                    if (bmp != null) img.setImageBitmap(bmp)
                }
            }
        }
    }

    /** Copies the frame on screen (as decoded, with colour if on) and saves or shares it as a JPEG. */
    private fun captureFrame(share: Boolean) {
        val sv = presentation?.surface ?: playerView.videoSurfaceView as? android.view.SurfaceView
        val vs = player?.videoSize
        if (sv == null || vs == null || vs.width <= 0 || vs.height <= 0) { flashNote("No picture to capture yet"); return }
        val scale = minOf(1f, 3840f / vs.width)
        val bmp = android.graphics.Bitmap.createBitmap((vs.width * scale).roundToInt(), (vs.height * scale).roundToInt(), android.graphics.Bitmap.Config.ARGB_8888)
        runCatching {
            android.view.PixelCopy.request(sv, bmp, { result ->
                if (result == android.view.PixelCopy.SUCCESS) lifecycleScope.launch { storeFrame(bmp, share) } else flashNote("Couldn't capture this frame")
            }, handler)
        }.onFailure { flashNote("Couldn't capture this frame") }
    }

    private suspend fun storeFrame(bmp: android.graphics.Bitmap, share: Boolean) {
        val pos = player?.currentPosition ?: 0L
        val safe = playable.title.replace(Regex("[^A-Za-z0-9 ._-]"), " ").replace(Regex("\\s+"), " ").trim().take(60).ifEmpty { "Frame" }
        val name = "$safe ${formatTime(pos).replace(':', '.')}.jpg"
        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                if (share) {
                    val dir = java.io.File(cacheDir, "frames").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                    val f = java.io.File(dir, name)
                    f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
                    androidx.core.content.FileProvider.getUriForFile(this@PlayerActivity, "$packageName.frames", f)
                } else {
                    val values = android.content.ContentValues().apply {
                        put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
                        put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                        put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_PICTURES + "/Cinemora")
                        put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val uri = contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("no uri")
                    contentResolver.openOutputStream(uri)?.use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
                    contentResolver.update(uri, android.content.ContentValues().apply { put(android.provider.MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
                    uri
                }
            }.getOrNull()
        }
        bmp.recycle()
        if (result == null) { flashNote("Couldn't save the frame"); return }
        if (share) runCatching {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, result).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share frame"))
        } else flashNote("Frame saved to Pictures/Cinemora")
    }

    // ---------- Phase 12 pages ----------

    private fun savePlayerPrefs(updated: com.cinemora.app.core.data.settings.PlayerPrefs) {
        applyPlayerPrefs(updated)
        container.appScope.launch { container.settings.setPlayer(updated) }
    }

    private fun jumpTo(to: Long) {
        player?.let { p -> seekHistory.record(p.currentPosition, to); p.seekTo(to) }
        panel.close()
    }

    private fun timeMachinePage() = CinemaPanel.Page("Time Machine") {
        val pos = player?.currentPosition ?: 0L
        section("Back in what you watched")
        val steps = WatchTrail.STEPS.mapNotNull { (ms, label) -> trail.ago(ms)?.let { label to it } }
        if (steps.isEmpty()) note("After half a minute of watching, you can go back to where you were, however much you've jumped since.")
        steps.forEach { (label, at) -> row(label, formatTime(at), R.drawable.ic_history, chevron = false) { jumpTo(at) } }
        section("Bookmarks")
        row("Bookmark this moment", formatTime(pos), R.drawable.ic_bookmark, chevron = false) {
            bookmarks = Bookmarks.add(bookmarks, player?.currentPosition ?: 0L)
            saveBookmarks(); flashNote("Bookmarked"); panel.refresh()
        }
        bookmarks.forEach { b -> row(formatTime(b), markers.chapterAt(b)?.title, R.drawable.ic_bookmark, chevron = false) { jumpTo(b) } }
        if (bookmarks.isNotEmpty()) row("Clear bookmarks", null, chevron = false) { bookmarks = emptyList(); saveBookmarks(); panel.refresh() }
        lastSessionMs?.let { last ->
            section("Last time")
            row("Where you stopped", formatTime(last), R.drawable.ic_history, chevron = false) { jumpTo(last) }
        }
        val jumps = seekHistory.positions
        if (jumps.isNotEmpty()) {
            section("Before your jumps")
            jumps.forEach { j -> row(formatTime(j), null, R.drawable.ic_history, chevron = false) { jumpTo(j) } }
        }
        note("For a line of dialogue, long-press Subtitles (or Repeat last line in Tools).")
    }

    private fun saveBookmarks() { val k = playable.key; val list = bookmarks; container.appScope.launch { container.settings.setBookmarks(k, list) } }

    private fun colorEffects(): List<androidx.media3.common.Effect> = buildList {
        if (color.brightness != 0) add(androidx.media3.effect.Brightness(color.brightnessEffect))
        if (color.contrast != 0) add(androidx.media3.effect.Contrast(color.contrastEffect))
        if (color.saturation != 0) add(androidx.media3.effect.HslAdjustment.Builder().adjustSaturation(color.saturationEffect).build())
    }

    private fun applyColorLive() {
        val p = player ?: return
        if (effectsRunning && runCatching { p.setVideoEffects(colorEffects()) }.isSuccess) return
        restartPlayer()
    }

    /** The pipeline costs GPU time, so it only exists while colour is on and changed; switching it costs a one-second restart. */
    private fun changeColor(updated: ColorAdjust) {
        color = updated
        savePlayerPrefs(prefs.copy(color = updated.encode()))
        handler.removeCallbacks(applyColorSoon)
        when {
            !updated.active -> if (effectsRunning) restartPlayer()
            effectsRunning -> handler.postDelayed(applyColorSoon, 120)
            else -> handler.postDelayed({ if (color.active && !effectsRunning) restartPlayer() }, 400)
        }
    }

    private fun colorPage() = CinemaPanel.Page("Colour") {
        val supported = !colorBlocked && ColorAdjust.supported(player?.videoFormat)
        if (!supported) note("Colour adjustment isn't offered for HDR and Dolby Vision video: it would flatten the picture to SDR.")
        else {
            toggle("Adjust colour", "Uses the graphics chip while on: a little more battery", color.on) { on -> changeColor(color.copy(on = on)); panel.refresh() }
            if (color.on) {
                fun fmt(v: Float) = v.roundToInt().let { if (it > 0) "+$it" else "$it" }
                slider("Brightness", color.brightness.toFloat(), -50f, 50f, 5f, ::fmt) { changeColor(color.copy(brightness = it.roundToInt())) }
                slider("Contrast", color.contrast.toFloat(), -50f, 50f, 5f, ::fmt) { changeColor(color.copy(contrast = it.roundToInt())) }
                slider("Saturation", color.saturation.toFloat(), -50f, 50f, 5f, ::fmt) { changeColor(color.copy(saturation = it.roundToInt())) }
                row("Reset", null, chevron = false) { changeColor(color.copy(brightness = 0, contrast = 0, saturation = 0)); panel.refresh() }
                note("Kept for every video. Turning it on or off restarts the picture for a moment.")
            }
        }
    }

    private fun resolution(f: androidx.media3.common.Format?) = f?.takeIf { it.width > 0 }?.let { "${it.width}×${it.height}" } ?: "—"

    private fun infoPage() = CinemaPanel.Page(INFO_TITLE) {
        val p = player
        val v = p?.videoFormat
        val a = p?.audioFormat
        val counters = p?.videoDecoderCounters?.also { it.ensureUpdated() }
        section("Video")
        stat("Picture", listOf(resolution(v), Diagnostics.codec(v?.sampleMimeType), Diagnostics.hdr(v)).joinToString(" · "))
        stat("Frame rate", Diagnostics.fps(v))
        stat("Bitrate", Diagnostics.bitrate(v?.bitrate?.toLong() ?: 0))
        stat("Decoder", videoDecoder?.let { "$it · ${Diagnostics.decoderKind(it)}" } ?: "—")
        stat("Dropped frames", counters?.let { Diagnostics.dropped(it.droppedBufferCount, it.renderedOutputBufferCount) } ?: "—")
        stat("Colour", if (effectsRunning) "Adjusted (GPU)" else "Untouched")
        section("Audio")
        stat("Format", listOfNotNull(Diagnostics.codec(a?.sampleMimeType), a?.channelCount?.let { Diagnostics.channels(it) }, a?.sampleRate?.takeIf { it > 0 }?.let { "${it / 1000.0} kHz".replace(".0 ", " ") }).joinToString(" · "))
        stat("Output", if (sound.downmix && (a?.channelCount ?: 0) >= 6) "Mixed to stereo by Cinemora" else "As decoded")
        stat("Decoder", audioDecoder?.let { "$it · ${Diagnostics.decoderKind(it)}" } ?: "—")
        section("Stream")
        stat("From", "${playable.origin} · ${Diagnostics.host(playable.uri)}")
        stat("Buffered ahead", p?.let { "${((it.bufferedPosition - it.currentPosition).coerceAtLeast(0) / 1000)} s" } ?: "—")
        stat("Network", Diagnostics.bitrate(bandwidth))
        toggle("Stats on screen", "A small live box in the corner", prefs.statsOverlay) { on -> savePlayerPrefs(prefs.copy(statsOverlay = on)); handler.post(statsTick) }
    }

    private fun statsText(): String {
        val p = player ?: return ""
        val v = p.videoFormat
        val a = p.audioFormat
        val c = p.videoDecoderCounters?.also { it.ensureUpdated() }
        return listOf(
            "${resolution(v)} ${Diagnostics.codec(v?.sampleMimeType)} ${Diagnostics.hdr(v)} ${Diagnostics.fps(v)}",
            "${Diagnostics.bitrate(v?.bitrate?.toLong() ?: 0)} · ${Diagnostics.decoderKind(videoDecoder)}",
            "dropped ${c?.droppedBufferCount ?: 0} / ${c?.renderedOutputBufferCount ?: 0}",
            "buffer ${((p.bufferedPosition - p.currentPosition).coerceAtLeast(0) / 1000)} s · net ${Diagnostics.bitrate(bandwidth)}",
            "${Diagnostics.codec(a?.sampleMimeType)} ${Diagnostics.channels(a?.channelCount ?: 0)}" + if (sound.downmix && (a?.channelCount ?: 0) >= 6) " → stereo" else "",
        ).joinToString("\n")
    }

    private fun applyImmersive() {
        if (!::playerView.isInitialized) return
        playerView.controllerShowTimeoutMs = if (prefs.immersive) 2000 else 3500
        playerView.findViewById<View>(androidx.media3.ui.R.id.exo_controls_background)?.alpha = if (prefs.immersive) 0.6f else 1f
        if (::topBar.isInitialized) topBar.visibility = if (prefs.immersive || isLocked || !controlsShowing) View.GONE else View.VISIBLE
    }

    private fun pipAction(icon: Int, title: String, cmd: Int) = android.app.RemoteAction(
        android.graphics.drawable.Icon.createWithResource(this, icon), title, title,
        android.app.PendingIntent.getBroadcast(this, cmd, Intent(PIP_ACTION).setPackage(packageName).putExtra(PIP_CMD, cmd),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT),
    )

    private fun updatePipActions() { if (isInPictureInPictureMode) runCatching { setPictureInPictureParams(pipParams()) } }

    private fun controlsPage() = CinemaPanel.Page("Controls") {
        val now = ControlMode.parse(prefs.controls)
        ControlMode.entries.forEach { m ->
            choice(m.label, m.detail, selected = m == now) {
                val updated = prefs.copy(controls = m.name)
                applyPlayerPrefs(updated)
                container.appScope.launch { container.settings.setPlayer(updated) }
                panel.refresh()
            }
        }
        if (playable.nextLabel != null) toggle("Next episode countdown", "Counts down 10 s at the credits, then opens the next episode", prefs.autoNext) { on ->
            val updated = prefs.copy(autoNext = on)
            applyPlayerPrefs(updated)
            container.appScope.launch { container.settings.setPlayer(updated) }
        }
        note("Also in Settings → Player.")
    }

    private fun applyControlMode() {
        if (!::playerView.isInitialized) return
        val m = ControlMode.parse(prefs.controls)
        fun show(id: Int, on: Boolean) { playerView.findViewById<View>(id)?.visibility = if (on) View.VISIBLE else View.GONE }
        val pip = packageManager.hasSystemFeature("android.software.picture_in_picture")
        show(R.id.cin_speed, m != ControlMode.Simple)
        show(R.id.cin_fit, m != ControlMode.Simple)
        show(R.id.cin_pip, m != ControlMode.Simple && pip)
        val power = m == ControlMode.Power || m == ControlMode.Expert
        show(R.id.cin_chapters, power && markers.chapters.isNotEmpty())
        show(R.id.cin_timer, power)
        show(R.id.cin_ab, power)
        show(R.id.cin_stats, m == ControlMode.Expert)
    }

    private fun resetCountdown() {
        if (countdown < 0 && stayButton.visibility == View.GONE) return
        countdown = -1
        nextButton.text = nextText
        stayButton.visibility = View.GONE
    }

    /** Opt-in only (Settings → Player): 10 s at the credits, or as the episode ends; "Stay" cancels it. */
    private fun updateCountdown(p: Player, d: Long, pos: Long) {
        val inCredits = markers.segments.any { it.kind == com.cinemora.app.core.data.sources.SegmentKind.Credits && pos >= it.startMs }
        val eligible = prefs.autoNext && !countdownDismissed && dream.choice != DreamTimer.END_OF_VIDEO && p.isPlaying && (inCredits || d - pos <= 12_000)
        if (!eligible) { resetCountdown(); return }
        countdown = if (countdown < 0) 10 else countdown - 1
        if (countdown <= 0) { playNext(); return }
        nextButton.text = "Next episode in $countdown  ›"
        stayButton.visibility = View.VISIBLE
    }

    /** The card above the timeline while dragging: the server's picture for that moment (when it has them), time and chapter. */
    private fun showPreview(timeBar: View, position: Long) {
        val p = player ?: return
        val d = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return
        val chapter = markers.chapterAt(position)?.title
        previewTime.text = if (chapter != null) "${formatTime(position)}\n$chapter" else formatTime(position)
        if (markers.thumbnails == null) previewImage.visibility = View.GONE
        val root = preview.parent as View
        val rootLoc = IntArray(2).also { root.getLocationInWindow(it) }
        val barLoc = IntArray(2).also { timeBar.getLocationInWindow(it) }
        val w = preview.width.takeIf { it > 0 } ?: dp(184)
        val h = preview.height.takeIf { it > 0 } ?: dp(130)
        val x = barLoc[0] - rootLoc[0] + timeBar.width * (position.toFloat() / d) - w / 2f
        preview.x = x.coerceIn(dp(8).toFloat(), (root.width - w - dp(8)).toFloat().coerceAtLeast(dp(8).toFloat()))
        preview.y = (barLoc[1] - rootLoc[1] - h - dp(10)).toFloat()
        preview.visibility = View.VISIBLE
        requestThumbnail(position)
    }

    /** Only the newest request is fetched; earlier ones that are still loading are skipped, not queued. */
    private fun requestThumbnail(position: Long) {
        previewWanted = position
        val source = markers.thumbnails ?: return
        if (previewJob?.isActive == true) return
        previewJob = lifecycleScope.launch {
            var done = -1L
            while (previewWanted != done && preview.visibility == View.VISIBLE) {
                done = previewWanted
                val bmp = runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { source.at(done) } }.getOrNull()
                if (bmp != null && preview.visibility == View.VISIBLE) { previewImage.setImageBitmap(bmp); previewImage.visibility = View.VISIBLE }
            }
        }
    }

    private fun hidePreview() { preview.visibility = View.INVISIBLE; previewWanted = -1 }

    private fun speedPage() = CinemaPanel.Page("Speed") {
        big(Speed.label(speed))
        chips(Speed.presets.map { Speed.label(it).removeSuffix("×") }, Speed.presets.indexOfFirst { kotlin.math.abs(it - speed) < 0.001f }) { setSpeed(Speed.presets[it]) }
        slider("Fine", speed, Speed.MIN, Speed.MAX, Speed.STEP, { Speed.label(it) }) { setSpeedQuietly(it) }
        chips(listOf("− 0.05", "Normal", "+ 0.05"), -1) { i -> setSpeed(when (i) { 0 -> speed - Speed.STEP; 2 -> speed + Speed.STEP; else -> 1f }) }
        note(if (prefs.rememberSpeed) "Kept for ${delayKey.ifEmpty { "this video" }}. The pitch stays natural." else "This video only (Settings → Player → Remember speed).")
    }

    /** While dragging the slider: change the speed without rebuilding the page under the finger. */
    private fun setSpeedQuietly(value: Float) {
        speed = Speed.clamp(value)
        boostFrom = -1f
        player?.setPlaybackSpeed(speed)
        speedLabel.text = Speed.label(speed)
        if (::panel.isInitialized) panel.refresh()
        if (prefs.rememberSpeed) { val k = delayKey; val sp = speed; container.appScope.launch { container.settings.setSpeed(k, sp) } }
    }

    private fun picturePage() = CinemaPanel.Page("Picture") {
        PictureMode.entries.filter { it != PictureMode.Custom || picture == PictureMode.Custom }.forEach { m ->
            choice(m.label, m.line, m == picture) { setPicture(m); panel.refresh() }
        }
        note("Pinch the video to zoom and drag with two fingers to frame it.")
    }


    private fun decoderPage() = CinemaPanel.Page("Decoder") {
        choice("Hardware", "Smooth and light on battery (recommended)", !softwareDecoder) { if (softwareDecoder) { panel.close(); switchDecoder(false) } }
        choice("Software", "For files the hardware decoder shows wrongly", softwareDecoder) { if (!softwareDecoder) { panel.close(); switchDecoder(true) } }
        note("TrueHD, DTS and other sound formats the phone lacks play through Cinemora's built-in FFmpeg decoder either way.")
    }

    // ----- Audio -----

    private fun audioPage() = CinemaPanel.Page("Audio") {
        val exo = player
        val groups = exo?.currentTracks?.groups?.filter { it.type == C.TRACK_TYPE_AUDIO }.orEmpty()
        val options = groups.flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { g to it } }
        section("Track")
        if (options.isEmpty()) note("No audio tracks to choose from yet.")
        options.forEachIndexed { i, (g, t) ->
            choice(PlayerMath.audioLabel(g.getTrackFormat(t), i), null, g.isTrackSelected(t)) {
                val p = player ?: return@choice
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, t)).build()
                rememberTracks(audio = g.getTrackFormat(t).language)
                refreshPanelSoon()
            }
        }
        section("Sound")
        row("Sound", soundSummary(), R.drawable.ic_equalizer) { panel.push(soundPage()) }
        if (audioPrefs.rememberTracks) note("Your choice is kept for ${delayKey.ifEmpty { "this video" }}.")
    }

    private fun soundSummary(): String {
        val a = audioPrefs
        val parts = listOfNotNull(
            a.eq.label.takeIf { a.eq != com.cinemora.app.core.data.settings.EqPreset.Flat },
            "Dialogue".takeIf { a.dialogue }, "Night".takeIf { a.night }, "Boost".takeIf { a.boost > 0 }, "Bass".takeIf { a.bass > 0 },
        )
        return if (parts.isEmpty()) "Standard" else parts.take(2).joinToString(" · ") + if (parts.size > 2) " +${parts.size - 2}" else ""
    }

    private fun changeSound(change: (com.cinemora.app.core.data.settings.AudioPrefs) -> com.cinemora.app.core.data.settings.AudioPrefs) {
        val before = audioPrefs
        val next = change(before)
        applySound(next)
        container.appScope.launch { container.settings.setAudio(next) }
        // Downmixing is set up when a track starts: restart at the same place.
        if (next.downmix != before.downmix) restartPlayer()
    }

    private fun applySound(a: com.cinemora.app.core.data.settings.AudioPrefs) {
        audioPrefs = a
        sound.dialogue = a.dialogue
        sound.night = a.night
        sound.downmix = a.downmix // read when a track starts
        player?.skipSilenceEnabled = a.skipSilence
        effects.apply(a)
    }

    private fun soundPage() = CinemaPanel.Page("Sound") {
        val a = audioPrefs
        toggle("Dialogue Focus", "Voices lifted over music and effects", a.dialogue) { on -> changeSound { it.copy(dialogue = on) }; panel.refresh() }
        toggle("Night mode", "Loud scenes softer, whispers clearer", a.night) { on -> changeSound { it.copy(night = on) }; panel.refresh() }
        section("Equaliser")
        val presets = com.cinemora.app.core.data.settings.EqPreset.entries
        chips(presets.map { it.label }, presets.indexOf(a.eq)) { i -> changeSound { it.copy(eq = presets[i]) }; panel.refresh() }
        note(a.eq.line)
        slider("Bass", a.bass.toFloat(), 0f, 100f, 5f, { if (it == 0f) "Off" else "+${(it * 0.08f).roundToInt()} dB" }) { v -> changeSound { it.copy(bass = v.roundToInt()) } }
        slider("Loudness boost", a.boost.toFloat(), 0f, 100f, 5f, { if (it == 0f) "Off" else "+${(it / 10).roundToInt()} dB" }) { v -> changeSound { it.copy(boost = v.roundToInt()) } }
        if (!effects.available) note("This phone doesn't offer an equaliser to apps, so Equaliser and Bass have no effect here. Dialogue Focus, Night mode and boost still work.")
        section("More")
        toggle("Surround to stereo", "5.1 and 7.1 mixed for headphones with dialogue kept clear", a.downmix) { on -> changeSound { it.copy(downmix = on) }; panel.refresh() }
        toggle("Skip silence", "Jumps over long quiet stretches", a.skipSilence) { on -> changeSound { it.copy(skipSilence = on) }; panel.refresh() }
        toggle("Remember tracks", "Keep this series' audio and subtitle choice", a.rememberTracks) { on -> changeSound { it.copy(rememberTracks = on) }; panel.refresh() }
    }

    // ----- Subtitles -----

    private fun textTracks(): List<Pair<androidx.media3.common.Tracks.Group, Int>> =
        player?.currentTracks?.groups?.filter { it.type == C.TRACK_TYPE_TEXT }.orEmpty()
            .flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { g to it } }

    private fun subtitleLabel(f: androidx.media3.common.Format, i: Int): String {
        val lang = f.language?.takeIf { it != "und" }?.let { java.util.Locale.forLanguageTag(it).getDisplayLanguage(java.util.Locale.ENGLISH).ifEmpty { it } }
        return listOfNotNull(f.label?.takeIf { it.isNotBlank() && it != lang }, lang).joinToString(" · ").ifEmpty { "Subtitles ${i + 1}" } +
            if (f.selectionFlags and C.SELECTION_FLAG_FORCED != 0) " (forced)" else ""
    }

    private fun subtitlesPage() = CinemaPanel.Page("Subtitles") {
        val exo = player
        val tracks = textTracks()
        val off = exo == null || exo.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) || tracks.none { (g, t) -> g.isTrackSelected(t) }
        row("Repeat last line", null, R.drawable.ic_repeat_line, chevron = false) { panel.close(); repeatLine() }
        section("Track")
        choice("Off", null, off) {
            val p = player ?: return@choice
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
            rememberTracks(textOn = false)
            refreshPanelSoon()
        }
        tracks.forEachIndexed { i, (g, t) ->
            choice(subtitleLabel(g.getTrackFormat(t), i), null, !off && g.isTrackSelected(t)) {
                val p = player ?: return@choice
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, t)).build()
                rememberTracks(textOn = true, text = g.getTrackFormat(t).language)
                refreshPanelSoon()
            }
        }
        section("Add")
        if (com.cinemora.app.core.data.subtitles.SubtitleQuery.fromKey(playable.key) != null) {
            row("Find online", null, R.drawable.ic_search) { panel.push(onlinePage()); searchOnline() }
        }
        row("Load a file", null, R.drawable.ic_file, chevron = false) { panel.close(); pickSubtitle.launch(arrayOf("*/*")) }
        section("Adjust")
        val ms = subtitleDelay.us / 1000
        row("Timing", if (ms == 0L) "In sync" else "%+.1f s".format(ms / 1000.0), R.drawable.ic_timer) { panel.push(delayPage()) }
        row("Style", "${subtitleStyle.size.longLabel} · ${subtitleStyle.font.label}", R.drawable.ic_style) { panel.push(subtitleStylePage()) }
        note("Tip: hold the Subtitles button to repeat the last line.")
    }

    private fun delayPage() = CinemaPanel.Page("Subtitle timing") {
        val ms = subtitleDelay.us / 1000
        big(if (ms == 0L) "0.0 s" else "%+.1f s".format(ms / 1000.0))
        note(when { ms > 0 -> "Subtitles appear later"; ms < 0 -> "Subtitles appear earlier"; else -> "In sync with the file" })
        chips(listOf("−1 s", "−0.1", "+0.1", "+1 s"), -1) { i -> changeDelay(listOf(-1000L, -100L, 100L, 1000L)[i]) }
        section("Sync by ear")
        note("Let it play. Tap each one the moment it happens, for the same line, in either order.")
        row("Dialogue starts", syncByEar.speechMs?.let { "Marked at ${formatTime(it)}" } ?: "Tap when you hear the line", R.drawable.ic_audio, chevron = false) {
            player?.let { syncByEar.speech(it.currentPosition) }; finishSyncByEar()
        }
        row("Subtitle appears", syncByEar.subtitleMs?.let { "Marked at ${formatTime(it)}" } ?: "Tap when its text shows", R.drawable.ic_subtitles, chevron = false) {
            player?.let { syncByEar.subtitle(it.currentPosition) }; finishSyncByEar()
        }
        section("Applies to")
        choice("The whole series", "Every episode of ${delayKey.ifEmpty { "this title" }}", !delayForFile) { setDelayScope(file = false) }
        choice("This video only", "For one file that's out of step", delayForFile) { setDelayScope(file = true) }
        row("Reset to the file's timing", null, R.drawable.ic_replay, chevron = false) { changeDelay(null) }
    }

    private val syncByEar = SyncByEar()

    /** Once both taps are in: move the subtitles by the difference, for this video, and say so. */
    private fun finishSyncByEar() {
        if (!syncByEar.bothTapped) { panel.refresh(); return }
        val fix = syncByEar.correctionMs()
        syncByEar.clear()
        if (fix == null) { flashNote("Those taps were over 30 s apart · try one line again"); panel.refresh(); return }
        delayForFile = true  // a file that's out of step, usually; the choice below can widen it to the series
        changeDelay(fix)
        flashNote(if (fix == 0L) "Already in sync" else "Subtitles moved %+.1f s · kept for this video".format(fix / 1000.0))
    }

    private fun changeDelay(stepMs: Long?) {
        subtitleDelay.us = if (stepMs == null) 0 else (subtitleDelay.us + stepMs * 1000).coerceIn(-30_000_000, 30_000_000)
        player?.let { it.seekTo(it.currentPosition) } // re-pick cues with the new offset
        saveDelay()
        panel.refresh()
    }

    private fun setDelayScope(file: Boolean) {
        delayForFile = file
        saveDelay()
        panel.refresh()
    }

    private fun saveDelay() {
        val ms = subtitleDelay.us / 1000
        val show = delayKey
        val file = playable.key
        val forFile = delayForFile
        container.appScope.launch {
            if (forFile) container.settings.setFileSubtitleDelay(file, ms)
            else { container.settings.setFileSubtitleDelay(file, null); container.settings.setSubtitleDelay(show, ms) }
        }
    }

    private fun subtitleStylePage() = CinemaPanel.Page("Subtitle style") {
        showSampleLine()
        val st = subtitleStyle
        fun set(next: SubtitleStyle) {
            subtitleStyle = next
            applySubtitleStyle(next)
            container.appScope.launch { container.settings.setSubtitleStyle(next) }
            panel.refresh()
        }
        section("Size")
        chips(SubtitleSize.entries.map { it.label }, SubtitleSize.entries.indexOf(st.size)) { set(st.copy(size = SubtitleSize.entries[it])) }
        section("Font")
        val fonts = com.cinemora.app.core.data.settings.SubtitleFont.entries
        chips(fonts.map { it.label }, fonts.indexOf(st.font)) { set(st.copy(font = fonts[it])) }
        section("Colour")
        chips(SubtitleColor.entries.map { it.label }, SubtitleColor.entries.indexOf(st.color)) { set(st.copy(color = SubtitleColor.entries[it])) }
        section("Edge")
        chips(SubtitleEdge.entries.map { it.label }, SubtitleEdge.entries.indexOf(st.edge)) { set(st.copy(edge = SubtitleEdge.entries[it])) }
        if (st.edge == SubtitleEdge.Box) {
            section("Box colour")
            val boxes = com.cinemora.app.core.data.settings.SubtitleBox.entries
            chips(boxes.map { it.label }, boxes.indexOf(st.box)) { set(st.copy(box = boxes[it])) }
            slider("Box darkness", st.boxOpacity.toFloat(), 10f, 100f, 5f, { "${it.roundToInt()}%" }) { v ->
                subtitleStyle = subtitleStyle.copy(boxOpacity = v.roundToInt()); applySubtitleStyle(subtitleStyle)
                val s2 = subtitleStyle; container.appScope.launch { container.settings.setSubtitleStyle(s2) }
            }
        }
        section("Weight")
        chips(listOf("Bold", "Regular"), if (st.bold) 0 else 1) { set(st.copy(bold = it == 0)) }
        section("Line spacing")
        val gaps = com.cinemora.app.core.data.settings.SubtitleSpacing.entries
        chips(gaps.map { it.label }, gaps.indexOf(st.spacing)) { set(st.copy(spacing = gaps[it])); showSampleLine(force = true) }
        slider("Height", st.position.toFloat(), 0f, SubtitleStyle.MAX_POSITION.toFloat(), 1f, { if (it == 0f) "Bottom" else "${it.roundToInt()}%" }) { v ->
            subtitleStyle = subtitleStyle.copy(position = v.roundToInt()); applySubtitleStyle(subtitleStyle)
            val s2 = subtitleStyle; container.appScope.launch { container.settings.setSubtitleStyle(s2) }
        }
        note("Changes show on the video straight away and are kept for everything you watch. Lines move above the controls while they show.")
    }

    /** A sample line on the video while styling, when no real line is on screen. */
    private fun showSampleLine(force: Boolean = false) {
        val p = player
        if (force || p == null || p.currentCues.cues.isEmpty()) {
            samplePreview = true
            // Two lines, so line spacing shows; through the same look as real lines.
            playerView.subtitleView?.setCues(subtitleLook.apply(listOf(androidx.media3.common.text.Cue.Builder().setText("The signal came from the north.\nWe followed it.").build())))
        }
    }

    private fun onlinePage() = CinemaPanel.Page("Subtitles online") {
        val results = onlineResults
        when {
            results == null -> spinner("Searching your subtitle sources…")
            results.isEmpty() -> note("Nothing found for this title. Install a subtitles add-on (Settings → Add-ons), or add your own OpenSubtitles key in Settings → Subtitles.")
            else -> {
                note("Made for the same release as this file comes first: those are usually in sync.")
                results.forEach { r ->
                    val lang = com.cinemora.app.core.data.subtitles.SubLang.name(r.lang)
                    val match = com.cinemora.app.core.data.subtitles.SubtitleFinder.releaseMatch(r.label, playable.release ?: playable.note)
                    choice("$lang · ${r.source}" + if (match >= 3) " · same release" else "", r.label, false) { panel.close(); loadOnline(r) }
                }
            }
        }
    }

    private fun searchOnline() {
        val q = com.cinemora.app.core.data.subtitles.SubtitleQuery.fromKey(playable.key) ?: return
        val finder = container.subtitleFinder
        onlineResults = null
        onlineJob?.cancel()
        onlineJob = lifecycleScope.launch {
            onlineResults = if (!finder.available()) emptyList()
            else finder.find(q, audioLanguages.ifEmpty { listOf("en") }, playable.release ?: playable.note).take(60)
            panel.refresh()
        }
    }

    private fun loadOnline(r: com.cinemora.app.core.data.subtitles.SubtitleResult) {
        val finder = container.subtitleFinder
        lifecycleScope.launch {
            try {
                val url = finder.resolve(r)
                val mime = PlayerMath.subtitleMime(Uri.parse(url).path.orEmpty()) ?: PlayerMath.subtitleMime(r.label) ?: MimeTypes.APPLICATION_SUBRIP
                addSubtitle(Uri.parse(url), "${com.cinemora.app.core.data.subtitles.SubLang.name(r.lang)} · ${r.source}", mime, r.lang)
                flashNote("Subtitles: ${com.cinemora.app.core.data.subtitles.SubLang.name(r.lang)}")
                rememberTracks(textOn = true, text = r.lang)
            } catch (e: Exception) {
                flashNote(e.message ?: "Couldn't load that subtitle")
            }
        }
    }

    /**
     * Subtitle Time Machine: back to where the last line started, so a missed line plays again with its text.
     * Pressing again within a few seconds goes one more line back.
     */
    private fun repeatLine() {
        val p = player ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        repeatDepth = if (now - lastRepeatAt < 4000) repeatDepth + 1 else 0
        lastRepeatAt = now
        val pos = p.currentPosition
        val starts = cueStarts.filter { it <= pos - 300 }
        val target = starts.getOrNull(starts.size - 1 - repeatDepth)
        val textOff = p.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) || textTracks().none { (g, t) -> g.isTrackSelected(t) }
        if (target == null) {
            p.seekTo((pos - 5_000).coerceAtLeast(0))
            showIndicator(if (textOff) "Back 5 s · subtitles are off" else "Back 5 s")
        } else {
            p.seekTo((target - 250).coerceAtLeast(0))
            showIndicator(if (repeatDepth == 0) "Repeating the last line" else "One more line back")
        }
    }

    /** Keeps this series' audio language and subtitle choice, when Remember tracks is on. */
    private fun rememberTracks(audio: String? = null, textOn: Boolean? = null, text: String? = null) {
        if (!audioPrefs.rememberTracks) return
        val cur = savedTracks ?: currentTrackChoice()
        val next = com.cinemora.app.core.data.settings.TrackChoice(
            audio = audio ?: cur.audio,
            text = if (textOn == true) text ?: cur.text else cur.text,
            textOn = textOn ?: cur.textOn,
        )
        savedTracks = next
        val k = delayKey
        container.appScope.launch { container.settings.setTracks(k, next) }
    }

    private fun currentTrackChoice(): com.cinemora.app.core.data.settings.TrackChoice {
        val groups = player?.currentTracks?.groups.orEmpty()
        fun selectedLang(type: Int) = groups.filter { it.type == type }.firstNotNullOfOrNull { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it).language } }
        val textOn = player?.trackSelectionParameters?.disabledTrackTypes?.contains(C.TRACK_TYPE_TEXT) != true && groups.any { it.type == C.TRACK_TYPE_TEXT && it.isSelected }
        return com.cinemora.app.core.data.settings.TrackChoice(selectedLang(C.TRACK_TYPE_AUDIO), selectedLang(C.TRACK_TYPE_TEXT), textOn)
    }

    // ---------- gestures ----------

    /** TV remotes and keyboards: see [TvKeys]. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val a = TvKeys.action(event.keyCode, controlsShowing, isLocked, ::panel.isInitialized && panel.isOpen)
        if (a == TvKey.PassThrough) return super.dispatchKeyEvent(event)
        if (event.action != KeyEvent.ACTION_DOWN) return true
        val exo = player ?: return true
        when (a) {
            TvKey.TogglePlay -> { if (event.repeatCount == 0) { if (exo.isPlaying) exo.pause() else exo.play(); playerView.showController() } }
            TvKey.SeekBack -> onDoubleTap(false)
            TvKey.SeekForward -> onDoubleTap(true)
            TvKey.ShowControls -> playerView.showController()
            TvKey.PassThrough -> Unit
        }
        return true
    }

    override fun controlsVisible() = controlsShowing
    override fun locked() = isLocked

    override fun onTap() {
        if (isLocked) flashUnlock() else if (controlsShowing) playerView.hideController() else playerView.showController()
    }

    override fun onDoubleTap(forward: Boolean) {
        val exo = player ?: return
        val step = if (forward) seekStepMs else -seekStepMs
        // Repeated double-taps add up while the label is still showing.
        seekTotal = if (indicator.visibility == View.VISIBLE && (seekTotal > 0) == forward && seekTotal != 0L) seekTotal + step else step
        val duration = exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        exo.seekTo(PlayerMath.seekTarget(exo.currentPosition, step, duration))
        showIndicator(PlayerMath.seekLabel(seekTotal), keepSeek = true)
        if (abs(seekTotal) >= 15_000 && abs(seekTotal) - abs(step) < 15_000) seekHistory.record(exo.currentPosition - seekTotal + step, exo.currentPosition)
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

    override fun onSeekDrag(dxFraction: Float) {
        val exo = player ?: return
        val duration = exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        if (seekDragStart < 0) seekDragStart = exo.currentPosition
        seekDragOffset = SwipeSeek.offset(dxFraction, duration)
        val target = SwipeSeek.target(seekDragStart, seekDragOffset, duration)
        indicator.text = SwipeSeek.label(target - seekDragStart) + "   " + formatTime(target) + if (duration > 0) " / " + formatTime(duration) else ""
        indicator.visibility = View.VISIBLE
        handler.removeCallbacks(hideIndicator)
    }

    override fun onSeekCommit() {
        val exo = player
        if (exo != null && seekDragStart >= 0 && seekDragOffset != 0L) {
            val duration = exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
            val target = SwipeSeek.target(seekDragStart, seekDragOffset, duration)
            seekHistory.record(seekDragStart, target)
            exo.seekTo(target)
        }
        seekDragStart = -1; seekDragOffset = 0
        handler.removeCallbacks(hideIndicator)
        handler.postDelayed(hideIndicator, 600)
    }

    override fun onHold(start: Boolean) {
        val exo = player ?: return
        if (start && exo.isPlaying) {
            boostFrom = exo.playbackParameters.speed
            exo.setPlaybackSpeed(Speed.BOOST)
            indicator.text = "${Speed.label(Speed.BOOST)}  ››"
            indicator.visibility = View.VISIBLE
            handler.removeCallbacks(hideIndicator)
        } else if (!start && boostFrom > 0) {
            exo.setPlaybackSpeed(boostFrom)
            boostFrom = -1f
            handler.post(hideIndicator)
        }
    }

    override fun onPinch(scaleFactor: Float, panX: Float, panY: Float) {
        if (picture != PictureMode.Custom) {
            customScale = contentFrame.scaleX.takeIf { it > 0 } ?: 1f
            if (picture == PictureMode.Fill || picture == PictureMode.Stretch) { customScale = 1f }
            this.panX = 0f; this.panY = 0f
            picture = PictureMode.Custom
            applyPicture()
        }
        customScale = (customScale * scaleFactor).coerceIn(1f, PictureMode.MAX_SCALE)
        this.panX += panX; this.panY += panY
        applyPicture()
        showIndicator("Zoom ${(customScale * 100).roundToInt()}%")
    }

    override fun onPinchEnd() {
        // Pinched back to the normal size: that's just Fit.
        if (picture == PictureMode.Custom && customScale < 1.03f) setPicture(PictureMode.Fit, announce = false)
        updateFitLabel()
    }

    override fun onTwoFingerTap() {
        val exo = player ?: return
        if (exo.isPlaying) { exo.pause(); showIndicator("Paused") } else { exo.play(); showIndicator("Playing") }
    }

    override fun onThreeFingerTap() {
        val exo = player ?: return
        val texts = exo.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
        if (texts.isEmpty()) { showIndicator("No subtitles in this video"); return }
        val on = texts.any { it.isSelected } && !exo.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
        val b = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, on)
        if (!on && texts.none { it.isSelected }) {
            // Nothing chosen yet: take the first in the user's languages, else the first one.
            val g = texts.firstOrNull { g -> audioLanguages.any { g.getTrackFormat(0).language?.startsWith(it) == true } } ?: texts.first()
            b.setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, 0))
        }
        exo.trackSelectionParameters = b.build()
        showIndicator(if (on) "Subtitles off" else "Subtitles on")
        rememberTracks(textOn = !on)
    }

    // ---------- Cinema Mode controls ----------

    private fun applyPlayerPrefs(pp: com.cinemora.app.core.data.settings.PlayerPrefs) {
        val stepChanged = pp.seekStepSec != prefs.seekStepSec
        prefs = pp
        if (::gestures.isInitialized) gestures.config = GestureLayer.Config(
            swipeSeek = pp.swipeSeek, holdBoost = pp.holdBoost, pinchZoom = pp.pinchZoom,
            twoFingerTap = pp.twoFingerPause, threeFingerTap = pp.threeFingerSubtitles, brightnessVolume = pp.brightnessVolume,
        )
        if (stepChanged) updateStepDescriptions()
        applyControlMode()
        applyImmersive()
        if (::statsView.isInitialized) handler.post(statsTick)
    }

    private fun updateStepDescriptions() {
        if (!::playerView.isInitialized) return
        playerView.findViewById<View>(R.id.cin_rew)?.contentDescription = "Back ${prefs.seekStepSec} seconds"
        playerView.findViewById<View>(R.id.cin_ffwd)?.contentDescription = "Forward ${prefs.seekStepSec} seconds"
    }

    // ---------- 1.8.2: hold the back/forward button to keep seeking ----------
    private var holdDir = 0
    private var holdFrom = -1L
    private var holdTarget = -1L
    private var holdSince = 0L
    private val holdStart = Runnable {
        val exo = player ?: return@Runnable
        holdFrom = exo.currentPosition; holdTarget = holdFrom; holdSince = android.os.SystemClock.uptimeMillis()
        holdTick.run()
    }
    private val holdTick: Runnable = object : Runnable {
        override fun run() {
            val exo = player ?: return
            if (holdDir == 0) return
            val duration = exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
            holdTarget = SwipeSeek.target(holdTarget, holdDir * HoldSeek.tick(android.os.SystemClock.uptimeMillis() - holdSince, seekStepMs), duration)
            handler.removeCallbacks(hideIndicator)
            indicator.text = SwipeSeek.label(holdTarget - holdFrom) + "   " + formatTime(holdTarget) + if (duration > 0) " / " + formatTime(duration) else ""
            indicator.visibility = View.VISIBLE
            playerView.showController()  // keeps the controls from hiding mid-hold
            handler.postDelayed(this, HoldSeek.TICK_MS)
        }
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun holdToSeek(button: View?, forward: Boolean) {
        button ?: return
        button.setOnTouchListener { b, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    holdDir = if (forward) 1 else -1; holdFrom = -1
                    handler.postDelayed(holdStart, android.view.ViewConfiguration.getLongPressTimeout().toLong())
                    false
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(holdStart); handler.removeCallbacks(holdTick)
                    holdDir = 0
                    if (holdFrom < 0) false  // a quick press: the normal click seeks one step
                    else {
                        player?.let { exo -> if (holdTarget != holdFrom) { seekHistory.record(holdFrom, holdTarget); exo.seekTo(holdTarget) } }
                        holdFrom = -1
                        b.isPressed = false
                        handler.postDelayed(hideIndicator, 600)
                        true  // the hold replaced the click
                    }
                }
                else -> false
            }
        }
    }

    private fun bindControls() {
        val v = playerView
        fun action(id: Int, onClick: (View) -> Unit) = v.findViewById<View>(id).setOnClickListener(onClick)
        speedLabel = v.findViewById(R.id.cin_speed_label)
        fitLabel = v.findViewById(R.id.cin_fit_label)
        remaining = v.findViewById(R.id.cin_remaining)
        action(R.id.cin_rew) { seekBy(-seekStepMs) }
        action(R.id.cin_ffwd) { seekBy(seekStepMs) }
        holdToSeek(v.findViewById(R.id.cin_rew), forward = false)
        holdToSeek(v.findViewById(R.id.cin_ffwd), forward = true)
        action(R.id.cin_speed) { openPanel(speedPage()) }
        action(R.id.cin_subs) { openPanel(subtitlesPage()) }
        v.findViewById<View>(R.id.cin_subs).setOnLongClickListener { repeatLine(); true }
        action(R.id.cin_audio) { openPanel(audioPage()) }
        action(R.id.cin_fit) { setPicture(PictureMode.cycle[(PictureMode.cycle.indexOf(picture) + 1) % PictureMode.cycle.size]) }
        v.findViewById<View>(R.id.cin_fit).setOnLongClickListener { openPanel(picturePage()); true }
        action(R.id.cin_chapters) { openPanel(chaptersPage()) }
        action(R.id.cin_timer) { openPanel(timerPage()) }
        action(R.id.cin_ab) { pressAb() }
        action(R.id.cin_stats) { openPanel(infoPage()); handler.post(statsTick) }
        v.findViewById<View>(R.id.cin_ab).setOnLongClickListener { openPanel(abPage()); true }
        action(R.id.cin_pip) { runCatching { enterPictureInPictureMode(pipParams()) } }
        action(R.id.cin_lock) { lock() }
        action(R.id.cin_tools) { openPanel(toolsPage()) }
        remaining.setOnClickListener { showTotal = !showTotal; updateTimes() }
        v.findViewById<DefaultTimeBar>(androidx.media3.ui.R.id.exo_progress)?.addListener(object : androidx.media3.ui.TimeBar.OnScrubListener {
            override fun onScrubStart(timeBar: androidx.media3.ui.TimeBar, position: Long) { scrubFrom = player?.currentPosition ?: -1; showPreview(timeBar as View, position) }
            override fun onScrubMove(timeBar: androidx.media3.ui.TimeBar, position: Long) { showPreview(timeBar as View, position) }
            override fun onScrubStop(timeBar: androidx.media3.ui.TimeBar, position: Long, canceled: Boolean) {
                hidePreview()
                if (!canceled && scrubFrom >= 0) seekHistory.record(scrubFrom, position)
                scrubFrom = -1
            }
        })
        updateStepDescriptions()
        applyControlMode()
        speedLabel.text = Speed.label(speed)
        updateFitLabel()
    }

    private fun seekBy(delta: Long) {
        val exo = player ?: return
        val duration = exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        exo.seekTo(PlayerMath.seekTarget(exo.currentPosition, delta, duration))
        updateTimes()
    }

    /** "−42:10" (or the total, after a tap on it). */
    private fun updateTimes() {
        val p = player ?: return
        val d = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: run { remaining.text = ""; return }
        remaining.text = if (showTotal) formatTime(d) else "−" + formatTime((d - p.currentPosition).coerceAtLeast(0))
    }

    private fun setSpeed(value: Float) {
        speed = Speed.clamp(value)
        boostFrom = -1f
        player?.setPlaybackSpeed(speed)
        speedLabel.text = Speed.label(speed)
        if (prefs.rememberSpeed) { val k = delayKey; val sp = speed; container.appScope.launch { container.settings.setSpeed(k, sp) } }
    }

    private fun updateFitLabel() { if (::fitLabel.isInitialized) fitLabel.text = picture.label.substringBefore(" size") }

    private fun setPicture(mode: PictureMode, announce: Boolean = true) {
        picture = mode
        if (mode != PictureMode.Custom) { customScale = 1f; panX = 0f; panY = 0f }
        applyPicture()
        updateFitLabel()
        if (announce) showIndicator(mode.label)
        if (mode != PictureMode.Custom) container.appScope.launch { container.settings.setPictureMode(mode.name) }
    }

    /** Lays the picture out for [picture]: resize mode, a forced shape, and scale/position for zooms. */
    private fun applyPicture() {
        val frame = contentFrame ?: return
        val size = player?.videoSize
        val natural = if (size != null && size.width > 0 && size.height > 0) size.width * size.pixelWidthHeightRatio / size.height else 0f
        playerView.resizeMode = when (picture) {
            PictureMode.Fill -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            PictureMode.Stretch -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        when (picture) {
            PictureMode.Wide -> frame.setAspectRatio(16f / 9f)
            PictureMode.Classic -> frame.setAspectRatio(4f / 3f)
            else -> if (natural > 0) frame.setAspectRatio(natural)
        }
        frame.post {
            val scale = when (picture) {
                PictureMode.Zoom -> PictureMode.ZOOM_SCALE
                PictureMode.Custom -> customScale
                // One video pixel per screen pixel; may be smaller or larger than the screen.
                PictureMode.Original -> if (size != null && size.width > 0 && frame.width > 0) (size.width.toFloat() / frame.width).coerceIn(0.1f, PictureMode.MAX_SCALE) else 1f
                else -> 1f
            }
            frame.scaleX = scale; frame.scaleY = scale
            if (picture == PictureMode.Custom) {
                // Keep the picture covering its frame: pan only as far as the zoom allows.
                val maxX = (frame.width * (scale - 1f) / 2f).coerceAtLeast(0f)
                val maxY = (frame.height * (scale - 1f) / 2f).coerceAtLeast(0f)
                panX = panX.coerceIn(-maxX, maxX); panY = panY.coerceIn(-maxY, maxY)
                frame.translationX = panX; frame.translationY = panY
            } else { frame.translationX = 0f; frame.translationY = 0f }
        }
    }

    /** Rebuilds the player with the other decoder order, at the same position. */
    private fun switchDecoder(software: Boolean) {
        softwareDecoder = software
        container.appScope.launch { container.settings.setSoftwareDecoder(software) }
        restartPlayer()
        flashNote(if (software) "Software decoder" else "Hardware decoder")
    }

    private fun restartPlayer() {
        val p = player ?: return
        val position = p.currentPosition
        save()
        playerView.player = null
        p.release()
        player = null
        noPictureShown = false
        startPlayback(position)
    }

    private fun showIndicator(text: String, keepSeek: Boolean = false) {
        if (!keepSeek) seekTotal = 0
        indicator.text = text
        indicator.visibility = View.VISIBLE
        handler.removeCallbacks(hideIndicator)
        handler.postDelayed(hideIndicator, 800)
    }

    // ---------- Phase 15: second screen ----------

    private fun presentationDisplay(): android.view.Display? =
        displays.getDisplays(android.hardware.display.DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull()

    /** Notices a USB-C / HDMI screen arriving or leaving; offers it once, and falls back to the phone if it goes. */
    private fun checkScreens(announce: Boolean) {
        val d = presentationDisplay()
        if (d == null) {
            val was = screen.playingThere
            if (was) showOnScreen(false, quiet = true)
            screen = screen.disconnected()
            handler.removeCallbacks(hideScreenPill); screenPill.visibility = View.GONE
            if (was) flashNote("Screen disconnected · playing here")
            return
        }
        val isNew = !screen.available
        screen = screen.connected(d.name)
        if (announce && isNew && prefs.secondScreen && !screen.playingThere && !isInPictureInPictureMode && player != null) {
            screenPill.text = "Play on ${screen.name}  ›"
            screenPill.contentDescription = "Play the video on ${screen.name}"
            screenPill.visibility = View.VISIBLE
            handler.removeCallbacks(hideScreenPill)
            handler.postDelayed(hideScreenPill, 10_000)
        }
    }

    /** Moves the picture to the connected screen (the phone keeps the controls) or back to the phone. */
    private fun showOnScreen(there: Boolean, quiet: Boolean = false) {
        val p = player
        if (there) {
            val d = presentationDisplay() ?: run { flashNote("No connected screen"); return }
            val pres = try {
                ScreenPresentation(this, d).also { it.show() }
            } catch (e: Exception) {
                // The screen went away or refused the window (WindowManager.InvalidDisplayException).
                flashNote("Couldn't use ${screen.name ?: "the screen"}"); return
            }
            presentation = pres
            styleSubtitles(pres.subtitles, subtitleStyle)
            p?.let { pres.setVideoSize(it.videoSize); it.setVideoSurfaceView(pres.surface) }
            screen = screen.show(true)
            screenCover.text = "Playing on ${screen.name}"
            screenCover.visibility = View.VISIBLE
            if (!quiet) flashNote("Playing on ${screen.name}")
        } else {
            presentation?.let { pres -> p?.clearVideoSurfaceView(pres.surface); runCatching { pres.dismiss() } }
            presentation = null
            // Rebinding gives the phone's own picture back to the player.
            if (p != null) { playerView.player = null; playerView.player = p }
            screen = screen.show(false)
            screenCover.visibility = View.GONE
            if (!quiet) flashNote("Playing on this phone")
        }
    }

    private fun screenPage() = CinemaPanel.Page("Second screen") {
        note("The picture goes to the connected screen; this phone keeps the controls. Sound follows Android's audio output (usually the screen over HDMI).")
        choice("This phone", selected = !screen.playingThere) { if (screen.playingThere) showOnScreen(false); panel.refresh() }
        choice(screen.name ?: "Connected screen", "USB-C or HDMI", selected = screen.playingThere) { if (!screen.playingThere) showOnScreen(true); panel.refresh() }
    }

    // ---------- Screen Handoff ----------

    private var handoffWatch: kotlinx.coroutines.Job? = null

    /** Paired Cinemora devices on this Wi-Fi; the chosen one finds its own stream and continues from here. */
    private fun handoffPage(): CinemaPanel.Page {
        val connect = container.connect
        val page = CinemaPanel.Page("Play on another device") {
            val here = connect.nearby.value.filter { it.paired }
            if (here.isEmpty()) spinner("Looking for your paired devices on this Wi-Fi…")
            here.forEach { d -> choice(d.name, "Continue there from ${formatTime(player?.currentPosition ?: 0)}", selected = false) { handOff(d) } }
            note("The other device finds its own copy with its own add-ons and debrid account; no link or login is sent. Cinemora must be open there with Connect on.")
        }
        connect.startDiscovery()
        handoffWatch?.cancel()
        handoffWatch = lifecycleScope.launch {
            try {
                connect.nearby.collect { if (panel.current === page) panel.refresh() else throw kotlinx.coroutines.CancellationException() }
            } finally { connect.stopDiscovery() }
        }
        handler.postDelayed(object : Runnable {
            override fun run() { if (panel.current === page) handler.postDelayed(this, 2_000) else handoffWatch?.cancel() }
        }, 2_000)
        return page
    }

    private fun handOff(d: com.cinemora.app.core.connect.NearbyDevice) {
        val session = sessionNow() ?: return
        handoffWatch?.cancel()
        panel.open(CinemaPanel.Page("Play on another device") { spinner("Sending to ${d.name}…") })
        lifecycleScope.launch {
            val r = runCatching { container.connect.handoff(d.id, session) }
            if (r.isSuccess) { player?.pause(); save(); finish() }
            else panel.open(CinemaPanel.Page("Play on another device") { note(r.exceptionOrNull()?.message ?: "${d.name} didn't answer.") })
        }
    }

    // ---------- Chromecast ----------

    private var castWatch: kotlinx.coroutines.Job? = null
    private var castPageShown: CinemaPanel.Page? = null

    private fun castVerdict() = com.cinemora.app.core.cast.CastRules.check(playable.uri, playable.headers, playable.origin)

    /** Cast devices on the Wi-Fi; looks for them only while this page is open. */
    @OptIn(UnstableApi::class)
    private fun castPage(): CinemaPanel.Page {
        val hub = container.cast
        val page = CinemaPanel.Page("Cast") {
            when (val v = castVerdict()) {
                is com.cinemora.app.core.cast.CastRules.Verdict.No -> note(v.reason + ".")
                com.cinemora.app.core.cast.CastRules.Verdict.Yes -> {
                    val list = hub.devices.value
                    if (list.isEmpty()) spinner("Looking for Chromecasts and Google TVs on this Wi-Fi…")
                    list.forEach { d -> choice(d.name, d.description, selected = false) { startCasting(d) } }
                    note("The Chromecast plays the video itself; this phone becomes the remote. Subtitles stay on the phone. Older Chromecasts can't play some MKV, HEVC or DTS files.")
                }
            }
        }
        castPageShown = page
        if (castVerdict() == com.cinemora.app.core.cast.CastRules.Verdict.Yes) {
            hub.startDiscovery()
            castWatch?.cancel()
            castWatch = lifecycleScope.launch {
                hub.devices.collect {
                    if (panel.current === page) panel.refresh() else { hub.stopDiscovery(); castWatch?.cancel() }
                }
            }
            // Stop scanning when the page closes even if no device ever answers.
            handler.postDelayed(object : Runnable {
                override fun run() { if (panel.current === page) handler.postDelayed(this, 2_000) else { hub.stopDiscovery(); castWatch?.cancel() } }
            }, 2_000)
        }
        return page
    }

    @OptIn(UnstableApi::class)
    private fun startCasting(device: com.cinemora.app.core.cast.CastDevice) {
        val hub = container.cast
        val exo = player ?: return
        val imdb = AgeRating.titleOf(playable.key)
        hub.stopDiscovery(); castWatch?.cancel()
        hub.cast(device, com.cinemora.app.core.cast.CastMedia(
            uri = playable.uri, title = playable.title.substringBefore(" · "), subtitle = playable.title.substringAfter(" · ", "").ifEmpty { null },
            key = playable.key, origin = playable.origin, startMs = exo.currentPosition,
            poster = imdb?.let { "https://images.metahub.space/poster/medium/$it/img" },
        ))
        exo.pause()
        save()
        panel.open(CinemaPanel.Page("Cast") { spinner("Connecting to ${device.name}…") })
        lifecycleScope.launch {
            // Once the Chromecast has it, this screen closes and Cinemora's Cast controls take over.
            val started = kotlinx.coroutines.withTimeoutOrNull(25_000) { hub.state.first { it != null } }
            if (started != null) finish()
            else panel.open(CinemaPanel.Page("Cast") { note("Couldn't reach ${device.name}. Check that it's on the same Wi-Fi and try again.") })
        }
    }

    // ---------- lock ----------

    private fun lock() {
        if (::panel.isInitialized) panel.close()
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

    private var lastSaveAt = 0L
    /** Set when playback resumes from the server's position, for the opening note. */
    private var resumeFrom: String? = null

    /**
     * The screen stays on only while a video is meant to be playing (playing or buffering). Paused, it sleeps on
     * the phone's normal timeout; before, a paused video kept the screen lit indefinitely.
     */
    private fun updateScreenOn() {
        val p = player
        val on = p != null && p.playWhenReady && (p.playbackState == Player.STATE_READY || p.playbackState == Player.STATE_BUFFERING)
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        playerView.keepScreenOn = on
    }

    private fun save() {
        val p = player ?: return
        lastSaveAt = android.os.SystemClock.elapsedRealtime()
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

    /**
     * Connection drops retry by themselves (and at once when the network returns); an expired link goes back
     * to the source for a fresh one and resumes at the same second; anything else is explained plainly.
     */
    private fun handleError(error: PlaybackException) {
        if (isFinishing) return
        val problem = PlayerErrors.describe(error)
        if (problem.transient) {
            val wait = PlayerErrors.retryDelayMs(retries)
            if (wait != null) {
                retries++
                indicator.text = "${problem.title} · trying again"
                indicator.visibility = View.VISIBLE
                handler.removeCallbacks(hideIndicator)
                handler.postDelayed(hideIndicator, wait)
                handler.removeCallbacks(retry)
                handler.postDelayed(retry, wait)
                return
            }
        }
        if (problem.relink && playable.canSwitch) {
            val position = player?.currentPosition ?: 0L
            save()
            setResult(RESULT_RELINK, Intent().putExtra(EXTRA_POSITION, position))
            finish()
            return
        }
        showProblem(problem)
    }

    private fun showProblem(problem: PlaybackProblem) {
        val decoder = problem.title.startsWith("This phone can't decode")
        openPanel(CinemaPanel.Page(problem.title) {
            note(problem.message)
            if (decoder) row(if (softwareDecoder) "Use the hardware decoder" else "Try the software decoder", icon = R.drawable.ic_chip) { panel.close(); switchDecoder(!softwareDecoder) }
            else row("Try again", icon = R.drawable.ic_replay) { panel.close(); retries = 0; player?.prepare() }
            if (playable.canSwitch) row("Choose another source", icon = R.drawable.ic_sources) { openSources() }
            row("Open in another player", icon = R.drawable.ic_pip) { openExternally() }
            row("Close the player", icon = R.drawable.ic_close, chevron = false) { finish() }
        })
    }

    private fun showNoPicture(format: String) {
        if (isFinishing) return
        openPanel(CinemaPanel.Page("No picture on this phone") {
            note("There's no decoder on this phone for this video ($format), so only the sound would play. Another version of the stream (WEB-DL or HDR10) usually works.")
            if (playable.canSwitch) row("Choose another source", icon = R.drawable.ic_sources) { openSources() }
            row("Open in another player", icon = R.drawable.ic_pip) { openExternally() }
            row("Play the sound only", icon = R.drawable.ic_audio) { panel.close(); player?.play() }
            row("Close the player", icon = R.drawable.ic_close, chevron = false) { finish() }
        })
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
        val playing = player?.isPlaying == true
        return PictureInPictureParams.Builder().setAspectRatio(ratio).setActions(listOf(
            pipAction(R.drawable.ic_replay, "Back ${prefs.seekStepSec} seconds", 1),
            pipAction(if (playing) androidx.media3.ui.R.drawable.exo_icon_pause else androidx.media3.ui.R.drawable.exo_icon_play, if (playing) "Pause" else "Play", 2),
            pipAction(R.drawable.ic_forward, "Forward ${prefs.seekStepSec} seconds", 3),
        )).build()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (prefs.pipOnLeave && !screen.playingThere && player?.isPlaying == true && packageManager.hasSystemFeature("android.software.picture_in_picture")) {
            runCatching { enterPictureInPictureMode(pipParams()) }
        }
    }

    override fun onPictureInPictureModeChanged(isInPip: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPip, newConfig)
        playerView.useController = !isInPip && !isLocked
        if (isInPip && ::panel.isInitialized) panel.close()
        if (isInPip) { topBar.visibility = View.GONE; unlockButton.visibility = View.GONE; indicator.visibility = View.GONE; nextRow.visibility = View.GONE; skipButton.visibility = View.GONE; screenPill.visibility = View.GONE; agePlate.visibility = View.GONE; abPill.visibility = View.GONE; hidePreview(); statsView.visibility = View.GONE }
        else if (::abPill.isInitialized) { updateAb(); handler.post(statsTick) }
        if (!isInPip) refreshAge()
    }

    override fun onPause() { super.onPause(); save() }

    override fun onStart() {
        super.onStart()
        com.cinemora.app.core.connect.RemoteBus.target = remote
    }

    override fun onStop() {
        super.onStop()
        if (!isInPictureInPictureMode) player?.pause()
        if (com.cinemora.app.core.connect.RemoteBus.target === remote) com.cinemora.app.core.connect.RemoteBus.target = null
    }

    /** What's playing, as Cinemora Connect describes it (no link, header or login). Main thread. */
    private fun sessionNow(): com.cinemora.app.core.connect.PlaybackSession? {
        val p = player ?: return null
        val tracks = currentTrackChoice()
        val me = container.connect.identity
        return com.cinemora.app.core.connect.PlaybackSession(
            sessionId = playable.key, contentId = playable.key, source = playable.origin, title = playable.title,
            positionMs = p.currentPosition.coerceAtLeast(0), durationMs = p.duration.takeIf { it != C.TIME_UNSET } ?: 0,
            playing = p.isPlaying, speed = speed, audioLanguage = tracks.audio, subtitleLanguage = tracks.text, subtitlesOn = tracks.textOn,
            deviceId = me.id, deviceName = me.name, updatedAt = System.currentTimeMillis(),
        )
    }

    /** Remote control from a paired phone: everything runs on the main thread. */
    private val remote = object : com.cinemora.app.core.connect.RemoteTarget {
        override fun status(): com.cinemora.app.core.connect.PlaybackSession? {
            val latch = java.util.concurrent.CountDownLatch(1)
            var s: com.cinemora.app.core.connect.PlaybackSession? = null
            handler.post { s = runCatching { sessionNow() }.getOrNull(); latch.countDown() }
            latch.await(1, java.util.concurrent.TimeUnit.SECONDS)
            return s
        }

        override fun command(action: String, ms: Long) {
            handler.post {
                val exo = player ?: return@post
                when (action) {
                    "toggle" -> if (exo.isPlaying) exo.pause() else exo.play()
                    "play" -> exo.play()
                    "pause" -> exo.pause()
                    "seekBy" -> { seekBy(ms); showIndicator(PlayerMath.seekLabel(ms)) }
                    "seekTo" -> { exo.seekTo(ms.coerceAtLeast(0)); updateTimes() }
                    "stop" -> { exo.pause(); save(); finish() }
                }
            }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        effects.release()
        runCatching { getSystemService(android.net.ConnectivityManager::class.java).unregisterNetworkCallback(network) }
        runCatching { unregisterReceiver(pipReceiver) }
        runCatching { audio.unregisterAudioDeviceCallback(headphoneWatch) }
        runCatching { displays.unregisterDisplayListener(displayWatch) }
        presentation?.let { runCatching { it.dismiss() } }
        presentation = null
        save()
        if (reportedStart) report(com.cinemora.app.core.data.sources.PlaybackEvent.Stop)
        PlaybackService.detach(sessionPlayer)
        sessionPlayer = null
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
        private const val EXTRA_START = "start"
        private const val EXTRA_RELEASE = "release"
        private const val EXTRA_AGE = "age"
        /** Result when the link stopped working: the app fetches a fresh one and resumes at [EXTRA_POSITION]. */
        const val RESULT_RELINK = 4
        const val EXTRA_POSITION = "position"
        /** Result when the user chose "Next episode". */
        const val RESULT_NEXT = 2
        const val RESULT_SOURCES = 3
        private const val INFO_TITLE = "Playback info"
        private const val PIP_ACTION = "com.cinemora.app.PIP"
        private const val PIP_CMD = "cmd"

        fun start(context: Context, p: Playable) { context.startActivity(intent(context, p)) }

        fun intent(context: Context, p: Playable): Intent =
                Intent(context, PlayerActivity::class.java)
                    .putExtra(EXTRA_URI, p.uri).putExtra(EXTRA_TITLE, p.title)
                    .putExtra(EXTRA_KEY, p.key).putExtra(EXTRA_ORIGIN, p.origin)
                    .putStringArrayListExtra(EXTRA_HEADERS, ArrayList(p.headers.flatMap { listOf(it.key, it.value) }))
                    .putStringArrayListExtra(EXTRA_SUBS, ArrayList(p.subtitles.flatMap { listOf(it.first, it.second.orEmpty()) }))
                    .putExtra(EXTRA_NEXT, p.nextLabel)
                    .putExtra(EXTRA_NOTE, p.note).putExtra(EXTRA_SWITCH, p.canSwitch)
                    .apply { p.startMs?.let { putExtra(EXTRA_START, it) } }
                    .putExtra(EXTRA_RELEASE, p.release)
                    .putExtra(EXTRA_AGE, p.ageRating)

        fun formatTime(ms: Long): String {
            val s = ms / 1000
            return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
        }
    }
}
