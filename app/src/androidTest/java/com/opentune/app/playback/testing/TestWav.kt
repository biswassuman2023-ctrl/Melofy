package com.opentune.app.playback.testing

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/** Generates a mono 16-bit PCM WAV sine tone in memory, so tests need no audio files. */
object TestWav {
    fun tone(durationMs: Int, sampleRate: Int = 8_000, frequencyHz: Double = 440.0): ByteArray {
        val samples = (sampleRate.toLong() * durationMs / 1_000).toInt()
        val dataSize = samples * 2
        val buffer = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray()).putInt(36 + dataSize).put("WAVE".toByteArray())
        buffer.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(sampleRate).putInt(sampleRate * 2).putShort(2).putShort(16)
        buffer.put("data".toByteArray()).putInt(dataSize)
        repeat(samples) { i ->
            buffer.putShort((sin(2 * PI * frequencyHz * i / sampleRate) * Short.MAX_VALUE * 0.3).toInt().toShort())
        }
        return buffer.array()
    }

    /** The same tone with [silenceMs] of true silence in its middle. */
    fun toneWithSilence(toneMs: Int, silenceMs: Int, sampleRate: Int = 8_000): ByteArray {
        val wav = tone(toneMs * 2 + silenceMs, sampleRate)
        val from = 44 + (sampleRate.toLong() * toneMs / 1_000).toInt() * 2
        wav.fill(0, from, from + (sampleRate.toLong() * silenceMs / 1_000).toInt() * 2)
        return wav
    }

    /** A mono 24-bit tone: high-resolution sound, as a lossless source would have. */
    fun tone24Bit(durationMs: Int, sampleRate: Int = 48_000): ByteArray {
        val samples = (sampleRate.toLong() * durationMs / 1_000).toInt()
        val buffer = ByteBuffer.allocate(44 + samples * 3).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray()).putInt(36 + samples * 3).put("WAVE".toByteArray())
        buffer.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(sampleRate).putInt(sampleRate * 3).putShort(3).putShort(24)
        buffer.put("data".toByteArray()).putInt(samples * 3)
        repeat(samples) { i ->
            val value = (sin(2 * PI * 440.0 * i / sampleRate) * 0x7FFFFF * 0.3).toInt()
            buffer.put(value.toByte()).put((value shr 8).toByte()).put((value shr 16).toByte())
        }
        return buffer.array()
    }
}
