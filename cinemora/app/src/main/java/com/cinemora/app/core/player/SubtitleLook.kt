package com.cinemora.app.core.player

import android.graphics.Paint
import android.text.SpannableString
import android.text.Spanned
import android.text.style.LineHeightSpan
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.text.LanguageFeatureSpan
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.text.TextOutput

/**
 * The user's subtitle look applied to every line before anything draws it (the video, the second screen):
 * the file's own colours, fonts and boxes are removed so the user's choice wins (ruby and other language features
 * stay), and the chosen line spacing is added. Media3's SubtitleView has no line-spacing setting of its own.
 */
class SubtitleLook {
    /** Extra space between lines, as a fraction of the line height (0 = the file's normal spacing). */
    @Volatile var extraSpacing = 0f

    fun apply(cue: Cue): Cue {
        val text = cue.text ?: return cue  // picture subtitles (PGS, VobSub) are drawn as they are
        val b = cue.buildUpon().clearWindowColor()
        val styled = SpannableString(text)
        if (text is Spanned) styled.getSpans(0, styled.length, Any::class.java).forEach { if (it !is LanguageFeatureSpan) styled.removeSpan(it) }
        if (extraSpacing > 0f && styled.isNotEmpty()) styled.setSpan(ExtraLineSpacing(extraSpacing), 0, styled.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        return b.setText(styled).build()
    }

    fun apply(cues: List<Cue>): List<Cue> = cues.map(::apply)
}

/** Adds [extra] of a line's height below every line except the last, so a two-line subtitle breathes. */
class ExtraLineSpacing(private val extra: Float) : LineHeightSpan {
    override fun chooseHeight(text: CharSequence, start: Int, end: Int, spanstartv: Int, lineHeight: Int, fm: Paint.FontMetricsInt) {
        if (end >= text.length) return
        val add = ((fm.descent - fm.ascent) * extra).toInt()
        fm.descent += add
        fm.bottom += add
    }
}

/** Passes the player's subtitle lines through [look] on their way to the screen. */
@UnstableApi
class LookTextOutput(private val out: TextOutput, private val look: SubtitleLook) : TextOutput {
    override fun onCues(cueGroup: CueGroup) = out.onCues(CueGroup(look.apply(cueGroup.cues), cueGroup.presentationTimeUs))
    @Deprecated("Media3 calls onCues(CueGroup)")
    @Suppress("DEPRECATION")
    override fun onCues(cues: List<Cue>) = out.onCues(look.apply(cues))
}
