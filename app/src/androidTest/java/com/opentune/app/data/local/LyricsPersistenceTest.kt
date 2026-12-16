package com.opentune.app.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.entity.LyricsEntity
import com.opentune.app.data.local.entity.LyricsOffsetEntity
import com.opentune.app.data.lyrics.LyricsParser
import com.opentune.app.data.lyrics.TtmlSamples
import com.opentune.app.provider.api.LyricsFormat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Saved words in the real Room, and TTML through Android's own XML parser. */
@RunWith(AndroidJUnit4::class)
class LyricsPersistenceTest {

    private lateinit var database: OpenTuneDatabase
    private val dao get() = database.lyricsDao()

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), OpenTuneDatabase::class.java).build()
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun anAnswerReplacesTheSameSourcesOldOne() = runTest {
        dao.save(row("a", "unison", at = 1), KEEP)
        dao.save(row("a", "lrclib", at = 1), KEEP)
        dao.save(row("a", "unison", at = 2).copy(text = "new"), KEEP)
        assertEquals(mapOf("unison" to "new", "lrclib" to "words"), dao.forSong("a").associate { it.providerId to it.text })
        assertEquals("two sources, one song", 1, dao.songsWithWords().first())
    }

    @Test
    fun onlyTheSongsAskedAboutLastAreKept() = runTest {
        dao.save(row("old", "unison", at = 1), KEEP)
        dao.save(row("old", "lrclib", at = 2), KEEP)
        dao.save(row("b", "unison", at = 3), KEEP)
        dao.save(row("c", "unison", at = 4), KEEP)
        dao.save(row("d", "unison", at = 5), KEEP)
        assertEquals(emptyList<LyricsEntity>(), dao.forSong("old"))
        assertEquals(KEEP, dao.songsWithWords().first())
    }

    @Test
    fun aSongWithoutWordsIsNotCounted() = runTest {
        dao.save(LyricsEntity("a", "unison", "NONE", fetchedAt = 1), KEEP)
        assertEquals(0, dao.songsWithWords().first())
        assertEquals(1, dao.forSong("a").size)
    }

    @Test
    fun timingBelongsToOneSourceAndClearingForgetsItAll() = runTest {
        dao.save(row("a", "unison", at = 1), KEEP)
        dao.saveOffset(LyricsOffsetEntity("a", "unison", 300))
        dao.saveOffset(LyricsOffsetEntity("a", "unison", -200))
        assertEquals(-200L, dao.offset("a", "unison").first())
        assertNull(dao.offset("a", "lrclib").first())
        dao.clear()
        assertNull(dao.offset("a", "unison").first())
        assertEquals(emptyList<LyricsEntity>(), dao.forSong("a"))
    }

    @Test
    fun androidsXmlParserReadsTtmlAsTheDesktopsDoes() {
        TtmlSamples.checkDuet(requireNotNull(LyricsParser.parse(LyricsFormat.TTML, TtmlSamples.DUET)))
        val lines = requireNotNull(LyricsParser.parse(LyricsFormat.TTML, TtmlSamples.LINES))
        assertEquals(listOf("one & one", "two"), lines.lines.map { it.text })
        assertNull(LyricsParser.parse(LyricsFormat.TTML, "<tt><body><p>never closed"))
    }

    private fun row(song: String, source: String, at: Long) = LyricsEntity(song, source, "WORDS", "LRC", "words", fetchedAt = at)

    private companion object {
        const val KEEP = 3
    }
}
