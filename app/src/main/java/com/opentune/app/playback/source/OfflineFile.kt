package com.opentune.app.playback.source

import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.OfflineSongs
import java.io.File
import java.io.InterruptedIOException
import kotlinx.coroutines.runBlocking

/** The file one song was kept in, if it was. */
internal class OfflineFile(private val songs: OfflineSongs) {

    private var asked = false
    private var file: File? = null

    /**
     * Looked for once: a song that began as a stream goes on as one, so a download that finishes
     * meanwhile never swaps the file under the player. A file removed while it plays is null from
     * then on, and the song goes on as a stream.
     */
    fun of(songId: SongId): File? {
        if (!asked) {
            file = try {
                runBlocking { songs.file(songId) }
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                throw InterruptedIOException("Looking for the file was interrupted").apply { initCause(interrupted) }
            }
            asked = true
        }
        return file?.takeIf { it.exists() }
    }
}
