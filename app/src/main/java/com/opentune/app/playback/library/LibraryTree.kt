package com.opentune.app.playback.library

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.opentune.app.R
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.getOrNull
import com.opentune.app.domain.model.DownloadState
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.artistLine
import com.opentune.app.domain.repository.DownloadsRepository
import com.opentune.app.domain.repository.FavouritesRepository
import com.opentune.app.domain.repository.PlayHistoryRepository
import com.opentune.app.domain.repository.UserPlaylistRepository
import com.opentune.app.playback.player.toMediaItem
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

/** Songs to put in the queue, and which one starts. */
data class PlayFrom(val songs: List<Song>, val start: Int)

/**
 * The saved library as a car's screen browses it (Phase 7, CLAUDE.md §3.9): favourites, playlists,
 * recently played and downloads. It reads only what is saved on the phone and asks no music source.
 *
 * What a car gets has ids only ([ROOT], a list's id, or `<list>/<song>`), never a song's address, and
 * what it asks to play is looked up here again. So nothing from outside is ever played as it came.
 */
class LibraryTree @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val favourites: FavouritesRepository,
    private val playlists: UserPlaylistRepository,
    private val history: PlayHistoryRepository,
    private val downloads: DownloadsRepository,
) {
    val root: MediaItem = folder(ROOT, context.getString(R.string.app_name))

    /** What is in [parent], or null when there is no such list. */
    suspend fun children(parent: String): List<MediaItem>? = when (parent) {
        ROOT -> listOfNotNull(
            part(FAVOURITES, R.string.library_favourites, R.drawable.ic_star_filled),
            part(PLAYLISTS, R.string.library_playlists, R.drawable.ic_queue),
            part(RECENT, R.string.library_recently_played, R.drawable.ic_history),
            part(DOWNLOADS, R.string.downloads_title, R.drawable.ic_downloaded).takeIf { songs(DOWNLOADS)?.isNotEmpty() == true },
        )
        PLAYLISTS -> playlists.playlists().read()?.map { folder(PLAYLIST + it.id.value, it.name) }
        else -> songs(parent)?.take(SHOWN)?.map { it.toBrowseItem(parent) }
    }

    suspend fun item(id: String): MediaItem? {
        if (id == ROOT) return root
        children(ROOT)?.firstOrNull { it.mediaId == id }?.let { return it }
        children(PLAYLISTS)?.firstOrNull { it.mediaId == id }?.let { return it }
        val (list, songId) = id.split() ?: return null
        return songs(list)?.firstOrNull { it.id.value == songId }?.toBrowseItem(list)
    }

    /** The list a chosen song was in, from that song on; or a whole chosen list. Null when it is gone. */
    suspend fun play(id: String): PlayFrom? {
        songs(id)?.takeIf { it.isNotEmpty() }?.let { return PlayFrom(it, 0) }
        val (list, songId) = id.split() ?: return null
        val songs = if (list == FOUND) everything() else songs(list).orEmpty()
        val start = songs.indexOfFirst { it.id.value == songId }
        if (start < 0) return null
        return if (list == FOUND) PlayFrom(listOf(songs[start]), 0) else PlayFrom(songs, start)
    }

    /**
     * What somebody asked for by voice. Nothing in particular is the favourites, or else what was
     * played last. Otherwise a playlist of that name, or else the saved songs it names.
     */
    suspend fun playSpoken(words: String): PlayFrom? {
        val asked = words.asWords()
        val songs = when {
            asked.isEmpty() -> songs(FAVOURITES)?.ifEmpty { null } ?: songs(RECENT)
            asked == context.getString(R.string.library_favourites).asWords() -> songs(FAVOURITES)
            else -> playlists.playlists().read()?.firstOrNull { it.name.asWords() == asked && it.songCount > 0 }
                ?.let { songs(PLAYLIST + it.id.value) } ?: find(words)
        }
        return songs?.takeIf { it.isNotEmpty() }?.let { PlayFrom(it, 0) }
    }

    suspend fun search(words: String): List<MediaItem> = find(words).take(SHOWN).map { it.toBrowseItem(FOUND) }

    /** A list whose songs have changed, for a car that is showing it. */
    val changes: Flow<String> = merge(
        favourites.favourites().drop(1).map { FAVOURITES },
        playlists.playlists().drop(1).map { PLAYLISTS },
        history.recentlyPlayed(RECENT_SONGS).drop(1).map { RECENT },
        downloads.downloads().drop(1).map { DOWNLOADS },
    )

    private suspend fun songs(list: String): List<Song>? = when {
        list == FAVOURITES -> favourites.favourites().read()?.map { it.song }
        list == RECENT -> history.recentlyPlayed(RECENT_SONGS).read()?.map { it.song }
        list == DOWNLOADS -> downloads.downloads().read()?.filter { it.state == DownloadState.DONE }?.map { it.song }
        list.startsWith(PLAYLIST) && '/' !in list.removePrefix(PLAYLIST) ->
            list.removePrefix(PLAYLIST).takeIf { it.isNotBlank() }?.let { playlists.playlist(PlaylistId(it)).read()?.songs }
        else -> null
    }

    /** Saved songs with every one of the [words] in their title, artist or album; the best named first. */
    private suspend fun find(words: String): List<Song> {
        val wanted = words.asWords().split(' ').filter { it.isNotEmpty() }
        if (wanted.isEmpty()) return emptyList()
        return everything()
            .filter { song ->
                val names = listOfNotNull(song.title, song.artistLine, song.album?.title).joinToString(" ").asWords()
                wanted.all { it in names }
            }
            .sortedByDescending { song -> wanted.count { it in song.title.asWords() } }
    }

    private suspend fun everything(): List<Song> {
        val lists = listOf(FAVOURITES, RECENT, DOWNLOADS) + playlists.playlists().read().orEmpty().map { PLAYLIST + it.id.value }
        return lists.flatMap { songs(it).orEmpty() }.distinctBy { it.id }
    }

    private fun part(id: String, @StringRes name: Int, @DrawableRes icon: Int) =
        folder(id, context.getString(name), "android.resource://${context.packageName}/$icon")

    private fun folder(id: String, name: String, icon: String? = null) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(name)
                .setArtworkUri(icon?.toUri())
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(if (id.startsWith(PLAYLIST)) MediaMetadata.MEDIA_TYPE_PLAYLIST else MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build(),
        )
        .build()

    /** Only the song's name and a web address of its cover; never its own address. */
    private fun Song.toBrowseItem(list: String): MediaItem {
        val shown = toMediaItem().mediaMetadata.buildUpon()
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setArtworkUri(artwork?.url?.takeIf { it.startsWith("https://") }?.toUri())
            .build()
        return MediaItem.Builder().setMediaId("$list/${id.value}").setMediaMetadata(shown).build()
    }

    /** A song's id as its list and itself. */
    private fun String.split(): Pair<String, String>? {
        val slash = lastIndexOf('/').takeIf { it > 0 && it < lastIndex } ?: return null
        return substring(0, slash) to substring(slash + 1)
    }

    private suspend fun <T> Flow<AppResult<T>>.read(): T? = first().getOrNull()

    private fun String.asWords() = lowercase().replace(NOT_WORDS, " ").trim()

    companion object {
        const val ROOT = "melofy"
        const val FAVOURITES = "favourites"
        const val PLAYLISTS = "playlists"
        const val PLAYLIST = "playlist/"
        const val RECENT = "recent"
        const val DOWNLOADS = "downloads"

        /** Where a song found by searching is listed; it plays alone. */
        const val FOUND = "found"

        /** A longer list is shown up to here, so it fits in one message to the car; all of it plays. */
        private const val SHOWN = 300
        private const val RECENT_SONGS = 100
        private val NOT_WORDS = Regex("[^\\p{L}\\p{M}\\p{N}]+")
    }
}
