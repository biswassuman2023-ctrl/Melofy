package com.opentune.app.provider.opensubsonic

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.map
import com.opentune.app.domain.model.AlbumOrder
import com.opentune.app.domain.model.Artwork
import com.opentune.app.domain.model.OWN_SERVER
import com.opentune.app.domain.model.ServerAlbum
import com.opentune.app.domain.model.ServerArtist
import com.opentune.app.domain.model.ServerArtistPage
import com.opentune.app.domain.model.ServerFolder
import com.opentune.app.provider.api.CatalogSong
import com.opentune.app.provider.api.LibraryBrowseCapability
import javax.inject.Inject
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Looks through the server by its tags, as OpenSubsonic offers it (`getAlbumList2`, `getArtists`,
 * and a search for nothing, which the protocol says gives every song). Ids name the server, so a
 * page left open is never asked of another one.
 */
internal class SubsonicLibrary @Inject constructor(
    private val accounts: ServerAccounts,
    private val client: SubsonicClient,
) : LibraryBrowseCapability {

    override suspend fun folders(): AppResult<List<ServerFolder>> = ask("getMusicFolders") { _, answer ->
        answer.musicFolders?.musicFolder.orEmpty().mapNotNull { folder ->
            val id = folder.id.firstText() ?: return@mapNotNull null
            ServerFolder(id, folder.name.known() ?: id)
        }
    }

    override suspend fun albums(folder: String?, order: AlbumOrder, offset: Int, count: Int): AppResult<List<ServerAlbum>> {
        val type = when (order) {
            AlbumOrder.NAME -> "alphabeticalByName"
            AlbumOrder.ARTIST -> "alphabeticalByArtist"
            AlbumOrder.NEWEST -> "newest"
        }
        return ask("getAlbumList2", "type" to type, "size" to "$count", "offset" to "$offset", *inFolder(folder)) { account, answer ->
            answer.albumList2?.album.orEmpty().mapNotNull { it.toAlbum(account) }
        }
    }

    override suspend fun artists(folder: String?): AppResult<List<ServerArtist>> = ask("getArtists", *inFolder(folder)) { account, answer ->
        answer.artists?.index.orEmpty().flatMap { it.artist }.mapNotNull { it.toArtist(account) }
    }

    override suspend fun songs(folder: String?, offset: Int, count: Int): AppResult<List<CatalogSong>> =
        ask("search3", "query" to "", "songCount" to "$count", "songOffset" to "$offset", "artistCount" to "0", "albumCount" to "0", *inFolder(folder)) { account, answer ->
            answer.found?.song.orEmpty().mapNotNull { it.toCatalogSong(OWN_SERVER, account) }
        }

    override suspend fun artist(id: String): AppResult<ServerArtistPage> = one(id, "getArtist") { account, answer ->
        val artist = answer.artist ?: return@one null
        ServerArtistPage(artist.toArtist(account) ?: return@one null, artist.album.mapNotNull { it.toAlbum(account) })
    }

    override suspend fun album(id: String): AppResult<Pair<ServerAlbum, List<CatalogSong>>> = one(id, "getAlbum") { account, answer ->
        val album = answer.album ?: return@one null
        (album.toAlbum(account) ?: return@one null) to album.song.mapNotNull { it.toCatalogSong(OWN_SERVER, account) }
    }

    private suspend fun <T> ask(method: String, vararg asking: Pair<String, String>, read: (ServerAccount, SubsonicAnswer) -> T): AppResult<T> {
        val account = accounts.current() ?: return AppResult.Failure(AppError.NotFound)
        return client.ask(account, method, *asking).map { read(account, it) }
    }

    /** One thing by its [id], if it is of the server that is connected now. */
    private suspend fun <T : Any> one(id: String, method: String, read: (ServerAccount, SubsonicAnswer) -> T?): AppResult<T> {
        val account = accounts.current()
        if (account == null || id.substringBefore('/') != account.key) return AppResult.Failure(AppError.NotFound)
        return when (val answer = client.ask(account, method, "id" to id.substringAfter('/'))) {
            is AppResult.Failure -> answer
            is AppResult.Success -> read(account, answer.value)?.let { AppResult.Success(it) } ?: AppResult.Failure(AppError.NotFound)
        }
    }

    private fun inFolder(folder: String?) = folder?.let { arrayOf("musicFolderId" to it) } ?: emptyArray()
}

@Serializable
internal class SubsonicFolders(val musicFolder: List<SubsonicFolder> = emptyList())

@Serializable
internal class SubsonicFolder(
    /** A number from some servers, text from others. */
    val id: JsonElement? = null,
    val name: String? = null,
)

@Serializable
internal class SubsonicAlbums(val album: List<SubsonicAlbum> = emptyList())

@Serializable
internal class SubsonicAlbum(
    val id: String? = null,
    val name: String? = null,
    val artist: String? = null,
    val coverArt: String? = null,
    val year: Int? = null,
    val songCount: Int? = null,
    val song: List<SubsonicSong> = emptyList(),
)

@Serializable
internal class SubsonicIndexes(val index: List<SubsonicIndex> = emptyList())

@Serializable
internal class SubsonicIndex(val artist: List<SubsonicFullArtist> = emptyList())

@Serializable
internal class SubsonicFullArtist(
    val id: String? = null,
    val name: String? = null,
    val coverArt: String? = null,
    val albumCount: Int? = null,
    val album: List<SubsonicAlbum> = emptyList(),
)

private fun SubsonicAlbum.toAlbum(account: ServerAccount): ServerAlbum? = ServerAlbum(
    id = "${account.key}/${id.known() ?: return null}",
    title = name.known(),
    artist = artist.known(),
    year = year?.takeIf { it > 0 },
    songCount = songCount?.takeIf { it > 0 },
    artwork = coverArt.cover(account),
)

private fun SubsonicFullArtist.toArtist(account: ServerAccount): ServerArtist? =
    ServerArtist("${account.key}/${id.known() ?: return null}", name.known(), albumCount?.takeIf { it > 0 }, coverArt.cover(account))

private fun String?.known(): String? = this?.takeIf { it.isNotBlank() }

private fun String?.cover(account: ServerAccount): Artwork? = known()?.let { Artwork(ServerCover(account.key, it).toUrl()) }
