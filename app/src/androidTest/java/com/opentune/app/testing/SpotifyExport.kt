package com.opentune.app.testing

import android.net.Uri
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.AlbumCredit
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.Artwork
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SearchType
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.CatalogSearchPage
import com.opentune.app.provider.api.CatalogSong
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/** Files in the shape Spotify sends, with made-up songs. */
object SpotifyExport {

    fun track(title: String, artist: String = "Idris", album: String = "Rooms") =
        """{"track":{"trackName":"$title","artistName":"$artist","albumName":"$album"},"episode":null,"localTrack":null}"""

    const val EPISODE = """{"track":null,"episode":{"episodeName":"Tides, part 1","showName":"Harbour Talk"}}"""
    const val LOCAL = """{"track":null,"localTrack":{"uri":"spotify:local:Mere:Home+Tapes:Kitchen+Song:215"}}"""

    fun playlist(name: String, items: List<String>) = """{"name":"$name","lastModifiedDate":"2026-01-02","items":[${items.joinToString(",")}]}"""

    fun json(vararg playlists: String) = """{"playlists":[${playlists.joinToString(",")}]}"""

    /** The address of a new file in [folder]. */
    fun save(folder: File, name: String, text: String): String = address(File(folder, name).apply { writeText(text) })

    fun zip(folder: File, vararg files: Pair<String, String>): String {
        val file = File(folder, "my_spotify_data.zip")
        ZipOutputStream(file.outputStream()).use { zip ->
            files.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry("Spotify Account Data/$name"))
                zip.write(text.encodeToByteArray())
                zip.closeEntry()
            }
        }
        return address(file)
    }

    fun address(file: File): String = Uri.fromFile(file).toString()
}

/** A source with the songs a test gives it. It contacts nothing. */
class ShelfOfSongs : CatalogProvider {
    override val id = ProviderId("youtube")
    override val displayName = "YouTube Music"

    @Volatile var songs: List<CatalogSong> = emptyList()
    @Volatile var trouble: AppError? = null

    /** How long each answer takes. */
    @Volatile var wait = 0L
    val asked = CopyOnWriteArrayList<String>()

    override suspend fun checkHealth(): ProviderHealth = ProviderHealth.Available

    /** Songs whose bare title the words begin with. */
    override suspend fun search(query: String, types: Set<SearchType>, limit: Int): AppResult<CatalogSearchPage> {
        asked += query
        if (wait > 0) delay(wait)
        trouble?.let { return AppResult.Failure(it) }
        return AppResult.Success(CatalogSearchPage(songs = songs.filter { query.startsWith(it.title.substringBefore(" (")) }.take(limit)))
    }

    companion object {
        fun song(title: String, artist: String = "Idris", album: String = "Rooms", seconds: Int = 200, cover: String? = null, id: String = "$title-$seconds", explicit: Boolean = false) =
            CatalogSong(ProviderRef(ProviderId("youtube"), id), title, listOf(ArtistCredit(artist)), AlbumCredit(album), seconds.seconds, cover?.let(::Artwork), explicit = explicit)
    }
}
