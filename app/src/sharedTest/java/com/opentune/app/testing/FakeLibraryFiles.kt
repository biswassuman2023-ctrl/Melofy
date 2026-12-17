package com.opentune.app.testing

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.FileOutcome
import com.opentune.app.domain.model.ImportWork
import com.opentune.app.domain.model.PlaylistImport
import com.opentune.app.domain.repository.LibraryCopyRepository
import com.opentune.app.domain.repository.PlaylistImportRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** Copies and imports that only remember what was asked; every file ends in [outcome]. */
class FakeLibraryFiles : LibraryCopyRepository, PlaylistImportRepository {
    val asked = mutableListOf<String>()
    var outcome = FileOutcome.DONE
    val waiting = MutableStateFlow(emptyList<PlaylistImport>())

    override val imports = waiting.map { AppResult.Success(it) }
    override val work = MutableStateFlow(ImportWork())

    override suspend fun saveTo(address: String) = done("save $address")
    override suspend fun bringFrom(address: String) = done("bring $address")
    override suspend fun read(address: String) = done("read $address")

    override fun start(id: String) {
        asked += "start $id"
    }

    override fun stop() {
        asked += "stop"
    }

    override suspend fun lookAgain(id: String) {
        asked += "again $id"
    }

    override suspend fun discard(id: String) {
        asked += "discard $id"
    }

    private fun done(what: String): FileOutcome {
        asked += what
        return outcome
    }
}
