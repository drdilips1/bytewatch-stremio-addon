package com.cinemora.app

import android.os.SystemClock
import android.view.MotionEvent
import android.widget.Button
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cinemora.app.core.data.metadata.Tmdb
import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleType
import com.cinemora.app.core.player.AgeSchedule
import com.cinemora.app.core.player.GestureLayer
import com.cinemora.app.core.player.TapTracker
import com.cinemora.app.feature.details.RatingFit
import com.cinemora.app.feature.home.HeroPicker
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class Release181Test {
    // ---------- double-tap ----------

    @Test fun twoTapsSeekAndFurtherTapsKeepSeeking() {
        val t = TapTracker()
        assertEquals(TapTracker.Action.Wait, t.onTap(1_000, forward = true))
        assertEquals(TapTracker.Action.Seek(true), t.onTap(1_250, forward = true))
        // Third, fourth tap: each one seeks at once, no pairs needed.
        assertEquals(TapTracker.Action.Seek(true), t.onTap(1_700, forward = true))
        assertEquals(TapTracker.Action.Seek(true), t.onTap(2_300, forward = true))
        // The streak ended: a lone tap waits again, and no stray "show controls" from the streak.
        assertFalse(t.confirmSingle(2_400))
        assertEquals(TapTracker.Action.Wait, t.onTap(3_500, forward = false))
        assertFalse("too early", t.confirmSingle(3_700))
        assertTrue(t.confirmSingle(3_860))
        assertFalse("only once", t.confirmSingle(4_000))
    }

    @Test fun slowSecondTapIsTwoSingleTaps() {
        val t = TapTracker()
        t.onTap(0, forward = false)
        assertTrue(t.confirmSingle(TapTracker.DOUBLE_MS))
        assertEquals(TapTracker.Action.Wait, t.onTap(500, forward = false))
    }

    @Test fun doubleTapSeeksEvenWithTheControlsShowing() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        var seeks = 0; var taps = 0; var clicks = 0
        val layer = GestureLayer(activity, object : GestureLayer.Callbacks {
            override fun controlsVisible() = true
            override fun locked() = false
            override fun onTap() { taps++ }
            override fun onDoubleTap(forward: Boolean) { seeks++ }
            override fun onBrightness(delta: Float) {}
            override fun onVolume(delta: Float) {}
            override fun onGestureEnd() {}
            override fun onSeekDrag(dxFraction: Float) {}
            override fun onSeekCommit() {}
            override fun onHold(start: Boolean) {}
            override fun onPinch(scaleFactor: Float, panX: Float, panY: Float) {}
            override fun onPinchEnd() {}
            override fun onTwoFingerTap() {}
            override fun onThreeFingerTap() {}
        })
        val button = Button(activity).apply { setOnClickListener { clicks++ } }
        layer.addView(button, FrameLayout.LayoutParams(100, 100))
        activity.setContentView(layer, FrameLayout.LayoutParams(1000, 600))
        layer.measure(android.view.View.MeasureSpec.makeMeasureSpec(1000, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(600, android.view.View.MeasureSpec.EXACTLY))
        layer.layout(0, 0, 1000, 600)

        fun tap(x: Float, y: Float) {
            val now = SystemClock.uptimeMillis()
            MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0).also { layer.dispatchTouchEvent(it); it.recycle() }
            MotionEvent.obtain(now, now + 40, MotionEvent.ACTION_UP, x, y, 0).also { layer.dispatchTouchEvent(it); it.recycle() }
        }
        tap(800f, 300f); tap(800f, 300f)
        assertEquals("the background of the controls still takes a double-tap", 1, seeks)
        tap(800f, 300f)
        assertEquals("and keeps seeking", 2, seeks)
        tap(50f, 50f)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals("a button is still a button", 1, clicks)
        assertEquals(2, seeks)
    }

    // ---------- age rating ----------

    @Test fun ageRatingComesBackAfterTheControlsForTheTimeLeft() {
        val a = AgeSchedule(total = 6_000, minLeft = 1_500)
        assertEquals(0L, a.update(0, canShow = false))
        assertEquals(6_000L, a.update(100, canShow = true))
        // Controls cover it after 2 s.
        assertEquals(0L, a.update(2_100, canShow = false))
        assertEquals(4_000L, a.remaining)
        // They hide again: back for the 4 s it had left.
        assertEquals(4_000L, a.update(5_000, canShow = true))
        assertEquals(0L, a.update(7_800, canShow = false))
        assertEquals("too little left to be worth coming back", 0L, a.update(9_000, canShow = true))
        // Repeated "can show" while showing just continues.
        val b = AgeSchedule(total = 6_000)
        b.update(0, true)
        assertEquals(5_000L, b.update(1_000, true))
        assertEquals(0L, b.update(6_000, true))
    }

    @Test fun warningsAreBorrowedWhenTheChosenBoardListsNone() {
        val tv = Json.parseToJsonElement(
            """{"content_ratings":{"results":[{"iso_3166_1":"US","rating":"TV-MA","descriptors":[]},{"iso_3166_1":"DE","rating":"16","descriptors":["Sexual content","Drugs"]}]}}"""
        ).jsonObject
        val r = Tmdb.contentRating(tv)!!
        assertEquals("TV-MA", r.code)
        assertEquals(listOf("Sexual content", "Drugs"), r.reasons)
        val own = Json.parseToJsonElement(
            """{"content_ratings":{"results":[{"iso_3166_1":"US","rating":"TV-14","descriptors":["Language"]},{"iso_3166_1":"DE","rating":"12","descriptors":["Violence"]}]}}"""
        ).jsonObject
        assertEquals("its own warnings win", listOf("Language"), Tmdb.contentRating(own)!!.reasons)
    }

    // ---------- details ----------

    @Test fun ratingBadgesShrinkToFitThenScroll() {
        assertEquals(1f, RatingFit.scale(300f, 400f))
        assertEquals(400f / (480f * 1.03f), RatingFit.scale(480f, 400f), 0.001f)
        assertEquals(RatingFit.MIN, RatingFit.scale(1_000f, 400f))
    }

    // ---------- home carousel ----------

    private fun t(id: String, type: TitleType = TitleType.Movie, art: Boolean = true) = Title(id, type, id, background = if (art) "https://img/$id" else null)

    @Test fun carouselChangesDailyAndSkipsFinishedFilms() {
        val movies = (1..30).map { t("m$it") } + t("noart", art = false)
        val series = (1..15).map { t("s$it", TitleType.Series) }
        val today = HeroPicker.pick(movies, series, emptySet(), day = 20_000, seed = 1)
        assertEquals(HeroPicker.COUNT, today.size)
        assertEquals(2, today.count { it.type == TitleType.Series })
        assertFalse(today.any { it.id == "noart" })
        assertEquals("same day, same titles", today.map { it.id }.toSet(), HeroPicker.pick(movies, series, emptySet(), 20_000, seed = 99).map { it.id }.toSet())
        assertNotEquals("another day, other titles", today.map { it.id }.toSet(), HeroPicker.pick(movies, series, emptySet(), 20_001, 1).map { it.id }.toSet())
        val skip = today.filter { it.type == TitleType.Movie }.map { it.id }.toSet()
        assertTrue(HeroPicker.pick(movies, series, skip, 20_000, 1).none { it.id in skip })
        // Few series: films fill the gap.
        assertEquals(HeroPicker.COUNT, HeroPicker.pick(movies, emptyList(), emptySet(), 1, 1).size)
    }
}
