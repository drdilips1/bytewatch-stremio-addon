package com.cinemora.app.core.player

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Wraps the player and handles touch while the controls are hidden (or the screen is locked):
 * tap shows the controls, double-tap left/right seeks, a sideways swipe scrubs, holding plays at 2×,
 * vertical swipes on the left/right half change brightness/volume, pinch zooms and pans the picture,
 * a two-finger tap pauses and a three-finger tap turns subtitles on or off. Each can be switched off in
 * Settings → Player. While the controls are showing, touches on a button or the timeline go to it as normal,
 * and the rest of the screen still takes taps and double-taps (see [TapTracker]).
 */
@SuppressLint("ViewConstructor")
class GestureLayer(context: Context, private val cb: Callbacks) : FrameLayout(context) {
    interface Callbacks {
        fun controlsVisible(): Boolean
        fun locked(): Boolean
        fun onTap()
        fun onDoubleTap(forward: Boolean)
        /** [delta] is a fraction of the screen height; positive means swipe up. */
        fun onBrightness(delta: Float)
        fun onVolume(delta: Float)
        fun onGestureEnd()
        /** [dxFraction] is the whole swipe so far, as a fraction of the width (negative = back). */
        fun onSeekDrag(dxFraction: Float)
        fun onSeekCommit()
        fun onHold(start: Boolean)
        fun onPinch(scaleFactor: Float, panX: Float, panY: Float)
        fun onPinchEnd()
        fun onTwoFingerTap()
        fun onThreeFingerTap()
    }

    /** Which gestures are on (from Settings → Player). Tap and double-tap are always on. */
    data class Config(
        val swipeSeek: Boolean = true,
        val holdBoost: Boolean = true,
        val pinchZoom: Boolean = true,
        val twoFingerTap: Boolean = true,
        val threeFingerTap: Boolean = true,
        val brightnessVolume: Boolean = true,
    )

    var config = Config()
        set(value) { field = value; detector.setIsLongpressEnabled(value.holdBoost) }

    private enum class Mode { None, Brightness, Volume, Seek, Ignored }
    private var mode = Mode.None
    private var intercepting = false
    private var holding = false

    // Multi-finger state for one touch sequence.
    private var maxPointers = 0
    private var downAt = 0L
    private var multiMoved = false
    private var pinching = false
    private var lastFocusX = 0f
    private var lastFocusY = 0f
    private val startX = FloatArray(4)
    private val startY = FloatArray(4)

    private val taps = TapTracker()
    private val tapHandler = android.os.Handler(android.os.Looper.getMainLooper())
    // Posted [TapTracker.DOUBLE_MS] after a lone tap and cancelled by the next one, so firing means the wait is over.
    private val confirmTap = Runnable { if (taps.confirmSingle(Long.MAX_VALUE)) cb.onTap() }

    private fun onQuickTap(e: MotionEvent) {
        if (cb.locked()) { taps.reset(); tapHandler.removeCallbacks(confirmTap); cb.onTap(); return }
        when (val a = taps.onTap(e.eventTime, forward = e.x > width / 2f)) {
            TapTracker.Action.Wait -> { tapHandler.removeCallbacks(confirmTap); tapHandler.postDelayed(confirmTap, TapTracker.DOUBLE_MS) }
            is TapTracker.Action.Seek -> { tapHandler.removeCallbacks(confirmTap); cb.onDoubleTap(a.forward) }
        }
    }

    private val detector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        // Taps are timed by [TapTracker], not by the detector's double-tap (which only counts pairs).
        override fun onSingleTapUp(e: MotionEvent): Boolean { onQuickTap(e); return true }
        override fun onLongPress(e: MotionEvent) {
            if (cb.locked() || !config.holdBoost || maxPointers > 1 || mode != Mode.None) return
            holding = true
            cb.onHold(true)
        }
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (cb.locked() || e1 == null || height == 0 || width == 0 || maxPointers > 1 || holding) return false
            if (mode == Mode.None) {
                val totalX = abs(e2.x - e1.x)
                val totalY = abs(e2.y - e1.y)
                if (totalX < 16 && totalY < 16) return false
                // Swipes starting at the very edges belong to the system bars and back gesture.
                val edgeY = e1.y < height * 0.08f || e1.y > height * 0.92f
                val edgeX = e1.x < width * 0.04f || e1.x > width * 0.96f
                mode = when {
                    edgeY || edgeX -> Mode.Ignored
                    totalX > totalY -> if (config.swipeSeek) Mode.Seek else Mode.Ignored
                    !config.brightnessVolume -> Mode.Ignored
                    e1.x < width / 2f -> Mode.Brightness
                    else -> Mode.Volume
                }
            }
            when (mode) {
                Mode.Brightness -> cb.onBrightness(dy / height * 1.4f)
                Mode.Volume -> cb.onVolume(dy / height * 1.4f)
                Mode.Seek -> cb.onSeekDrag((e2.x - e1.x) / width)
                else -> Unit
            }
            return true
        }
    }).apply { setOnDoubleTapListener(null) }

    private val scale = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(d: ScaleGestureDetector): Boolean {
            if (!config.pinchZoom || cb.locked()) return false
            lastFocusX = d.focusX; lastFocusY = d.focusY
            return true
        }
        override fun onScale(d: ScaleGestureDetector): Boolean {
            val panX = d.focusX - lastFocusX
            val panY = d.focusY - lastFocusY
            lastFocusX = d.focusX; lastFocusY = d.focusY
            if (!pinching && abs(d.scaleFactor - 1f) < 0.01f && hypot(panX, panY) < 2f) return false
            pinching = true
            multiMoved = true
            cb.onPinch(d.scaleFactor, panX, panY)
            return true
        }
    }).apply { isQuickScaleEnabled = false }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            // With the controls up, a touch on a button or the timeline is theirs; anywhere else is still a tap or double-tap.
            intercepting = cb.locked() || !cb.controlsVisible() || !onControl(ev.x, ev.y)
            // While seeking in a row, a long press must not start 2× playback between taps.
            detector.setIsLongpressEnabled(config.holdBoost && !taps.streaking(ev.eventTime))
            maxPointers = 1; multiMoved = false; pinching = false; downAt = SystemClock.uptimeMillis()
        }
        if (!intercepting) return super.dispatchTouchEvent(ev)

        when (ev.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (maxPointers == 1) {
                    // A second finger: this is a pinch or multi-finger tap, not a swipe or tap.
                    val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
                    detector.onTouchEvent(cancel); cancel.recycle()
                    endSingle()
                }
                maxPointers = maxOf(maxPointers, ev.pointerCount)
                for (i in 0 until minOf(ev.pointerCount, 4)) { startX[i] = ev.getX(i); startY[i] = ev.getY(i) }
            }
            MotionEvent.ACTION_MOVE -> if (maxPointers > 1) {
                val slop = 24 * resources.displayMetrics.density
                for (i in 0 until minOf(ev.pointerCount, 4)) if (hypot(ev.getX(i) - startX[i], ev.getY(i) - startY[i]) > slop) multiMoved = true
            }
        }

        if (maxPointers > 1) scale.onTouchEvent(ev) else detector.onTouchEvent(ev)

        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            if (maxPointers > 1) {
                if (pinching) cb.onPinchEnd()
                val quick = SystemClock.uptimeMillis() - downAt < 350
                if (ev.actionMasked == MotionEvent.ACTION_UP && quick && !multiMoved && !cb.locked()) {
                    if (maxPointers == 2 && config.twoFingerTap) cb.onTwoFingerTap()
                    if (maxPointers == 3 && config.threeFingerTap) cb.onThreeFingerTap()
                }
            } else endSingle(commit = ev.actionMasked == MotionEvent.ACTION_UP)
            mode = Mode.None
        }
        return true
    }

    private val hitRect = android.graphics.Rect()

    /** Whether ([x], [y]) is on something the user can press or drag in the controls: a button, an action or the timeline. */
    private fun onControl(x: Float, y: Float): Boolean {
        val big = width * height / 3
        fun search(v: android.view.View): Boolean {
            if (v.visibility != VISIBLE || v.alpha < 0.05f) return false
            hitRect.set(0, 0, v.width, v.height)
            if (v !== this) offsetDescendantRectToMyCoords(v, hitRect)
            if (!hitRect.contains(x.toInt(), y.toInt())) return false
            val pressable = v !== this && (v.isClickable || v.isLongClickable || v is androidx.media3.ui.TimeBar) && v.width * v.height < big
            if (pressable) return true
            if (v is android.view.ViewGroup) for (i in v.childCount - 1 downTo 0) if (search(v.getChildAt(i))) return true
            return false
        }
        return search(this)
    }

    override fun onDetachedFromWindow() { tapHandler.removeCallbacks(confirmTap); super.onDetachedFromWindow() }

    private fun endSingle(commit: Boolean = false) {
        when (mode) {
            Mode.Brightness, Mode.Volume -> cb.onGestureEnd()
            Mode.Seek -> if (commit) cb.onSeekCommit() else cb.onSeekDrag(0f).also { cb.onSeekCommit() }
            else -> Unit
        }
        if (holding) { holding = false; cb.onHold(false) }
        mode = Mode.None
    }
}
