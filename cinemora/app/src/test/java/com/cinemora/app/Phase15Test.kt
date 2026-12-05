package com.cinemora.app

import android.media.AudioDeviceInfo
import android.view.Display
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cinemora.app.core.connect.ContentKind
import com.cinemora.app.core.connect.DeviceKind
import com.cinemora.app.core.connect.DeviceProfile
import com.cinemora.app.core.connect.PlaybackSession
import com.cinemora.app.core.connect.Resolve
import com.cinemora.app.core.connect.SessionRules
import com.cinemora.app.core.player.CinemaPanel
import com.cinemora.app.core.player.HeadphoneResume
import com.cinemora.app.core.player.SecondScreen
import com.cinemora.app.core.player.SessionPlayer
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
class Phase15Test {

    // ---------- media session ----------

    @Test fun sessionPlayerIgnoresPlayWhenOffScreenAndSkipsBySeekStep() {
        val ctx = RuntimeEnvironment.getApplication()
        val exo = ExoPlayer.Builder(ctx).setSeekForwardIncrementMs(10_000).setSeekBackIncrementMs(10_000).build()
        var onScreen = false
        val s = SessionPlayer(exo) { onScreen }
        s.play()
        assertFalse("a watch or earbud press must not start a video behind a locked phone", exo.playWhenReady)
        s.playWhenReady = true
        assertFalse(exo.playWhenReady)
        onScreen = true
        s.play()
        assertTrue(exo.playWhenReady)
        onScreen = false
        s.pause()
        assertFalse("pausing always works", exo.playWhenReady)
        // Next / Previous are offered (so watches and the notification show them) and mean skip.
        assertTrue(s.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        assertTrue(s.availableCommands.contains(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertTrue(s.hasNextMediaItem())
        exo.release()
    }

    // ---------- headphones ----------

    @Test fun headphonesResumeOnlyAfterAnUnplugPauseAndWithinTenMinutes() {
        val h = HeadphoneResume()
        assertFalse("nothing pending, nothing to resume", h.shouldResume(0, headphoneConnected = true, stillPaused = true, onScreen = true))
        h.onUnplugPause(1_000)
        assertTrue(h.pending)
        assertFalse("a speaker or HDMI screen arriving doesn't count", h.shouldResume(2_000, headphoneConnected = false, stillPaused = true, onScreen = true))
        assertTrue(h.pending)
        assertTrue(h.shouldResume(60_000, headphoneConnected = true, stillPaused = true, onScreen = true))
        assertFalse("used up", h.pending)

        h.onUnplugPause(0)
        assertFalse("too late", h.shouldResume(HeadphoneResume.WINDOW_MS + 1, true, true, true))
        h.onUnplugPause(0)
        assertFalse("player not on screen", h.shouldResume(5_000, true, true, onScreen = false))
        h.onUnplugPause(0)
        assertFalse("already playing again", h.shouldResume(5_000, true, stillPaused = false, onScreen = true))
        h.onUnplugPause(0)
        h.onUserChoice()
        assertFalse("the user pressed play or pause since", h.shouldResume(5_000, true, true, true))

        assertTrue(HeadphoneResume.isHeadphone(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
        assertTrue(HeadphoneResume.isHeadphone(AudioDeviceInfo.TYPE_WIRED_HEADPHONES))
        assertFalse(HeadphoneResume.isHeadphone(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
        assertFalse(HeadphoneResume.isHeadphone(AudioDeviceInfo.TYPE_HDMI))
    }

    // ---------- second screen ----------

    @Test fun secondScreenState() {
        var s = SecondScreen()
        assertFalse(s.available)
        assertNull(s.summary)
        assertFalse("can't play on a screen that isn't there", s.show(true).playingThere)
        s = s.connected("")
        assertEquals("External screen", s.name)
        s = s.connected("LG TV").show(true)
        assertEquals("On LG TV", s.summary)
        assertEquals("This phone", s.show(false).summary)
        assertFalse(s.disconnected().available)
        assertFalse(s.disconnected().playingThere)
    }

    @Test fun secondScreenPanel() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val root = FrameLayout(activity).apply { setBackgroundColor(android.graphics.Color.DKGRAY) }
        root.addView(android.view.View(activity), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        activity.setContentView(root)
        val panel = CinemaPanel(activity, root)
        panel.open(CinemaPanel.Page("Second screen") {
            note("The picture goes to the connected screen; this phone keeps the controls. Sound follows Android's audio output (usually the screen over HDMI).")
            choice("This phone", selected = false) {}
            choice("LG TV", "USB-C or HDMI", selected = true) {}
        })
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        root.captureRoboImage("build/outputs/roborazzi/playerPanelScreen.png")
    }

    // ---------- playback session ----------

    private fun session(id: String = "tt0944947:3:9", device: String = "phone", at: Long = 1_000) = PlaybackSession(
        sessionId = "s1", contentId = id, source = "Torrentio", title = "Show · S3 E9", positionMs = 1_500_000,
        durationMs = 3_300_000, playing = true, speed = 1.25f, audioLanguage = "en", subtitleLanguage = "hi", subtitlesOn = true,
        deviceId = device, deviceName = "Galaxy S24", updatedAt = at,
    )

    @Test fun sessionRoundTripsAndCarriesNoLinksOrLogins() {
        val s = session()
        assertEquals(s, PlaybackSession.decode(s.encode()))
        val text = s.encode()
        listOf("http", "url", "token", "header", "password").forEach { assertFalse("'$it' in $text", text.contains(it, ignoreCase = true)) }
        assertNull(PlaybackSession.decode("not json"))
        assertNull("missing required fields", PlaybackSession.decode("""{"content":"tt1"}"""))
        val extra = PlaybackSession.decode(text.dropLast(1) + ""","future":"field","speed":99}""")!!
        assertEquals("speed clamped", 4f, extra.speed)
    }

    @Test fun sessionKnowsWhatItIsAndHowAnotherDeviceWouldPlayIt() {
        val ep = session()
        assertEquals(ContentKind.Episode, ep.kind)
        assertEquals(3, ep.season); assertEquals(9, ep.episode); assertEquals("tt0944947", ep.imdbId)
        assertEquals(Resolve.FindStream, ep.resolve)
        assertEquals(ContentKind.Movie, session("tt0133093").kind)
        assertEquals(Resolve.SameServer, session("jellyfin:abc").resolve)
        assertEquals(ContentKind.ServerItem, session("plex:42").kind)
        assertEquals(Resolve.ThisDeviceOnly, session("smb:nas/films/a.mkv").resolve)
        assertEquals(Resolve.ThisDeviceOnly, session("content://media/1").resolve)
        assertNull(session("webdav:https://x/y.mkv").season)
    }

    @Test fun sessionOwnershipNeverFlipFlops() {
        val phone = session(device = "phone", at = 10_000)
        val tv = session(device = "tv", at = 12_000)
        assertTrue("nothing yet", SessionRules.accept(null, phone, now = 10_000))
        assertFalse("the TV can't take over a session the phone is still playing", SessionRules.accept(phone, tv, now = 12_000))
        assertTrue("…unless the user handed it over", SessionRules.accept(phone, tv, now = 12_000, handoff = true))
        assertTrue("…or the phone went quiet", SessionRules.accept(phone, tv.copy(updatedAt = 10_000 + SessionRules.OWNER_TIMEOUT_MS + 5), now = 10_000 + SessionRules.OWNER_TIMEOUT_MS + 10))
        assertTrue("the owner's own newer report", SessionRules.accept(phone, phone.copy(updatedAt = 11_000), now = 11_000))
        assertFalse("the owner's own older report", SessionRules.accept(phone, phone.copy(updatedAt = 9_000), now = 11_000))
        assertTrue("a different title is a new session", SessionRules.accept(phone, session("tt1", device = "tv", at = 1), now = 12_000))
    }

    // ---------- device profile ----------

    @Test fun deviceProfile() {
        assertEquals(DeviceKind.Phone, DeviceKind.of(android.content.res.Configuration.UI_MODE_TYPE_NORMAL, 411))
        assertEquals(DeviceKind.Tablet, DeviceKind.of(android.content.res.Configuration.UI_MODE_TYPE_NORMAL, 800))
        assertEquals(DeviceKind.Television, DeviceKind.of(android.content.res.Configuration.UI_MODE_TYPE_TELEVISION, 540))
        assertEquals(listOf("Dolby Vision", "HDR10", "HLG", "HDR10+"), DeviceProfile.hdrNames(listOf(4, Display.HdrCapabilities.HDR_TYPE_HLG, 1, 2, 2, 99)))
        assertTrue(DeviceProfile.isHardware("c2.qti.hevc.decoder", null))
        assertFalse(DeviceProfile.isHardware("c2.android.hevc.decoder", null))
        assertFalse(DeviceProfile.isHardware("OMX.google.h264.decoder", null))
        assertFalse("Android's own answer wins", DeviceProfile.isHardware("c2.qti.hevc.decoder", false))

        val p = DeviceProfile.read(RuntimeEnvironment.getApplication())
        assertEquals("the id is made once and kept", p.id, DeviceProfile.read(RuntimeEnvironment.getApplication()).id)
        val q = p.copy(hdr = emptyList(), hardwareVideo = listOf("HEVC", "AV1"), pictureInPicture = true, externalScreen = "LG TV")
        assertEquals("SDR screen", q.pictureLine)
        assertEquals("H.264 · HEVC · AV1", q.decoderLine)
        assertEquals("Picture-in-picture · Connected screen: LG TV", q.screensLine)
        assertEquals("This screen only", q.copy(pictureInPicture = false, externalScreen = null).screensLine)
    }
}
