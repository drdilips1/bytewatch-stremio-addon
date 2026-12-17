package com.hindiawaaz.app

import com.k2fsa.sherpa.onnx.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.io.File

// Runs the real engine through the native callback (the 1.2 crash), only when HA_PACK, HA_REF, HA_SR and the desktop JNI library are given.
class JniCallbackTest {
    @Test fun nativeCallback() {
        val dir = System.getenv("HA_PACK") ?: return
        val bb = ByteBuffer.wrap(File(System.getenv("HA_REF")).readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        val ref = FloatArray(bb.remaining()).also { bb.get(it) }
        val sr = System.getenv("HA_SR").toInt()
        val tts = OfflineTts(config = OfflineTtsConfig(model = OfflineTtsModelConfig(pocket = OfflineTtsPocketModelConfig(
            lmFlow = "$dir/lm_flow.int8.onnx", lmMain = "$dir/lm_main.int8.onnx", encoder = "$dir/encoder.onnx",
            decoder = "$dir/decoder.int8.onnx", textConditioner = "$dir/text_conditioner.onnx",
            vocabJson = "$dir/vocab.json", tokenScoresJson = "$dir/token_scores.json"), numThreads = 2), silenceScale = 1f))
        val lead = ref.copyOf(minOf(ref.size, sr * 9))
        fun cfg() = GenerationConfig(referenceAudio = lead, referenceSampleRate = sr, numSteps = 5, silenceScale = 1f,
            extra = mapOf("seed" to "1", "max_reference_audio_len" to "9", "temperature" to "0.3", "chunk_size" to "15"))
        val text = HindiText.forEngine("आज मौसम बहुत अच्छा है, और हम सब बाहर घूमने जाएंगे, फिर शाम को घर लौटकर खाना खाएंगे.")
        var calls = 0
        var t = System.nanoTime()
        val a = tts.generateWithConfigAndCallback(text, cfg(), CancelCheck { calls++; false })
        println("CLASS full: ${a.samples.size / a.sampleRate.toFloat()} s, callbacks $calls, ${(System.nanoTime()-t)/1e9} s")
        calls = 0; t = System.nanoTime()
        val b = tts.generateWithConfigAndCallback(text, cfg(), CancelCheck { calls++; true })
        println("CLASS cancelled: ${b.samples.size / b.sampleRate.toFloat()} s, callbacks $calls, ${(System.nanoTime()-t)/1e9} s")
        org.junit.Assert.assertTrue(a.samples.size > a.sampleRate * 2)
        org.junit.Assert.assertTrue(b.samples.size < a.samples.size / 2)
    }
}
