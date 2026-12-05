package com.cinemora.app.core.player

import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.cinemora.app.core.data.settings.AudioPrefs
import com.cinemora.app.core.data.settings.EqPreset
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/** What the sound processor does right now; written from the UI thread, read on the audio thread. */
class SoundSettings {
    @Volatile var dialogue = false
    @Volatile var night = false
    /** Read when a track starts; changing it needs the player to restart (done by the player). */
    @Volatile var downmix = true

    fun apply(a: AudioPrefs) { dialogue = a.dialogue; night = a.night; downmix = a.downmix }
}

/**
 * Cinemora's own sound processing, in software so it works the same on every phone:
 *  - 5.1 and 7.1 mixed down to stereo with the centre (dialogue) channel kept at full level, instead of the
 *    usual −3 dB that buries voices on headphones and phone speakers;
 *  - Dialogue Focus: centre channel raised further, or for stereo, the middle (where voices sit) raised over the sides;
 *  - Night mode: a gentle compressor that lowers loud peaks and lifts quiet passages;
 *  - a soft limiter at the end so nothing clips.
 * Works on 16-bit PCM (what Media3 produces by default); anything else passes through untouched.
 */
@UnstableApi
class SoundProcessor(private val settings: SoundSettings) : BaseAudioProcessor() {
    private var inChannels = 0
    private var outChannels = 0
    private var sampleRate = 48_000
    private var envelope = 0f
    private var attack = 0f
    private var release = 0f

    override fun onConfigure(input: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (input.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        inChannels = input.channelCount
        sampleRate = input.sampleRate
        outChannels = if (settings.downmix && (inChannels == 6 || inChannels == 8)) 2 else inChannels
        attack = coefficient(5f)
        release = coefficient(250f)
        return AudioProcessor.AudioFormat(input.sampleRate, outChannels, C.ENCODING_PCM_16BIT)
    }

    private fun coefficient(ms: Float) = exp(-1f / (sampleRate * ms / 1000f))

    override fun queueInput(input: ByteBuffer) {
        val frames = input.remaining() / (2 * inChannels)
        if (frames == 0) return
        val out = replaceOutputBuffer(frames * 2 * outChannels).order(ByteOrder.nativeOrder())
        val inBuf = input.order(ByteOrder.nativeOrder())
        val frame = FloatArray(inChannels)
        val dialogue = settings.dialogue
        val night = settings.night
        repeat(frames) {
            for (c in 0 until inChannels) frame[c] = inBuf.short / 32768f
            var l: Float
            var r: Float
            if (outChannels == 2 && inChannels >= 6) {
                // Android order: FL FR FC LFE BL BR (SL SR).
                val centre = frame[2] * if (dialogue) 1.4f else 1f
                val surroundL = frame[4] + if (inChannels == 8) frame[6] else 0f
                val surroundR = frame[5] + if (inChannels == 8) frame[7] else 0f
                val sw = if (dialogue) 0.45f else 0.6f
                l = frame[0] + centre + sw * surroundL + 0.3f * frame[3]
                r = frame[1] + centre + sw * surroundR + 0.3f * frame[3]
                val norm = 1f / (1.9f + sw * (if (inChannels == 8) 2 else 1))
                l *= norm; r *= norm
            } else if (inChannels == 2) {
                l = frame[0]; r = frame[1]
                if (dialogue) {
                    val mid = (l + r) * 0.5f * 1.35f
                    val side = (l - r) * 0.5f * 0.7f
                    l = mid + side; r = mid - side
                }
            } else {
                // Mono, or multichannel kept as is: only the dialogue boost on the centre and the compressor apply.
                if (dialogue && inChannels >= 3) frame[2] *= 1.4f
                l = 0f; r = 0f
            }
            if (outChannels == 2 || inChannels == 2) {
                val g = if (night) compressorGain(maxOf(abs(l), abs(r))) else 1f
                out.putShort(toShort(limit(l * g)))
                out.putShort(toShort(limit(r * g)))
            } else {
                var peak = 0f
                for (c in 0 until inChannels) peak = maxOf(peak, abs(frame[c]))
                val g = if (night) compressorGain(peak) else 1f
                for (c in 0 until inChannels) out.putShort(toShort(limit(frame[c] * g)))
            }
        }
        out.flip()
    }

    /** −24 dB threshold, 3:1, up to +9 dB lift for quiet parts: loud scenes come down, whispers come up. */
    private fun compressorGain(level: Float): Float {
        envelope = if (level > envelope) attack * envelope + (1 - attack) * level else release * envelope + (1 - release) * level
        val db = 20 * log10(envelope.coerceAtLeast(1e-5f))
        val threshold = -24f
        val over = db - threshold
        val reduction = if (over > 0) over - over / 3f else 0f
        val makeup = 9f
        return 10f.pow((makeup - reduction).coerceAtMost(makeup) / 20f).coerceAtMost(if (db < -55) 1f else 3f)
    }

    override fun onReset() { envelope = 0f }

    companion object {
        /** Soft knee above 0.8 so boosted sound never hard-clips. */
        fun limit(x: Float): Float {
            val a = abs(x)
            if (a <= 0.8f) return x
            val over = (a - 0.8f) / 0.2f
            val y = 0.8f + 0.2f * (over / (1 + over))
            return if (x < 0) -y else y
        }

        private fun toShort(x: Float): Short = (x * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
    }
}

/**
 * Equaliser and loudness boost through Android's own audio effects on the player's audio session:
 * hardware-assisted on most phones, so they cost almost no battery. A phone without them simply skips them.
 */
class SoundEffects {
    private var session = C.AUDIO_SESSION_ID_UNSET
    private var eq: Equalizer? = null
    private var loud: LoudnessEnhancer? = null
    var available = true
        private set

    fun attach(sessionId: Int, prefs: AudioPrefs) {
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId == session) { apply(prefs); return }
        release()
        session = sessionId
        eq = runCatching { Equalizer(0, sessionId) }.getOrNull()
        loud = runCatching { LoudnessEnhancer(sessionId) }.getOrNull()
        available = eq != null
        apply(prefs)
    }

    fun apply(prefs: AudioPrefs) {
        eq?.let { e ->
            runCatching {
                val range = e.bandLevelRange
                val shaped = prefs.eq != EqPreset.Flat || prefs.bass > 0 || prefs.dialogue
                e.enabled = shaped
                if (shaped) for (b in 0 until e.numberOfBands) {
                    val hz = e.getCenterFreq(b.toShort()) / 1000
                    val mb = EqCurve.gainMb(prefs, hz).coerceIn(range[0].toInt(), range[1].toInt())
                    e.setBandLevel(b.toShort(), mb.toShort())
                }
            }
        }
        loud?.let { l ->
            runCatching {
                l.setTargetGain(prefs.boost * 10)
                l.enabled = prefs.boost > 0
            }
        }
    }

    fun release() {
        runCatching { eq?.release() }; runCatching { loud?.release() }
        eq = null; loud = null; session = C.AUDIO_SESSION_ID_UNSET
    }
}

/** Gains (millibels) per frequency for each preset, with bass and Dialogue Focus added on top. */
object EqCurve {
    fun gainMb(p: AudioPrefs, hz: Int): Int {
        var db = when (p.eq) {
            EqPreset.Flat -> 0f
            EqPreset.Movie -> when { hz < 120 -> 3f; hz in 1000..4000 -> 2f; hz > 8000 -> 1f; else -> 0f }
            EqPreset.Music -> when { hz < 250 -> 4f; hz in 250..800 -> 0f; hz in 800..3000 -> -1f; hz > 6000 -> 3f; else -> 1f }
            EqPreset.Voice -> when { hz < 200 -> -4f; hz in 1000..4000 -> 5f; hz > 8000 -> -1f; else -> 1f }
        }
        if (hz < 150) db += 8f * p.bass / 100f
        if (p.dialogue) db += when { hz < 200 -> -2f; hz in 1000..4000 -> 3f; else -> 0f }
        return (db * 100).roundToInt()
    }
}
