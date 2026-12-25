package com.opentune.app.domain.repository

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.DownloadMark
import com.opentune.app.domain.model.DownloadOwner
import com.opentune.app.domain.model.DownloadProgress
import com.opentune.app.domain.model.ListDownload
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongDownload
import com.opentune.app.domain.model.SongId
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Songs kept on the phone, from sources that allow it (the user's own server and YouTube). A
 * favourites list or playlist that is kept follows its songs: one added later is fetched too, one
 * taken out goes unless something else wants it.
 */
interface DownloadsRepository {

    /** Whether downloads mean anything here: a source that allows them is connected, or some are there. */
    val available: Flow<Boolean>

    /** In the order they were asked for; ends after a failure. */
    fun downloads(): Flow<AppResult<List<SongDownload>>>

    val progress: StateFlow<DownloadProgress?>

    /** Whether the connection in use has a data limit that downloads may not use, so that they wait for Wi-Fi. */
    val waitsForWifi: Flow<Boolean>

    fun mark(songId: SongId): Flow<DownloadMark>

    fun list(owner: DownloadOwner): Flow<ListDownload>

    /** The favourites and playlists that are kept, each with how much of it is here. */
    fun lists(): Flow<Map<DownloadOwner, ListDownload>>

    /** Asks for one song; again after it failed. `NotFound` when no source of it allows that. */
    suspend fun keep(song: SongDetails): AppResult<Unit>

    /** Keeps the favourites or a playlist, with every song in it that can be. */
    suspend fun keep(owner: DownloadOwner): AppResult<Unit>

    /** Takes one song off the phone, whoever wanted it. */
    suspend fun remove(songId: SongId): AppResult<Unit>

    /** Stops keeping a list. Songs that something else wants stay. */
    suspend fun release(owner: DownloadOwner): AppResult<Unit>

    suspend fun removeAll(): AppResult<Unit>

    /** Goes on with what was waiting, and starts following the kept lists. Once per process. */
    fun start()
}

/** The file of a song that is on the phone. */
fun interface OfflineSongs {
    suspend fun file(songId: SongId): File?

    companion object {
        val None = OfflineSongs { null }
    }
}
