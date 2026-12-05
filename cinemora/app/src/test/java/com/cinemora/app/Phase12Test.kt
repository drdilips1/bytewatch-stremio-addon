package com.cinemora.app

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cinemora.app.core.player.Bookmarks
import com.cinemora.app.core.player.CinemaPanel
import com.cinemora.app.core.player.ColorAdjust
import com.cinemora.app.core.player.ControlMode
import com.cinemora.app.core.player.Diagnostics
import com.cinemora.app.core.player.WatchTrail
import com.github.takahirom.roborazzi.captureRoboImage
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

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
class Phase12Test {
    @Test fun watchTrailFollowsWatchingNotTheTimeline() {
        val t = WatchTrail(stepMs = 5_000, max = 100)
        assertNull(t.ago(30_000))
        // Watched 0:00 → 1:00, then jumped to 40:00 and watched 30 s more.
        for (s in 0..60 step 5) t.sample(s * 1000L)
        for (s in 0..30 step 5) t.sample(2_400_000L + s * 1000L)
        assertEquals(2_400_000L, t.ago(30_000))     // 30 s of watching ago: just after the jump
        assertEquals(35_000L, t.ago(60_000))        // a minute ago: still in the opening
        assertNull(t.ago(300_000))
        val small = WatchTrail(max = 3); repeat(10) { small.sample(it.toLong()) }
        assertEquals(3, small.size)
    }

    @Test fun bookmarksMergeAndRoundTrip() {
        var b = Bookmarks.add(emptyList(), 60_000)
        b = Bookmarks.add(b, 10_000)
        b = Bookmarks.add(b, 61_500)               // within 3 s: replaces the old one
        assertEquals(listOf(10_000L, 61_500L), b)
        assertEquals(b, Bookmarks.decode(Bookmarks.encode(b)))
        assertEquals(listOf(5L, 9L), Bookmarks.decode("9, x, 5,-3"))
        assertTrue(Bookmarks.decode(null).isEmpty())
    }

    @Test fun colourIsOffByDefaultAndSafeForHdr() {
        val c = ColorAdjust()
        assertFalse(c.on); assertFalse(c.active)
        assertFalse(ColorAdjust(on = true).active)                       // on but unchanged: no GPU work
        val warm = ColorAdjust(on = true, brightness = 20, contrast = -10, saturation = 50)
        assertTrue(warm.active)
        assertEquals(0.1f, warm.brightnessEffect, 0.001f)
        assertEquals(-0.1f, warm.contrastEffect, 0.001f)
        assertEquals(70f, warm.saturationEffect, 0.001f)
        assertEquals(warm, ColorAdjust.decode(warm.encode()))
        assertEquals(ColorAdjust(), ColorAdjust.decode("garbage"))
        assertEquals(50, ColorAdjust.decode("1,99,0,0").brightness)
        assertEquals("B +20 · C -10 · S +50", warm.summary())
        val hdr = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H265)
            .setColorInfo(ColorInfo.Builder().setColorTransfer(C.COLOR_TRANSFER_ST2084).build()).build()
        val dv = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_DOLBY_VISION).build()
        val sdr = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).build()
        assertFalse(ColorAdjust.supported(hdr)); assertFalse(ColorAdjust.supported(dv)); assertTrue(ColorAdjust.supported(sdr))
        assertEquals("HDR10", Diagnostics.hdr(hdr))
    }

    @Test fun diagnosticsWording() {
        assertEquals("hardware", Diagnostics.decoderKind("c2.qti.hevc.decoder"))
        assertEquals("software", Diagnostics.decoderKind("c2.android.avc.decoder"))
        assertEquals("software", Diagnostics.decoderKind("OMX.google.h264.decoder"))
        assertEquals("FFmpeg (software)", Diagnostics.decoderKind("ffmpegLib-eac3"))
        assertEquals("8.2 Mbps", Diagnostics.bitrate(8_200_000))
        assertEquals("640 kbps", Diagnostics.bitrate(640_000))
        assertEquals("—", Diagnostics.bitrate(0))
        assertEquals("5.1", Diagnostics.channels(6))
        assertEquals("Dolby Digital Plus", Diagnostics.codec(MimeTypes.AUDIO_E_AC3))
        assertEquals("3 of 1,003 (0.3%)", Diagnostics.dropped(3, 1000))
        // Only the host is ever shown: never the path or query, which can carry keys.
        assertEquals("cdn.example.com", Diagnostics.host("https://cdn.example.com/dl/abc?token=SECRET"))
        assertEquals("this phone", Diagnostics.host("content://media/external/video/1"))
        assertEquals("nas.local", Diagnostics.host("smb://nas.local/films/a.mkv"))
        assertEquals("23.976 fps", Diagnostics.fps(Format.Builder().setFrameRate(23.976f).build()))
        assertEquals(ControlMode.Expert, ControlMode.parse("Expert"))
    }

    @Test fun infoAndTimeMachinePages() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val root = FrameLayout(activity).apply { setBackgroundColor(0xFF2A2D35.toInt()) }
        activity.setContentView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val panel = CinemaPanel(activity, root)
        panel.open(CinemaPanel.Page("Playback info") {
            section("Video")
            stat("Picture", "1920×1080 · HEVC · SDR")
            stat("Frame rate", "23.976 fps")
            stat("Bitrate", "8.2 Mbps")
            stat("Decoder", "c2.qti.hevc.decoder · hardware")
            stat("Dropped frames", "3 of 12,003 (0.0%)")
            section("Audio")
            stat("Format", "Dolby Digital Plus · 5.1 · 48 kHz")
            stat("Output", "Mixed to stereo by Cinemora")
        })
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals("Playback info", panel.current?.title)
        root.captureRoboImage("build/outputs/roborazzi/playerPanelInfo.png")
        panel.open(CinemaPanel.Page("Time Machine") {
            section("Back in what you watched")
            row("30 seconds ago", "41:12", R.drawable.ic_history, chevron = false) {}
            row("1 minute ago", "12:40", R.drawable.ic_history, chevron = false) {}
            section("Bookmarks")
            row("Bookmark this moment", "41:44", R.drawable.ic_bookmark, chevron = false) {}
            row("18:02", "The heist", R.drawable.ic_bookmark, chevron = false) {}
            section("Last time")
            row("Where you stopped", "38:10", R.drawable.ic_history, chevron = false) {}
        })
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        root.captureRoboImage("build/outputs/roborazzi/playerPanelTimeMachine.png")
        panel.close()
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        assertNull(panel.current)
    }
}
