package com.cinemora.app

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cinemora.app.core.data.sources.Chapter
import com.cinemora.app.core.data.sources.MarkerParsing
import com.cinemora.app.core.data.sources.PlaybackMarkers
import com.cinemora.app.core.data.sources.Segment
import com.cinemora.app.core.data.sources.SegmentKind
import com.cinemora.app.core.player.AbRepeat
import com.cinemora.app.core.player.CinemaPanel
import com.cinemora.app.core.player.ControlMode
import com.cinemora.app.core.player.CornerAction
import com.cinemora.app.core.player.CornerLogic
import com.cinemora.app.core.player.DreamTimer
import com.cinemora.app.core.player.FrameStep
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
class Phase11Test {
    private fun json(s: String) = Json.parseToJsonElement(s).jsonObject

    @Test fun jellyfinSegmentsAllKinds() {
        val segs = MarkerParsing.jellyfinSegments(json("""{"Items":[
            {"Type":"Recap","StartTicks":0,"EndTicks":450000000},
            {"Type":"Intro","StartTicks":600000000,"EndTicks":1500000000},
            {"Type":"Outro","StartTicks":24000000000,"EndTicks":25200000000},
            {"Type":"Commercial","StartTicks":1,"EndTicks":2},
            {"Type":"Preview","StartTicks":25200000000,"EndTicks":25500000000}]}"""))
        assertEquals(listOf(SegmentKind.Recap, SegmentKind.Intro, SegmentKind.Credits, SegmentKind.Preview), segs.map { it.kind })
        assertEquals(60_000L, segs[1].startMs); assertEquals(150_000L, segs[1].endMs)
    }

    @Test fun jellyfinChaptersAndEmbyMarkers() {
        val (chapters, segs) = MarkerParsing.jellyfinChapters(json("""{"RunTimeTicks":26000000000,"Chapters":[
            {"Name":"Opening","StartPositionTicks":0},
            {"Name":"","StartPositionTicks":3000000000},
            {"Name":"Intro","MarkerType":"IntroStart","StartPositionTicks":100000000},
            {"Name":"Intro end","MarkerType":"IntroEnd","StartPositionTicks":900000000},
            {"Name":"Credits","MarkerType":"CreditsStart","StartPositionTicks":25000000000}]}"""))
        assertEquals(listOf("Opening", "Chapter 2"), chapters.map { it.title })
        assertEquals(300_000L, chapters[1].startMs)
        assertEquals(Segment(SegmentKind.Intro, 10_000, 90_000), segs[0])
        assertEquals(Segment(SegmentKind.Credits, 2_500_000, 2_600_000), segs[1])
    }

    @Test fun trickplayTileMath() {
        val t = MarkerParsing.jellyfinTrickplay(json("""{"Trickplay":{"abc":{
            "160":{"Width":160,"Height":90,"TileWidth":10,"TileHeight":10,"ThumbnailCount":500,"Interval":10000},
            "320":{"Width":320,"Height":180,"TileWidth":10,"TileHeight":10,"ThumbnailCount":250,"Interval":10000}}}}"""))!!
        assertEquals(320, t.width); assertEquals("abc", t.mediaSourceId)
        assertEquals(Triple(0, 0, 0), t.locate(5_000))
        assertEquals(Triple(0, 3, 1), t.locate(135_000))      // picture 13: row 1, column 3
        assertEquals(Triple(1, 2, 0), t.locate(1_020_000))    // picture 102 is on the second sheet
        assertEquals(Triple(2, 9, 4), t.locate(99_999_999))   // clamped to the last picture (249)
    }

    @Test fun plexMarkersAndChapters() {
        val (chapters, segs) = MarkerParsing.plex(json("""{"duration":2600000,
            "Marker":[{"type":"intro","startTimeOffset":20000,"endTimeOffset":80000},{"type":"credits","startTimeOffset":2500000,"endTimeOffset":2600000}],
            "Chapter":[{"tag":"Cold open","index":1,"startTimeOffset":0},{"tag":"Act one","index":2,"startTimeOffset":300000}]}"""))
        assertEquals(listOf(SegmentKind.Intro, SegmentKind.Credits), segs.map { it.kind })
        assertEquals(listOf(Chapter(0, "Cold open"), Chapter(300_000, "Act one")), chapters)
    }

    @Test fun bifIndexReads() {
        val count = 3
        val b = ByteBuffer.allocate(64 + (count + 1) * 8 + 30).order(ByteOrder.LITTLE_ENDIAN)
        b.put(byteArrayOf(0x89.toByte(), 0x42, 0x49, 0x46, 0x0d, 0x0a, 0x1a, 0x0a))
        b.putInt(12, count); b.putInt(16, 1000)
        val base = 64 + (count + 1) * 8
        for (i in 0 until count) { b.putInt(64 + i * 8, i * 10); b.putInt(68 + i * 8, base + i * 10) }
        b.putInt(64 + count * 8, -1); b.putInt(68 + count * 8, base + 30)
        val idx = MarkerParsing.bifIndex(b.array())!!
        assertEquals(listOf(0L, 10_000L, 20_000L), idx.take(3).map { it.first })
        assertEquals(base + 30, idx.last().second)
        assertNull(MarkerParsing.bifIndex(ByteArray(100)))
    }

    @Test fun abRepeatCycle() {
        val ab = AbRepeat()
        assertEquals("A set", ab.press(10_000))
        assertTrue(ab.press(10_500).startsWith("B must"))
        assertEquals("Repeating A-B", ab.press(20_000))
        assertEquals(10_000L, ab.loopTarget(20_000))
        assertNull(ab.loopTarget(15_000))
        assertEquals(10_000L, ab.loopTarget(3_000))    // moved well before A: back into the loop
        assertEquals("A-B repeat off", ab.press(15_000))
        assertFalse(ab.active)
    }

    @Test fun dreamTimerFadesThenStops() {
        val t = DreamTimer()
        t.set(15, 1_000)
        assertEquals(15 * 60_000L, t.remaining(1_000, 5_000_000))
        assertEquals(1f, t.volume(t.remaining(1_000, -1)))
        val nearEnd = t.remaining(1_000 + 15 * 60_000L - 15_000, -1)
        assertEquals(0.5f, t.volume(nearEnd), 0.01f)
        assertTrue(t.due(t.remaining(1_000 + 15 * 60_000L, -1)))
        t.set(DreamTimer.END_OF_VIDEO, 0)
        assertEquals(60_000L, t.remaining(0, 120_000, speed = 2f))
        assertFalse(t.due(0))
        t.set(null, 0)
        assertNull(t.remaining(0, 1000))
        assertEquals("5:00", DreamTimer.clock(299_500)); assertEquals("4:59", DreamTimer.clock(298_200))
    }

    @Test fun frameSteps() {
        assertEquals(41_708L, FrameStep.frameUs(23.976f))
        assertEquals(41_666L, FrameStep.frameUs(-1f))
        assertEquals(10_041L, FrameStep.target(10_000, 1, 24f, 60_000))
        assertEquals(9_583L, FrameStep.target(10_000, -10, 24f, 60_000))
        assertEquals(0L, FrameStep.target(20, -1, 24f, 60_000))
    }

    @Test fun cornerPill() {
        val m = PlaybackMarkers(segments = listOf(Segment(SegmentKind.Intro, 60_000, 150_000), Segment(SegmentKind.Credits, 2_500_000, 2_600_000)))
        assertEquals(CornerAction.Skip(m.segments[0]), CornerLogic.at(m, 70_000, 2_600_000, hasNext = true))
        assertNull(CornerLogic.at(m, 149_000, 2_600_000, hasNext = true))            // too close to its end to bother
        assertNull(CornerLogic.at(m, 2_400_000, 2_600_000, hasNext = true))          // credits marked: not before them
        assertEquals(CornerAction.Next, CornerLogic.at(m, 2_510_000, 2_600_000, hasNext = true))
        assertEquals(CornerAction.Skip(m.segments[1]), CornerLogic.at(m, 2_510_000, 2_600_000, hasNext = false))
        assertEquals(CornerAction.Next, CornerLogic.at(PlaybackMarkers(), 2_350_000, 2_600_000, hasNext = true))
        assertNull(CornerLogic.at(PlaybackMarkers(), 2_350_000, 2_600_000, hasNext = false))
        assertEquals(ControlMode.Cinema, ControlMode.parse("nonsense"))
    }

    @Test fun powerControlsAndPages() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val view = activity.layoutInflater.inflate(R.layout.cinemora_player, null) as PlayerView
        val root = FrameLayout(activity).apply { setBackgroundColor(android.graphics.Color.DKGRAY) }
        root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        activity.setContentView(root)
        val player = ExoPlayer.Builder(activity).build()
        view.player = player
        listOf(R.id.cin_chapters, R.id.cin_timer, R.id.cin_ab).forEach { view.findViewById<View>(it).visibility = View.VISIBLE }
        view.findViewById<TextView>(R.id.cin_timer_label).text = "23:10"
        view.findViewById<TextView>(R.id.cin_remaining).text = "−41:02"
        view.showController()
        ShadowLooper.idleMainLooper()
        root.captureRoboImage("build/outputs/roborazzi/playerControlsPower.png")
        view.hideController()
        player.release()

        val panel = CinemaPanel(activity, root)
        panel.open(CinemaPanel.Page("Sleep timer") {
            big("23:10 left")
            DreamTimer.choices.forEach { c -> choice(DreamTimer.label(c), if (c == DreamTimer.END_OF_VIDEO) "Stops when this video ends" else null, selected = c == 30) {} }
            note("Dream Timer lowers the sound over the last 30 seconds, then pauses and saves your place.")
        })
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        root.captureRoboImage("build/outputs/roborazzi/playerPanelTimer.png")
        panel.push(CinemaPanel.Page("Frame by frame") {
            big("12:01.042")
            chips(listOf("−10", "−1", "+1", "+10"), -1) {}
            note("Moves 23.976 fps frames. Playback pauses while you step.")
        })
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        root.captureRoboImage("build/outputs/roborazzi/playerPanelFrame.png")
    }
}
