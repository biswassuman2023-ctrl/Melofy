package com.opentune.app.data.backup

import androidx.room.withTransaction
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.local.entity.FavouriteEntity
import com.opentune.app.data.local.entity.PlaylistEntity
import com.opentune.app.data.local.entity.PlaylistSongEntity
import com.opentune.app.data.local.entity.SongEntity
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.data.repository.LibraryStore
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.UserPlaylist
import javax.inject.Inject

/** Takes the library out of the database as a [LibraryFile], and puts one in. */
internal class LibraryTransfer @Inject constructor(private val store: LibraryStore) {

    private val database = store.database
    private val songs = database.librarySongDao()
    private val identity = database.songIdentityDao()
    private val favourites = database.favouriteDao()
    private val playlists = database.playlistDao()

    /** All of it as it was at one moment. */
    suspend fun export(): LibraryFile = database.withTransaction {
        val refs = songs.keptRefs().groupBy({ it.songId }, { FileRef(it.providerId, it.externalId) })
        val places = playlists.allPlaces().groupBy { it.playlistId }
        LibraryFile(
            owner = database.syncDao().state()?.owner,
            songs = songs.kept().map {
                FileSong(it.songId, it.title, it.artist, it.album, it.artworkUrl, it.durationMs, it.isrc, refs[it.songId].orEmpty())
            },
            favourites = favourites.all().map { FileEntry(it.songId, it.addedAt) },
            playlists = playlists.all().map { playlist ->
                FilePlaylist(
                    id = playlist.playlistId,
                    name = playlist.name,
                    createdAt = playlist.createdAt,
                    updatedAt = playlist.updatedAt,
                    songs = places[playlist.playlistId].orEmpty().map { FileEntry(it.songId, it.addedAt) },
                )
            },
        )
    }

    /**
     * Adds what [file] holds to the library, all of it or (on a failure) nothing. What is already
     * here stays as it is, so importing a file again changes nothing. A song without a usable ref
     * or title is left out, because it could never be played.
     */
    suspend fun import(file: LibraryFile): AppResult<Unit> = store.change {
        val ids = HashMap<String, String>()
        file.songs.forEach { song -> importSong(song)?.let { ids[song.id] = it } }
        file.favourites.forEach { entry ->
            ids[entry.song]?.let { favourites.insert(FavouriteEntity(it, entry.addedAt)) }
        }
        file.playlists.forEach { importPlaylist(it, ids) }
    }

    /**
     * The id the song has here, or null if it is left out. It keeps the id it had, unless one of
     * its refs already belongs to another song here: then it is that song.
     */
    private suspend fun importSong(song: FileSong): String? {
        val refs = song.refs.mapNotNull { it.valid() }
        if (song.id.isBlank() || song.title.isBlank() || refs.isEmpty()) return null
        val id = refs.firstNotNullOfOrNull { identity.findSongId(it.providerId.value, it.externalId) } ?: song.id
        refs.forEach { identity.insert(SongIdentityEntity(id, it.providerId.value, it.externalId)) }
        if (songs.find(id) == null) {
            songs.save(
                SongEntity(
                    songId = id,
                    title = song.title,
                    artist = song.artist.orNull(),
                    album = song.album.orNull(),
                    artworkUrl = song.artwork.orNull(),
                    durationMs = song.durationMs?.takeIf { it > 0 },
                    isrc = song.isrc.orNull(),
                    updatedAt = store.now(),
                ),
            )
        }
        return id
    }

    private suspend fun importPlaylist(playlist: FilePlaylist, ids: Map<String, String>) {
        val name = UserPlaylist.validName(playlist.name) ?: return
        if (playlist.id.isBlank()) return
        val added = playlists.insert(PlaylistEntity(playlist.id, name, playlist.createdAt, playlist.updatedAt)) != -1L
        if (!added) return
        playlists.insert(
            playlist.songs
                .mapNotNull { entry -> ids[entry.song]?.let { it to entry.addedAt } }
                .distinctBy { (id, _) -> id }
                .mapIndexed { position, (id, addedAt) -> PlaylistSongEntity(playlist.id, id, position, addedAt) },
        )
    }

    private fun FileRef.valid(): ProviderRef? = try {
        ProviderRef(ProviderId(provider), id)
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun String?.orNull(): String? = this?.takeIf { it.isNotBlank() }
}
