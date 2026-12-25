package com.opentune.app.data.search

import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.Song
import com.opentune.app.testing.InMemorySongIdentityRepository
import com.opentune.app.testing.SearchFixtures
import java.io.File
import java.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileSearchedSongsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val identity = InMemorySongIdentityRepository()
    private val file by lazy { File(folder.root, "search/songs.json") }

    /** As after Melofy was closed and opened again. */
    private fun opened() = FileSearchedSongs(SearchedSongsFile(file), identity, Clock.systemUTC(), Dispatchers.IO)

    private suspend fun song(id: String): Song {
        val ref = ProviderRef(ProviderId("test"), id)
        return SearchFixtures.song(id, "Title $id").copy(id = identity.songIdsFor(listOf(ref)).getValue(ref), refs = setOf(ref))
    }

    private suspend fun FileSearchedSongs.titles() = songs.first().map { it.title }

    @Test
    fun `songs stay, newest first and each once, also one without a cover`() = runBlocking {
        val songs = opened()
        listOf("a", "b", "a").forEach { songs.record(song(it)) }
        assertEquals(listOf("Title a", "Title b"), songs.titles())
        assertEquals(songs.songs.first().map { it.id }, opened().songs.first().map { it.id })
    }

    @Test
    fun `only the newest twenty are kept, and they can be taken out`() = runBlocking {
        val songs = opened()
        repeat(25) { songs.record(song("$it")) }
        assertEquals(20, songs.titles().size)
        songs.remove(song("24").id)
        assertEquals("Title 23", opened().titles().first())
        songs.clear()
        assertEquals(emptyList<String>(), opened().titles())
    }

    @Test
    fun `a damaged file is an empty list`() = runBlocking {
        file.parentFile!!.mkdirs()
        file.writeText("{not json")
        assertEquals(emptyList<String>(), opened().titles())
    }
}
