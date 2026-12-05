package com.cinemora.app

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cinemora.app.core.data.settings.AudioPrefs
import com.cinemora.app.core.data.settings.EqPreset
import com.cinemora.app.core.data.settings.TrackChoice
import com.cinemora.app.core.data.subtitles.SubtitleFinder
import com.cinemora.app.core.data.subtitles.SubtitleResult
import com.cinemora.app.core.player.CinemaPanel
import com.cinemora.app.core.player.EqCurve
import com.cinemora.app.core.player.SoundProcessor
import com.cinemora.app.core.player.SoundSettings
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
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
import kotlin.math.abs

/** Phase 10: sound processing, equaliser curves, track memory, subtitle release matching, and the Cinema panel. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
class Phase10Test {
    private fun run(p: SoundProcessor, channels: Int, frames: List<FloatArray>): ShortArray {
        val out = p.configure(AudioProcessor.AudioFormat(48_000, channels, C.ENCODING_PCM_16BIT))
        p.flush()
        val buf = ByteBuffer.allocateDirect(frames.size * channels * 2).order(ByteOrder.nativeOrder())
        frames.forEach { f -> f.forEach { buf.putShort((it * 32767).toInt().toShort()) } }
        buf.flip()
        p.queueInput(buf)
        val o = p.output.order(ByteOrder.nativeOrder())
        return ShortArray(o.remaining() / 2) { o.short }.also { assertEquals(frames.size * out.channelCount, it.size) }
    }

    @Test fun surroundBecomesStereoWithDialogueKept() {
        val settings = SoundSettings()
        val p = SoundProcessor(settings)
        // Dialogue only in the centre channel.
        val centreOnly = List(10) { floatArrayOf(0f, 0f, 0.5f, 0f, 0f, 0f) }
        val plain = run(p, 6, centreOnly)
        assertEquals(20, plain.size)
        assertTrue("centre reaches both ears", plain[0] > 0 && plain[1] > 0 && plain[0] == plain[1])
        settings.dialogue = true
        val focused = run(SoundProcessor(settings), 6, centreOnly)
        assertTrue("Dialogue Focus makes voices louder", focused[0] > plain[0])
        // Downmix off: six channels come out.
        settings.downmix = false
        assertEquals(60, run(SoundProcessor(settings), 6, centreOnly).size)
    }

    @Test fun stereoPassesThroughUntouchedWhenNothingIsOn() {
        val out = run(SoundProcessor(SoundSettings().apply { downmix = true }), 2, List(4) { floatArrayOf(0.25f, -0.25f) })
        assertTrue(abs(out[0] - (0.25f * 32767).toInt()) <= 1 && abs(out[1] + (0.25f * 32767).toInt()) <= 1)
    }

    @Test fun nightModeBringsLoudPartsDownAndLimiterStopsClipping() {
        val loud = List(48_00) { floatArrayOf(0.9f, 0.9f) }
        val night = run(SoundProcessor(SoundSettings().apply { night = true }), 2, loud)
        assertTrue("loud passage reduced", night.last() < (0.9f * 32767).toInt() * 0.8)
        assertEquals(0.5f, SoundProcessor.limit(0.5f), 0f)
        assertTrue(SoundProcessor.limit(3f) < 1f && SoundProcessor.limit(-3f) > -1f)
    }

    @Test fun equaliserCurves() {
        assertEquals(0, EqCurve.gainMb(AudioPrefs(), 1000))
        assertTrue(EqCurve.gainMb(AudioPrefs(eq = EqPreset.Voice), 2000) > 0)
        assertTrue(EqCurve.gainMb(AudioPrefs(eq = EqPreset.Voice), 60) < 0)
        assertEquals(800, EqCurve.gainMb(AudioPrefs(bass = 100), 60))
        assertTrue(EqCurve.gainMb(AudioPrefs(dialogue = true), 2000) > 0)
    }

    @Test fun trackChoiceRoundTrips() {
        val on = TrackChoice("en", "en", true)
        assertEquals(on, TrackChoice.decode(on.encode()))
        val off = TrackChoice("hi", null, false)
        assertEquals(off, TrackChoice.decode(off.encode()))
        assertEquals(TrackChoice(null, null, true), TrackChoice.decode(TrackChoice(null, null, true).encode()))
        assertNull(TrackChoice.decode("garbage"))
    }

    @Test fun subtitlesForTheSameReleaseComeFirst() {
        val release = "Spider-Man.No.Way.Home.2021.720p.BluRay.x264-SPARKS.mkv"
        assertEquals(6, SubtitleFinder.releaseMatch("Spider-Man.No.Way.Home.2021.720p.BluRay.x264-SPARKS", release))
        assertEquals(0, SubtitleFinder.releaseMatch("Spider-Man.No.Way.Home.2021.2160p.WEB-DL", release))
        val ranked = SubtitleFinder.rank(
            listOf(
                SubtitleResult("No.Way.Home.WEBRip.1080p", "en", "A", downloads = 9000),
                SubtitleResult("No.Way.Home.720p.BluRay.x264-SPARKS", "en", "A", downloads = 10),
                SubtitleResult("No.Way.Home.720p.BluRay-SPARKS", "hi", "A", downloads = 50),
            ),
            listOf("en", "hi"), release,
        )
        assertEquals("No.Way.Home.720p.BluRay.x264-SPARKS", ranked.first().label)
        assertEquals("hi", ranked.last().lang)
    }

    @Test fun cinemaPanelLooksLikeTheApp() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val root = FrameLayout(activity).apply { setBackgroundColor(0xFF2A2D35.toInt()) }
        activity.setContentView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val panel = CinemaPanel(activity, root)
        var dialogue = true
        panel.open(CinemaPanel.Page("Cinema Tools") {
            row("Speed", "1.0×", R.drawable.ic_speed) {}
            row("Picture", "Fit", R.drawable.ic_fit) {}
            row("Sound", "Dialogue · Night", R.drawable.ic_equalizer) {}
            row("Subtitle style", "Medium · White", R.drawable.ic_style) {}
            row("Repeat last line", null, R.drawable.ic_repeat_line, chevron = false) {}
            row("Seek history", "2", R.drawable.ic_history) {}
            row("Decoder", "Hardware", R.drawable.ic_chip) {}
        })
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        assertTrue(panel.isOpen)
        root.captureRoboImage("build/outputs/roborazzi/playerPanelTools.png")
        panel.push(CinemaPanel.Page("Sound") {
            toggle("Dialogue Focus", "Voices lifted over music and effects", dialogue) { dialogue = it }
            toggle("Night mode", "Loud scenes softer, whispers clearer", false) {}
            section("Equaliser")
            chips(EqPreset.entries.map { it.label }, 1) {}
            slider("Bass", 40f, 0f, 100f, 5f, { "+${(it * 0.08f).toInt()} dB" }) {}
        })
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        root.captureRoboImage("build/outputs/roborazzi/playerPanelSound.png")
        panel.back(); panel.back()
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        assertTrue(!panel.isOpen)
    }
}
