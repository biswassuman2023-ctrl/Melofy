package com.opentune.app.testing

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.FileFilter
import com.opentune.app.domain.model.FileImport
import com.opentune.app.domain.model.FileOutcome
import com.opentune.app.domain.model.FileReading
import com.opentune.app.domain.model.FileTrack
import com.opentune.app.domain.model.FileWork
import com.opentune.app.domain.model.FoundSong
import com.opentune.app.domain.model.SongChoices
import com.opentune.app.domain.repository.LibraryCopyRepository
import com.opentune.app.domain.repository.PlaylistImportRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** Copies that only remember what was asked; every file ends in [outcome]. */
class FakeLibraryFiles : LibraryCopyRepository {
    val asked = mutableListOf<String>()
    var outcome = FileOutcome.DONE

    override suspend fun saveTo(address: String) = done("save $address")
    override suspend fun bringFrom(address: String) = done("bring $address")

    private fun done(what: String): FileOutcome {
        asked += what
        return outcome
    }
}

/** Playlists from a file that are what the test says, and remember what was asked. */
class FakePlaylistImports : PlaylistImportRepository {
    val asked = mutableListOf<String>()
    val all = MutableStateFlow(emptyList<FileImport>())
    val songs = MutableStateFlow(emptyList<FileTrack>())
    var reading = FileReading(FileOutcome.DONE)
    var choices = SongChoices()

    override val imports = all.map { AppResult.Success(it) }
    override val work = MutableStateFlow(FileWork())

    override fun tracks(id: String, filter: FileFilter, limit: Int) = songs.map { it.take(limit) }.also { asked += "$filter $limit" }
    override fun track(id: String, position: Int) = songs.map { songs -> songs.firstOrNull { it.position == position } }
    override suspend fun read(addresses: List<String>) = reading.also { asked += "read $addresses" }

    override fun look(id: String) {
        asked += "look $id"
    }

    override fun pause() {
        asked += "pause"
    }

    override suspend fun lookAgain(id: String) {
        asked += "again $id"
    }

    override suspend fun pick(id: String, position: Int, picked: Boolean) {
        asked += "pick $position $picked"
    }

    override suspend fun pickAll(id: String, picked: Boolean) {
        asked += "all $picked"
    }

    override suspend fun search(words: String) = choices.also { asked += "search $words" }

    override suspend fun choose(id: String, position: Int, song: FoundSong) {
        asked += "choose $position ${song.title}"
    }

    override fun save(id: String) {
        asked += "save $id"
    }

    override suspend fun discard(id: String) {
        asked += "discard $id"
    }

    override fun clear() = Unit
}
