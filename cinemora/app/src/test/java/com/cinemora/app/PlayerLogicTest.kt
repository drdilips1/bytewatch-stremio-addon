package com.cinemora.app

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import com.cinemora.app.core.player.PictureMode
import com.cinemora.app.core.player.PlayerErrors
import com.cinemora.app.core.player.SeekHistory
import com.cinemora.app.core.player.Speed
import com.cinemora.app.core.player.SwipeSeek
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class PlayerLogicTest {
    @Test fun speedStepsAndLabels() {
        assertEquals(1.25f, Speed.clamp(1.26f), 0.001f)
        assertEquals(Speed.MIN, Speed.clamp(0.1f), 0.001f)
        assertEquals(Speed.MAX, Speed.clamp(9f), 0.001f)
        assertEquals("1.0×", Speed.label(1f))
        assertEquals("1.5×", Speed.label(1.5f))
        assertEquals("1.25×", Speed.label(1.25f))
        assertEquals("0.75×", Speed.label(0.75f))
        assertTrue(Speed.presets.first() == 0.5f && Speed.presets.last() == 2f)
    }

    @Test fun swipeSeekCoversNinetySecondsAndStaysInside() {
        assertEquals(45_000L, SwipeSeek.offset(0.5f, 3_600_000))
        assertEquals(15_000L, SwipeSeek.offset(0.5f, 30_000)) // short clip: the whole clip per swipe
        assertEquals(0L, SwipeSeek.target(10_000, -45_000, 3_600_000))
        assertEquals(60_000L, SwipeSeek.target(50_000, 45_000, 60_000))
        assertEquals("+0:45", SwipeSeek.label(45_000))
        assertEquals("−1:10", SwipeSeek.label(-70_000))
    }

    @Test fun seekHistoryKeepsBigJumpsNewestFirst() {
        val h = SeekHistory(max = 3)
        h.record(10_000, 15_000) // too small
        assertTrue(h.positions.isEmpty())
        h.record(60_000, 600_000)
        h.record(600_000, 120_000)
        h.record(62_000, 900_000) // close to 60 s: merged
        assertEquals(listOf(62_000L, 600_000L), h.positions)
        h.record(900_000, 0); h.record(5_000, 400_000)
        assertEquals(3, h.positions.size)
        assertEquals(5_000L, h.positions.first())
    }

    @Test fun pictureModes() {
        assertEquals(PictureMode.Wide, PictureMode.parse("Wide"))
        assertEquals(PictureMode.Fit, PictureMode.parse("nonsense"))
        assertEquals(PictureMode.Fit, PictureMode.parse(null))
        assertFalse(PictureMode.Custom in PictureMode.cycle)
        assertEquals("16:9", PictureMode.Wide.label)
    }

    @Test fun httpErrorsAreExplained() {
        assertTrue(PlayerErrors.forHttp(403).relink)
        assertTrue(PlayerErrors.forHttp(410).relink)
        assertTrue(PlayerErrors.forHttp(503).transient)
        assertTrue(PlayerErrors.forHttp(429).transient)
        val auth = PlayerErrors.forHttp(401)
        assertFalse(auth.relink || auth.transient)
    }

    @Test fun playbackExceptionsAreClassified() {
        val http = HttpDataSource.InvalidResponseCodeException(404, "Not Found", null, emptyMap(), DataSpec(android.net.Uri.EMPTY), ByteArray(0))
        val expired = PlaybackException("x", http, PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
        assertTrue(PlayerErrors.describe(expired).relink)
        val dropped = PlaybackException("x", null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        assertTrue(PlayerErrors.describe(dropped).transient)
        val decoder = PlaybackException("x", null, PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED)
        assertTrue(PlayerErrors.describe(decoder).title.startsWith("This phone can't decode"))
    }

    @Test fun retriesBackOffThenStop() {
        assertEquals(listOf(2_000L, 4_000L, 8_000L, 16_000L, 30_000L), (0..4).map { PlayerErrors.retryDelayMs(it) })
        assertNull(PlayerErrors.retryDelayMs(5))
    }
}
