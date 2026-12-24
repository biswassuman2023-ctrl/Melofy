package com.opentune.app.data.backup

import android.content.Context
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.inject.Inject

/** Files the user picked in Android's own file screen. Their addresses are good for this once. */
interface ChosenFiles {

    /** The whole text. Throws an [IOException] for one that is gone, or longer than [LONGEST]. */
    @Throws(IOException::class)
    fun read(address: String): String = bytes(address).decodeToString()

    /** The whole file as it is, with the same limits. */
    @Throws(IOException::class)
    fun bytes(address: String): ByteArray

    @Throws(IOException::class)
    fun write(address: String, text: String)

    companion object {
        const val LONGEST = 32 * 1024 * 1024
    }
}

class AndroidChosenFiles @Inject constructor(@param:ApplicationContext private val context: Context) : ChosenFiles {

    override fun bytes(address: String): ByteArray = opening {
        val source = context.contentResolver.openInputStream(address.toUri()) ?: throw IOException("No such file")
        source.use {
            val text = ByteArrayOutputStream()
            val part = ByteArray(PART)
            while (true) {
                val count = it.read(part)
                if (count < 0) break
                if (text.size() + count > ChosenFiles.LONGEST) throw IOException("The file is too long")
                text.write(part, 0, count)
            }
            text.toByteArray()
        }
    }

    /** "wt": a file that is written over is emptied first. */
    override fun write(address: String, text: String) = opening {
        val target = context.contentResolver.openOutputStream(address.toUri(), "wt") ?: throw IOException("No such file")
        target.use { it.write(text.encodeToByteArray()) }
    }

    /** Other apps serve these files, and may fail in their own ways. */
    private fun <T> opening(work: () -> T): T = try {
        work()
    } catch (e: RuntimeException) {
        throw IOException("The file couldn't be used", e)
    }

    private companion object {
        const val PART = 64 * 1024
    }
}
