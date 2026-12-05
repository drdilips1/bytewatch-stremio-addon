package com.cinemora.app

import android.graphics.Paint
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import androidx.media3.common.text.Cue
import androidx.media3.common.text.RubySpan
import androidx.media3.common.text.TextAnnotation
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cinemora.app.core.data.settings.SubtitleBox
import com.cinemora.app.core.data.settings.SubtitleSpacing
import com.cinemora.app.core.data.settings.SubtitleStyle
import com.cinemora.app.core.player.ExtraLineSpacing
import com.cinemora.app.core.player.HoldSeek
import com.cinemora.app.core.player.SubtitleLook
import com.cinemora.app.core.player.SyncByEar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class Release182Test {
    @Test fun holdingSeeksFasterTheLongerItsHeld() {
        assertEquals(5_000L, HoldSeek.tick(300, 10_000))
        assertEquals(15_000L, HoldSeek.tick(2_500, 10_000))
        assertEquals(45_000L, HoldSeek.tick(6_000, 10_000))
        // Over 6 s of holding with a 10 s step: about 2 minutes then faster, never one request per tick.
        var t = 0L; var moved = 0L
        while (t < 6_000) { moved += HoldSeek.tick(t, 10_000); t += HoldSeek.TICK_MS }
        assertEquals(5_000L * 8 + 15_000L * 12 + 45_000L * 4, moved)
    }

    @Test fun syncByEarWorksInEitherOrder() {
        val s = SyncByEar()
        // Heard at 61.0 s, text came at 62.5 s: subtitles are 1.5 s late, so move them 1.5 s earlier.
        s.speech(61_000)
        assertFalse(s.bothTapped); assertNull(s.correctionMs())
        s.subtitle(62_500)
        assertEquals(-1_500L, s.correctionMs())
        s.clear()
        s.subtitle(10_000); s.speech(10_800)
        assertEquals("text first: subtitles early, move them later", 800L, s.correctionMs())
        s.clear()
        s.speech(0); s.subtitle(45_000)
        assertNull("not the same line", s.correctionMs())
    }

    @Test fun lookRemovesTheFilesStylingButKeepsLanguageFeatures() {
        val text = SpannableString("Hello there\nfriend").apply {
            setSpan(ForegroundColorSpan(0xFFFF0000.toInt()), 0, 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(StyleSpan(android.graphics.Typeface.ITALIC), 6, 11, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(RubySpan("ruby", TextAnnotation.POSITION_BEFORE), 0, 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val look = SubtitleLook()
        val cue = Cue.Builder().setText(text).setWindowColor(0xFF00FF00.toInt()).setLine(0.1f, Cue.LINE_TYPE_FRACTION).build()
        val plain = look.apply(cue)
        val spans = (plain.text as Spanned).getSpans(0, plain.text!!.length, Any::class.java)
        assertEquals(listOf(RubySpan::class.java), spans.map { it.javaClass })
        assertFalse("the file's window colour is gone", plain.windowColorSet)
        assertEquals("position from the file stays", 0.1f, plain.line, 0f)

        look.extraSpacing = SubtitleSpacing.Wide.extra
        val spaced = look.apply(cue).text as Spanned
        assertTrue(spaced.getSpans(0, spaced.length, ExtraLineSpacing::class.java).isNotEmpty())

        val picture = Cue.Builder().setBitmap(android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888)).build()
        assertSame("picture subtitles pass as they are", picture, look.apply(picture))
    }

    @Test fun extraSpacingAddsRoomBetweenLinesNotAfterTheLast() {
        val span = ExtraLineSpacing(0.5f)
        val text = "one\ntwo"
        val fm = Paint.FontMetricsInt().apply { ascent = -80; descent = 20; top = -90; bottom = 25 }
        span.chooseHeight(text, 0, 4, 0, 0, fm)
        assertEquals(70, fm.descent); assertEquals(75, fm.bottom)
        val last = Paint.FontMetricsInt().apply { ascent = -80; descent = 20; bottom = 25 }
        span.chooseHeight(text, 4, text.length, 0, 0, last)
        assertEquals(20, last.descent)
    }

    @Test fun newStyleOptionsDefaultToTheOldLook() {
        val st = SubtitleStyle()
        assertTrue(st.bold)
        assertEquals(SubtitleBox.Black, st.box)
        assertEquals(0f, st.spacing.extra)
        assertEquals(0x000000, SubtitleBox.Black.rgb)
    }
}
