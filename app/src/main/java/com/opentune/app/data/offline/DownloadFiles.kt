package com.opentune.app.data.offline

import java.io.File
import java.security.MessageDigest

/**
 * Melofy's own folder for downloads. Other apps can't read it, Android doesn't back it up, and it
 * goes with the app. Names come from a digest of the song id, so no id can point anywhere else.
 */
class DownloadFiles(private val folder: File) {

    fun finished(name: String) = File(folder, name)

    fun name(songId: String, extension: String) = "${stem(songId)}.${extension.filter { it.isLetterOrDigit() }.take(5).ifEmpty { "audio" }}"

    /** What has been fetched so far. */
    fun part(songId: String) = File(folder, "${stem(songId)}$PART").also { folder.mkdirs() }

    /** Room left on the phone, in bytes. */
    fun room(): Long = folder.apply { mkdirs() }.usableSpace

    /** Deletes every file that belongs to none of these downloads. */
    fun sweep(names: Set<String>, waiting: Set<String>) {
        val parts = waiting.map { stem(it) + PART }
        folder.listFiles()?.filterNot { it.name in names || it.name in parts }?.forEach { it.delete() }
    }

    private fun stem(songId: String) =
        MessageDigest.getInstance("SHA-256").digest(songId.toByteArray()).take(16).joinToString("") { "%02x".format(it) }

    private companion object {
        const val PART = ".part"
    }
}
