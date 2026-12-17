package com.hindiawaaz.app

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.FileDescriptor
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 16-bit mono WAV files (voice samples). */
object Wav {
    class Pcm(val bytes: ByteArray, val sampleRate: Int) {
        fun toFloats(): FloatArray {
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            return FloatArray(buf.remaining()) { buf.get(it) / 32768f }
        }

        companion object {
            fun of(x: FloatArray, rate: Int): Pcm {
                val out = ByteArray(x.size * 2)
                for ((i, f) in x.withIndex()) {
                    val v = (f.coerceIn(-1f, 1f) * 32767f).toInt()
                    out[2 * i] = (v and 0xff).toByte()
                    out[2 * i + 1] = ((v shr 8) and 0xff).toByte()
                }
                return Pcm(out, rate)
            }
        }
    }

    fun write(file: File, pcm: Pcm) {
        val dataLen = pcm.bytes.size
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + dataLen); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(pcm.sampleRate); putInt(pcm.sampleRate * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(dataLen)
        }.array()
        file.outputStream().use { it.write(header); it.write(pcm.bytes) }
    }

    /** Reads a 16-bit mono WAV written by [write]. */
    fun read(file: File): Pcm {
        RandomAccessFile(file, "r").use { f ->
            fun int32(): Int = Integer.reverseBytes(f.readInt())
            fun int16(): Int = java.lang.Short.reverseBytes(f.readShort()).toInt() and 0xffff
            val tag = ByteArray(4)
            f.readFully(tag)
            if (String(tag, Charsets.US_ASCII) != "RIFF") error("Not a WAV file")
            f.seek(12)
            var rate = 0
            while (f.filePointer + 8 <= f.length()) {
                f.readFully(tag)
                val id = String(tag, Charsets.US_ASCII)
                val size = int32().toLong() and 0xffffffffL
                val start = f.filePointer
                when (id) {
                    "fmt " -> { int16(); int16(); rate = int32() }
                    "data" -> {
                        val real = f.length() - start
                        val bytes = ByteArray((if (size == 0L || size > real) real else size).toInt())
                        f.seek(start)
                        f.readFully(bytes)
                        return Pcm(bytes, rate)
                    }
                }
                f.seek(start + size + (size and 1))
            }
            error("WAV file has no data")
        }
    }
}

/** Streams 16-bit PCM into an AAC encoder and an MP4 container. */
/** A 16-bit mono WAV written piece by piece (any length); sizes are filled in by [close]. */
class WavStream(private val file: File, private val rate: Int) : java.io.Closeable {
    private val out = java.io.BufferedOutputStream(file.outputStream(), 1 shl 16)
    private var data = 0L

    init { out.write(ByteArray(44)) }

    fun write(pcm: ByteArray) { out.write(pcm); data += pcm.size }

    override fun close() {
        out.close()
        RandomAccessFile(file, "rw").use { f ->
            f.write(ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray()); putInt((36 + data).toInt()); put("WAVE".toByteArray())
                put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
                putInt(rate); putInt(rate * 2); putShort(2); putShort(16)
                put("data".toByteArray()); putInt(data.toInt())
            }.array())
        }
    }
}

class AacWriter(fd: FileDescriptor, val sampleRate: Int, val channels: Int, private val bitRate: Int = 64_000) {
    /** Encoded bytes written to the file so far. */
    var bytesWritten = 0L
        private set
    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    private val muxer = MediaMuxer(fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private val info = MediaCodec.BufferInfo()
    private var track = -1
    private var muxing = false
    private var samples = 0L

    init {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
    }


    fun writePcm(pcm: ByteArray, len: Int) = feed(pcm, len)

    private fun feed(pcm: ByteArray, len: Int) {
        var pos = 0
        while (len - pos >= 2) {
            val idx = codec.dequeueInputBuffer(10_000)
            if (idx >= 0) {
                val buf = codec.getInputBuffer(idx)!!
                buf.clear()
                val n = minOf(buf.remaining(), len - pos) and 1.inv() // whole 16-bit samples
                buf.put(pcm, pos, n)
                codec.queueInputBuffer(idx, 0, n, samples * 1_000_000L / sampleRate, 0)
                samples += n / (2 * channels)
                pos += n
            }
            drain(false)
        }
    }

    private fun drain(endOfStream: Boolean) {
        while (true) {
            val idx = codec.dequeueOutputBuffer(info, 10_000)
            when {
                idx == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) return
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxing = true
                }
                idx >= 0 -> {
                    val buf = codec.getOutputBuffer(idx)!!
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0 && muxing) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        muxer.writeSampleData(track, buf, info)
                        bytesWritten += info.size
                    }
                    codec.releaseOutputBuffer(idx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    fun finish() {
        while (true) {
            val idx = codec.dequeueInputBuffer(10_000)
            if (idx >= 0) {
                codec.queueInputBuffer(idx, 0, 0, samples * 1_000_000L / sampleRate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                break
            }
            drain(false)
        }
        drain(true)
        codec.stop()
        codec.release()
        muxer.stop()
        muxer.release()
    }

    fun release() {
        runCatching { codec.release() }
        runCatching { muxer.release() }
    }
}

