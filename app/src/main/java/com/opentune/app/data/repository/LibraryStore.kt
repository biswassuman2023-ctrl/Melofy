package com.opentune.app.data.repository

import androidx.room.withTransaction
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.entity.SongEntity
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.domain.model.AlbumCredit
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.Artwork
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import java.time.Clock
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.map

/**
 * What the library's repositories share: one way to write a song's details, one transaction per
 * change, and no song left behind that nothing uses.
 */
class LibraryStore @Inject constructor(
    val database: OpenTuneDatabase,
    private val clock: Clock,
) {
    private val songs get() = database.librarySongDao()

    fun now(): Long = clock.millis()

    /**
     * Runs [block] in one transaction, then drops songs nothing uses any more. Any failure undoes
     * all of it; [NotInLibrary] becomes `NotFound`.
     */
    suspend fun <T> change(block: suspend () -> T): AppResult<T> = try {
        appResultOf {
            database.withTransaction {
                block().also {
                    songs.deleteUnused()
                    // The triggers noted what was changed (`SyncTriggers`); this says when.
                    database.syncDao().stamp(now())
                }
            }
         }
    } catch (_: NotInLibrary) {
        AppResult.Failure(AppError.NotFound)
    }

    /**
     * Saves what is known of a song; call inside [change]. Only a song with an identity is saved,
     * because without its provider refs it could never be played. What was known stays known: an
     * empty new value never replaces an old one.
     */
    suspend fun saveSong(song: SongDetails) {
        if (!songs.isKnown(song.id.value)) throw NotInLibrary()
        val old = songs.find(song.id.value)
        val new = SongEntity(
            songId = song.id.value,
            title = song.title,
            artist = song.artist.orKnown(old?.artist),
            album = song.album.orKnown(old?.album),
            artworkUrl = song.artworkUrl.orKnown(old?.artworkUrl),
            durationMs = song.duration?.inWholeMilliseconds?.takeIf { it > 0 } ?: old?.durationMs,
            isrc = song.isrc.orKnown(old?.isrc),
            updatedAt = now(),
        )
        if (new.copy(updatedAt = old?.updatedAt ?: 0) != old) songs.save(new)
    }

    private fun String?.orKnown(known: String?): String? = this?.takeIf { it.isNotBlank() } ?: known

    /** [read], now and again after each change of [tables]; a failure is the last thing said. */
    fun <T> observe(vararg tables: String, read: suspend () -> T): Flow<AppResult<T>> =
        database.invalidationTracker.createFlow(*tables)
            .conflate()
            .map { AppResult.Success(read()) as AppResult<T> }
            .catch { error -> if (error is Exception) emit(AppResult.Failure(AppError.Unexpected(error.message))) else throw error }
}

/** The song, playlist or entry a change is about doesn't exist; undoes the transaction. Not an `Exception`, so nothing in between turns it into another failure. */
class NotInLibrary : Throwable()

internal fun SongEntity.toDetails() = SongDetails(
    id = SongId(songId),
    title = title,
    artist = artist,
    album = album,
    artworkUrl = artworkUrl,
    duration = durationMs?.milliseconds,
    isrc = isrc,
)

internal fun List<SongIdentityEntity>.refsBySong(): Map<String, Set<ProviderRef>> =
    groupBy({ it.songId }, { ProviderRef(ProviderId(it.providerId), it.externalId) }).mapValues { it.value.toSet() }

/** The song as the rest of Melofy uses it; null when it has no refs, so nothing could play it. */
internal fun SongEntity.toSong(refs: Map<String, Set<ProviderRef>>): Song? {
    val own = refs[songId] ?: return null
    return Song(
        id = SongId(songId),
        title = title,
        artists = listOfNotNull(artist?.let { ArtistCredit(it) }),
        album = album?.let { AlbumCredit(it) },
        duration = durationMs?.milliseconds,
        artwork = artworkUrl?.let { Artwork(it) },
        refs = own,
        isrc = isrc,
    )
}
