package com.cinemora.app

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.media3.common.MimeTypes
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cinemora.app.core.player.GestureLayer
import com.cinemora.app.core.player.TapTracker
import com.cinemora.app.core.player.PlayerMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper
import java.time.Duration

@RunWith(AndroidJUnit4::class)
class PlayerGestureTest {
    private val events = mutableListOf<String>()
    private var controls = false
    private var locked = false
    private var childTouches = 0
    private var lastDrag = 0f
    private lateinit var layer: GestureLayer

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        layer = GestureLayer(ctx, object : GestureLayer.Callbacks {
            override fun controlsVisible() = controls
            override fun locked() = locked
            override fun onTap() { events += "tap" }
            override fun onDoubleTap(forward: Boolean) { events += if (forward) "seek+" else "seek-" }
            override fun onBrightness(delta: Float) { events += if (delta > 0) "bright+" else "bright-" }
            override fun onVolume(delta: Float) { events += if (delta > 0) "vol+" else "vol-" }
            override fun onGestureEnd() { events += "end" }
            override fun onSeekDrag(dxFraction: Float) { lastDrag = dxFraction; if ("drag" !in events) events += "drag" }
            override fun onSeekCommit() { events += "commit" }
            override fun onHold(start: Boolean) { events += if (start) "hold" else "release" }
            override fun onPinch(scaleFactor: Float, panX: Float, panY: Float) { if ("pinch" !in events) events += "pinch" }
            override fun onPinchEnd() { events += "pinchEnd" }
            override fun onTwoFingerTap() { events += "two" }
            override fun onThreeFingerTap() { events += "three" }
        })
        layer.addView(object : View(ctx) {
            override fun onTouchEvent(event: MotionEvent): Boolean { childTouches++; return true }
        })
        layer.measure(View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY))
        layer.layout(0, 0, 2000, 1000)
    }

    private var t = 1_000L
    private fun ev(action: Int, x: Float, y: Float, down: Long) = MotionEvent.obtain(down, t, action, x, y, 0).also { layer.dispatchTouchEvent(it); it.recycle() }

    private fun tap(x: Float, y: Float) {
        val down = t
        ev(MotionEvent.ACTION_DOWN, x, y, down); t += 40
        ev(MotionEvent.ACTION_UP, x, y, down); t += 60
    }

    private fun swipe(x: Float, fromY: Float, toY: Float) {
        val down = t
        ev(MotionEvent.ACTION_DOWN, x, fromY, down)
        for (i in 1..10) { t += 16; ev(MotionEvent.ACTION_MOVE, x, fromY + (toY - fromY) * i / 10, down) }
        t += 16; ev(MotionEvent.ACTION_UP, x, toY, down); t += 400
    }

    private fun settle() = ShadowLooper.idleMainLooper(TapTracker.DOUBLE_MS + 50L, java.util.concurrent.TimeUnit.MILLISECONDS)

    @Test fun singleTapShowsControls() { tap(1000f, 500f); settle(); assertEquals(listOf("tap"), events) }

    @Test fun doubleTapSeeksBySide() {
        tap(1700f, 500f); tap(1700f, 500f); settle()
        t += TapTracker.STREAK_MS  // let the seek streak end, or the next tap would seek at once
        tap(300f, 500f); tap(300f, 500f); settle()
        assertEquals(listOf("seek+", "seek-"), events)
    }

    @Test fun verticalSwipesChangeBrightnessAndVolume() {
        swipe(300f, 700f, 300f)
        assertTrue(events.first() == "bright+" && events.last() == "end" && "vol+" !in events)
        events.clear()
        swipe(1700f, 300f, 700f)
        assertTrue(events.first() == "vol-" && events.last() == "end")
    }

    @Test fun edgeAndHorizontalSwipesAreIgnored() {
        swipe(300f, 20f, 500f)       // starts in the status-bar zone
        val down = t
        ev(MotionEvent.ACTION_DOWN, 500f, 500f, down)
        for (i in 1..10) { t += 16; ev(MotionEvent.ACTION_MOVE, 500f + i * 60, 505f, down) }
        ev(MotionEvent.ACTION_UP, 1100f, 505f, down); settle()
        assertTrue(events.none { it.startsWith("bright") || it.startsWith("vol") })
    }

    @Test fun visibleControlsBackgroundStillTakesTaps() {
        // 1.8.1: with the controls up, only buttons and the timeline take touches; the rest is still a tap (hide) or double-tap.
        controls = true
        tap(1000f, 500f); settle()
        assertEquals(listOf("tap"), events)
        assertEquals(0, childTouches)
    }

    @Test fun lockedBlocksGesturesButReportsTaps() {
        locked = true; controls = true
        swipe(300f, 700f, 300f)
        tap(1700f, 500f); tap(1700f, 500f); settle()
        assertEquals(0, childTouches)
        assertTrue(events.none { it.startsWith("bright") || it.startsWith("seek") })
    }

    @Test fun seekMath() {
        assertEquals(0L, PlayerMath.seekTarget(4_000, -10_000, 60_000))
        assertEquals(59_500L, PlayerMath.seekTarget(55_000, 10_000, 60_000))
        assertEquals(25_000L, PlayerMath.seekTarget(15_000, 10_000, 0)) // unknown duration
        assertEquals("+30 s", PlayerMath.seekLabel(30_000))
        assertEquals("−10 s", PlayerMath.seekLabel(-10_000))
    }

    @Test fun subtitleTypes() {
        assertEquals(MimeTypes.APPLICATION_SUBRIP, PlayerMath.subtitleMime("Movie.EN.srt"))
        assertEquals(MimeTypes.TEXT_VTT, PlayerMath.subtitleMime("https://x/sub.vtt?token=1"))
        assertEquals(MimeTypes.TEXT_SSA, PlayerMath.subtitleMime("anime.ASS"))
        assertNull(PlayerMath.subtitleMime("movie.mkv"))
    }

    private fun multi(action: Int, xs: List<Float>, y: Float, down: Long) {
        val props = xs.indices.map { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }.toTypedArray()
        val coords = xs.map { x -> MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = 1f } }.toTypedArray()
        MotionEvent.obtain(down, t, action, xs.size, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0).also { layer.dispatchTouchEvent(it); it.recycle() }
    }

    /** Fingers land one after another and lift together quickly, without moving. */
    private fun fingerTap(n: Int) {
        val down = t
        val xs = (0 until n).map { 800f + it * 150f }
        ev(MotionEvent.ACTION_DOWN, xs[0], 500f, down)
        for (k in 2..n) { t += 10; multi(MotionEvent.ACTION_POINTER_DOWN or ((k - 1) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), xs.take(k), 500f, down) }
        t += 60
        for (k in n downTo 2) { multi(MotionEvent.ACTION_POINTER_UP or ((k - 1) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), xs.take(k), 500f, down); t += 5 }
        ev(MotionEvent.ACTION_UP, xs[0], 500f, down); t += 400
    }

    @Test fun horizontalSwipeSeeksOnRelease() {
        val down = t
        ev(MotionEvent.ACTION_DOWN, 500f, 500f, down)
        for (i in 1..10) { t += 16; ev(MotionEvent.ACTION_MOVE, 500f + i * 50, 505f, down) }
        ev(MotionEvent.ACTION_UP, 1000f, 505f, down); settle()
        assertEquals(listOf("drag", "commit"), events)
        assertEquals(0.25f, lastDrag, 0.01f)
    }

    @Test fun swipeSeekCanBeSwitchedOff() {
        layer.config = GestureLayer.Config(swipeSeek = false, brightnessVolume = false)
        val down = t
        ev(MotionEvent.ACTION_DOWN, 500f, 500f, down)
        for (i in 1..10) { t += 16; ev(MotionEvent.ACTION_MOVE, 500f + i * 50, 505f, down) }
        ev(MotionEvent.ACTION_UP, 1000f, 505f, down)
        swipe(300f, 700f, 300f); settle()
        assertTrue(events.none { it == "drag" || it.startsWith("bright") })
    }

    @Test fun multiFingerTaps() {
        fingerTap(2); settle()
        fingerTap(3); settle()
        assertEquals(listOf("two", "three"), events)
        events.clear()
        layer.config = GestureLayer.Config(twoFingerTap = false)
        fingerTap(2); settle()
        assertTrue("two" !in events && "tap" !in events)
    }

    @Test fun holdBoostsUntilRelease() {
        t = SystemClock.uptimeMillis()
        val down = t
        ev(MotionEvent.ACTION_DOWN, 1000f, 500f, down)
        ShadowLooper.idleMainLooper(ViewConfiguration.getLongPressTimeout() + 100L, java.util.concurrent.TimeUnit.MILLISECONDS)
        t = SystemClock.uptimeMillis()
        ev(MotionEvent.ACTION_UP, 1000f, 500f, down); settle()
        assertEquals(listOf("hold", "release"), events)
    }

    @Suppress("unused") private val unused = Duration.ZERO to SystemClock.uptimeMillis()
}
