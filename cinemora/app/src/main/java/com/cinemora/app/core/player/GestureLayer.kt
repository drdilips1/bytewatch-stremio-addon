package com.cinemora.app.core.player

import android.annotation.SuppressLint
import android.content.Context
import android.view.GestureDetector
import android.view.MotionEvent
import android.widget.FrameLayout
import kotlin.math.abs

/**
 * Wraps the player and handles touch while the controls are hidden (or the screen is locked):
 * tap shows the controls, double-tap on the left/right seeks, vertical swipes on the left/right half
 * change brightness/volume. While the controls are showing, touches go to the controls as normal.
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
    }

    private enum class Mode { None, Brightness, Volume, Ignored }
    private var mode = Mode.None
    private var intercepting = false

    private val detector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean { cb.onTap(); return true }
        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (!cb.locked()) cb.onDoubleTap(forward = e.x > width / 2f)
            return true
        }
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (cb.locked() || e1 == null || height == 0) return false
            if (mode == Mode.None) {
                val totalX = abs(e2.x - e1.x)
                val totalY = abs(e2.y - e1.y)
                if (totalX < 12 && totalY < 12) return false
                // Swipes starting at the very top or bottom edge belong to the system bars.
                val edge = e1.y < height * 0.08f || e1.y > height * 0.92f
                mode = when {
                    edge || totalX > totalY -> Mode.Ignored
                    e1.x < width / 2f -> Mode.Brightness
                    else -> Mode.Volume
                }
            }
            val delta = dy / height * 1.4f
            when (mode) {
                Mode.Brightness -> cb.onBrightness(delta)
                Mode.Volume -> cb.onVolume(delta)
                else -> Unit
            }
            return true
        }
    })

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) intercepting = cb.locked() || !cb.controlsVisible()
        if (!intercepting) return super.dispatchTouchEvent(ev)
        detector.onTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            if (mode == Mode.Brightness || mode == Mode.Volume) cb.onGestureEnd()
            mode = Mode.None
        }
        return true
    }
}
