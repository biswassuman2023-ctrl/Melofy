package com.opentune.app.testing

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.ConnectProblem
import com.opentune.app.domain.model.DownloadMark
import com.opentune.app.domain.model.DownloadOwner
import com.opentune.app.domain.model.DownloadProgress
import com.opentune.app.domain.model.ListDownload
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongDownload
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.DownloadsRepository
import com.opentune.app.domain.repository.MusicServerRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** Downloads in memory: shows what a test puts in it and remembers what was asked. */
class FakeDownloads(available: Boolean = false) : DownloadsRepository {
    override val available = MutableStateFlow(available)
    override val progress = MutableStateFlow<DownloadProgress?>(null)
    override val waitsForWifi = MutableStateFlow(false)
    val songs = MutableStateFlow<List<SongDownload>>(emptyList())
    val marks = MutableStateFlow<Map<SongId, DownloadMark>>(emptyMap())
    val lists = MutableStateFlow<Map<DownloadOwner, ListDownload>>(emptyMap())
    val asked = mutableListOf<String>()
    var fails = false

    override fun downloads(): Flow<AppResult<List<SongDownload>>> = songs.map { AppResult.Success(it) }
    override fun mark(songId: SongId) = marks.map { it[songId] ?: DownloadMark.IMPOSSIBLE }
    override fun list(owner: DownloadOwner) = lists.map { it[owner] ?: ListDownload() }
    override fun lists() = lists.map { all -> all.filterValues { it.kept } }
    override suspend fun keep(song: SongDetails) = answer("keep ${song.id.value}")
    override suspend fun keep(owner: DownloadOwner) = answer("keep $owner")
    override suspend fun remove(songId: SongId) = answer("remove ${songId.value}")
    override suspend fun release(owner: DownloadOwner) = answer("release $owner")
    override suspend fun removeAll() = answer("remove all")
    override fun start() = Unit

    private fun answer(what: String): AppResult<Unit> {
        asked += what
        return if (fails) AppResult.Failure(AppError.Unexpected("test")) else AppResult.Success(Unit)
    }
}

/** A server that connects, or gives [problem], and then answers or gives it too. */
class InMemoryMusicServer(initial: MusicServer? = null) : MusicServerRepository {
    override val server = MutableStateFlow(initial)
    var problem: ConnectProblem? = null

    override suspend fun connect(address: String, username: String, password: String): ConnectProblem? {
        if (problem == null) server.value = MusicServer(address, username)
        return problem
    }

    var checks = 0

    override suspend fun check(): ConnectProblem? {
        checks++
        return problem
    }

    override suspend fun disconnect() {
        server.value = null
    }
}
