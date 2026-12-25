package com.opentune.app.data.search

import android.util.Log
import com.opentune.app.core.common.dispatcher.IoDispatcher
import com.opentune.app.data.discovery.SavedPool
import com.opentune.app.data.discovery.readPool
import com.opentune.app.data.discovery.ref
import com.opentune.app.data.discovery.toSaved
import com.opentune.app.data.discovery.toSong
import com.opentune.app.data.discovery.writePool
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.SearchedSongsRepository
import com.opentune.app.domain.repository.SongIdentityRepository
import java.io.File
import java.io.IOException
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Where the songs picked from Search are kept: in the app's own files, never backed up. */
class SearchedSongsFile(val file: File)

/**
 * The songs picked from Search in one small file, written as the songs to discover are: names,
 * covers' addresses and refs, never a stream. Their Melofy ids are looked up again when it is read.
 */
@Singleton
class FileSearchedSongs @Inject constructor(
    private val place: SearchedSongsFile,
    private val identity: SongIdentityRepository,
    private val clock: Clock,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : SearchedSongsRepository {

    private val work = Mutex()
    private val kept = MutableStateFlow<List<Song>?>(null)

    override val songs: Flow<List<Song>> = kept.onSubscription { change { it } }.filterNotNull()

    override suspend fun record(song: Song) = change { songs -> (listOf(song) + songs.filterNot { it.id == song.id }).take(MOST) }

    override suspend fun remove(songId: SongId) = change { songs -> songs.filterNot { it.id == songId } }

    override suspend fun clear() = change { emptyList() }

    private suspend fun change(edit: (List<Song>) -> List<Song>) = withContext(io) {
        work.withLock {
            val before = kept.value ?: read()
            val after = edit(before)
            kept.value = after
            if (after != before) write(after)
        }
    }

    private suspend fun read(): List<Song> {
        val saved = place.file.readPool()?.songs.orEmpty()
        return try {
            val ids = identity.songIdsFor(saved.mapNotNull { it.ref })
            saved.mapNotNull { song -> song.ref?.let(ids::get)?.let(song::toSong) }.distinctBy { it.id }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList<Song>().also { Log.w(TAG, "Couldn't read the songs picked from Search: ${e.javaClass.simpleName}") }
        }
    }

    /** They are only a convenience: when they can't be saved they last until Melofy is closed. */
    private fun write(songs: List<Song>) = try {
        place.file.writePool(SavedPool(fetchedAt = clock.millis(), songs = songs.mapNotNull { it.toSaved(needsCover = false) }))
    } catch (e: IOException) {
        Log.w(TAG, "Couldn't save the songs picked from Search", e)
        Unit
    }

    private companion object {
        const val TAG = "MelofySearch"
        const val MOST = 20
    }
}
