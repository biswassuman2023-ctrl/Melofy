package com.opentune.app.data.backup

import android.util.Log
import com.opentune.app.core.common.dispatcher.IoDispatcher
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.domain.model.FileOutcome
import com.opentune.app.domain.repository.LibraryCopyRepository
import com.opentune.app.domain.repository.RestoreProblem
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** The same file as Android's backup carries ([LibraryFile]), where the user wants it. */
internal class LibraryCopy @Inject constructor(
    private val transfer: LibraryTransfer,
    private val files: ChosenFiles,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : LibraryCopyRepository {

    override suspend fun saveTo(address: String): FileOutcome = withContext(io) {
        when (val done = appResultOf { files.write(address, transfer.export().copy(owner = null).encode()) }) {
            is AppResult.Success -> FileOutcome.DONE
            is AppResult.Failure -> FileOutcome.UNREADABLE.also { Log.w(TAG, "Writing a copy failed (${done.error::class.simpleName})") }
        }
    }

    override suspend fun bringFrom(address: String): FileOutcome = withContext(io) {
        val text = try {
            files.read(address)
        } catch (_: IOException) {
            return@withContext FileOutcome.UNREADABLE
        }
        when (val file = readLibraryFile(text)) {
            is ReadFile.Bad -> if (file.problem == RestoreProblem.NEWER) FileOutcome.NEWER else FileOutcome.NOT_THIS_KIND
            is ReadFile.Good -> if (transfer.import(file.library) is AppResult.Success) FileOutcome.DONE else FileOutcome.UNREADABLE
        }
    }

    private companion object {
        const val TAG = "MelofyLibrary"
    }
}
