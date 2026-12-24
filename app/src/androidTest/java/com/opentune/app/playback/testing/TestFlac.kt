package com.opentune.app.playback.testing

import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.sin

/**
 * A real FLAC file holding a mono sine tone, made in memory: every block is stored as it is
 * ("verbatim"), which any FLAC decoder must play. So tests need no audio files, and nobody's music.
 */
object TestFlac {
    private const val BLOCK = 4_096

    /** [bits] is 16 or 24; [sampleRate] 44100, 48000 or 96000. Lasts at least [durationMs]. */
    fun tone(durationMs: Int, sampleRate: Int, bits: Int): ByteArray {
        val blocks = ((sampleRate.toLong() * durationMs / 1_000 + BLOCK - 1) / BLOCK).toInt()
        val samples = blocks.toLong() * BLOCK
        val file = ByteArrayOutputStream()
        file.write("fLaC".toByteArray())
        file.number(0x80_000022, 4) // The one and last header, 34 bytes: STREAMINFO.
        file.number(BLOCK.toLong(), 2)
        file.number(BLOCK.toLong(), 2)
        file.number(0, 6) // Frame sizes aren't said.
        file.number((sampleRate.toLong() shl 44) or ((bits - 1).toLong() shl 36) or samples, 8)
        file.write(ByteArray(16)) // Nor is the checksum of the sound.
        val loudness = ((1 shl (bits - 1)) - 1) * 0.3
        repeat(blocks) { block ->
            val frame = ByteArrayOutputStream()
            frame.number(0xFFF8, 2)
            frame.write(0xC0 or RATES.getValue(sampleRate))
            frame.write(if (bits == 24) 0b0000_1100 else 0b0000_1000)
            frame.write(if (block < 0x80) byteArrayOf(block.toByte()) else byteArrayOf((0xC0 or (block shr 6)).toByte(), (0x80 or (block and 0x3F)).toByte()))
            frame.write(crc(frame.toByteArray(), 8, 0x07))
            frame.write(0b0000_0010)
            repeat(BLOCK) { i ->
                val at = block.toLong() * BLOCK + i
                frame.number((sin(2 * PI * 440.0 * at / sampleRate) * loudness).toLong(), bits / 8)
            }
            frame.number(crc(frame.toByteArray(), 16, 0x8005).toLong(), 2)
            file.write(frame.toByteArray())
        }
        return file.toByteArray()
    }

    private val RATES = mapOf(44_100 to 0b1001, 48_000 to 0b1010, 96_000 to 0b1011)

    /** The lowest [bytes] bytes of [value], the highest first. */
    private fun ByteArrayOutputStream.number(value: Long, bytes: Int) {
        for (at in bytes - 1 downTo 0) write((value shr (at * 8)).toInt() and 0xFF)
    }

    private fun crc(data: ByteArray, width: Int, polynomial: Int): Int {
        val top = 1 shl (width - 1)
        val mask = (1 shl width) - 1
        var crc = 0
        data.forEach { byte ->
            crc = crc xor ((byte.toInt() and 0xFF) shl (width - 8))
            repeat(8) { crc = (if (crc and top != 0) (crc shl 1) xor polynomial else crc shl 1) and mask }
        }
        return crc
    }
}
