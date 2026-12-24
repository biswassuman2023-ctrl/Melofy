package com.opentune.app.data.backup

import android.util.Log
import com.opentune.app.core.common.dispatcher.ApplicationScope
import com.opentune.app.core.common.dispatcher.IoDispatcher
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.sync.SyncLibrary
import com.opentune.app.domain.repository.LibraryRestore
import com.opentune.app.domain.repository.RestoreProblem
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Where the library's backup lives. [library] is the only file of the library that Android backs up
 * (`res/xml/backup_rules.xml` and `data_extraction_rules.xml` name it); [marker] is somewhere Android
 * never backs up, so it is missing exactly when Melofy runs for the first time after an install.
 */
class LibraryBackupFiles(val library: File, val marker: File)

/**
 * Keeps [LibraryBackupFiles.library] a true copy of the favourites and playlists, so Android's
 * backup carries those and nothing else (no history, no searches, no queue; no database at all).
 *
 * Once per process, first, it looks for a file that Android has brought back: the marker is missing
 * but the file is there. That one is imported, once, before anything is written. A file that can't
 * be used is set aside, never overwritten or deleted, and the user is told.
 */
@Singleton
class LibraryBackup @Inject internal constructor(
    private val database: OpenTuneDatabase,
    private val transfer: LibraryTransfer,
    private val sync: SyncLibrary,
    private val files: LibraryBackupFiles,
    @param:ApplicationScope private val scope: CoroutineScope,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : LibraryRestore {

    private val started = AtomicBoolean(false)
    private val mutableChecked = MutableStateFlow(false)
    private val mutableProblem = MutableStateFlow<RestoreProblem?>(null)

    override val checked: StateFlow<Boolean> = mutableChecked.asStateFlow()
    override val problem: Flow<RestoreProblem?> = mutableProblem.asStateFlow()

    override fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch(io) {
            val mayWrite = try {
                restoreOnce()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Looking for a restored library failed (${e::class.simpleName})")
                false
            } finally {
                mutableChecked.value = true
            }
            if (mayWrite) keepCopying()
        }
    }

    override suspend fun problemTold() {
        mutableProblem.value = null
        withContext(io) {
            try {
                mark(null)
            } catch (e: IOException) {
                Log.w(TAG, "Saving the restore marker failed (${e::class.simpleName})")
            }
        }
    }

    /**
     * Whether the file may be written from now on. Not after an import that failed: the file is then
     * the only copy there is, and the next start tries again.
     */
    private suspend fun restoreOnce(): Boolean {
        if (files.marker.exists()) {
            mutableProblem.value = files.marker.readText().toProblem()
            return true
        }
        val problem = if (files.library.exists()) {
            when (val file = readLibraryFile(files.library.readText())) {
                is ReadFile.Good -> when (val result = transfer.import(file.library)) {
                    is AppResult.Success -> {
                        file.library.owner?.let { sync.restoredFor(it) }
                        null
                    }
                    is AppResult.Failure -> {
                        Log.w(TAG, "Importing the restored library failed (${result.error::class.simpleName})")
                        return false
                    }
                }
                is ReadFile.Bad -> {
                    setAside()
                    file.problem
                }
            }
        } else {
            null
        }
        mark(problem)
        mutableProblem.value = problem
        return true
    }

    private fun setAside() {
        val aside = generateSequence(1) { it + 1 }
            .map { File(files.library.parentFile, "library-set-aside-$it.json") }
            .first { !it.exists() }
        if (!files.library.renameTo(aside)) throw IOException("The file couldn't be set aside")
    }

    /** The marker's text is the problem the user hasn't been told about yet, if there is one. */
    private fun mark(problem: RestoreProblem?) {
        files.marker.parentFile?.mkdirs()
        files.marker.writeText(problem?.name ?: CHECKED)
    }

    private fun String.toProblem(): RestoreProblem? = RestoreProblem.entries.firstOrNull { it.name == trim() }

    /** Writes once after each start (a change may have been missed), then a moment after every change. */
    private suspend fun keepCopying() {
        database.invalidationTracker.createFlow("favourite", "playlist", "playlist_song", "song", "sync_state").conflate().collect {
            delay(WRITE_AFTER)
            try {
                write()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Writing the library's backup failed (${e::class.simpleName})")
            }
        }
    }

    /** To another file first, then renamed, so a half-written one is never backed up. */
    private suspend fun write() {
        val library = transfer.export()
        val file = files.library
        if (library.isEmpty && !file.exists()) return
        val bytes = library.encode().toByteArray()
        if (file.exists() && file.length() == bytes.size.toLong() && file.readBytes().contentEquals(bytes)) return
        file.parentFile?.mkdirs()
        val next = File(file.parentFile, "${file.name}.tmp")
        FileOutputStream(next).use {
            it.write(bytes)
            it.fd.sync()
        }
        if (!next.renameTo(file)) throw IOException("The file couldn't be renamed")
    }

    internal companion object {
        const val TAG = "MelofyLibrary"
        const val CHECKED = "checked"
        val WRITE_AFTER = 2.seconds
    }
}
