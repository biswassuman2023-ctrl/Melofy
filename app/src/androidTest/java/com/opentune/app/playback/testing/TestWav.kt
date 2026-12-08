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
}
