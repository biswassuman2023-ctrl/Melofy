package com.opentune.app.data.library

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.data.backup.LibraryTransfer
import com.opentune.app.data.local.entity.FavouriteEntity
import com.opentune.app.data.local.entity.SongEntity
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.Artwork
import com.opentune.app.domain.model.FavouritesSort
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.controller.ConnectionStatus
import com.opentune.app.playback.controller.MediaPlaybackController
import com.opentune.app.playback.controller.PlaybackStateReader
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.QueueRig
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.ui.feature.library.sortedFor
import com.opentune.app.ui.feature.queue.queueOf
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.util.Locale
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes
import kotlin.time.measureTime
import kotlin.time.measureTimedValue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * How long a large library and a long queue take; the numbers go to the log, tag `MelofyMeasure`.
 * Skipped unless run by hand with `-e melofyMeasure true`: an emulator's speed is no test.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class LibraryPerformanceTest {

    @get:Rule
    val hilt = HiltAndroidRule(this)

    @Inject lateinit var controller: MediaPlaybackController
    @Inject lateinit var provider: ScriptedPlaybackProvider
    @Inject lateinit var upstream: FakeHttpUpstream

    private val device = InstrumentationRegistry.getInstrumentation()

    @Before
    fun setUp() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("melofyMeasure") == "true")
        hilt.inject()
    }

    @Test
    fun fiveThousandFavourites() = runBlocking {
        val db = LibraryTestDatabase(device.targetContext)
        repeat(FAVOURITES) { i ->
            db.database.songIdentityDao().insert(SongIdentityEntity("s$i", "test", "ref-$i"))
            db.database.librarySongDao().save(SongEntity("s$i", "Song ${(i * 7919) % FAVOURITES}", "Artist ${i % 300}", null, null, 200_000, null, 1))
            db.database.favouriteDao().insert(FavouriteEntity("s$i", i.toLong()))
        }
        repeat(ROUNDS) {
            val (list, read) = measureTimedValue { db.favourites.favourites().first().ok() }
            assertEquals(FAVOURITES + it, list.size)
            say("favourites read: $read")
            FavouritesSort.entries.forEach { sort -> say("sorted by $sort: ${measureTime { list.sortedFor(sort, Locale.ENGLISH) }}") }
            val (file, export) = measureTimedValue { LibraryTransfer(db.store).export() }
            val (text, encode) = measureTimedValue { Json.encodeToString(file) }
            say("backup: taken out in $export, written as text in $encode, ${text.length / 1024} KB")
            say("one star: ${measureTime { db.favourites.add(db.song("new$it")).ok() }}")
        }
        db.database.close()
    }

    @Test
    fun aThousandSongQueue() {
        val rig = QueueRig(controller, provider, upstream).also { it.start() }
        try {
            val first = rig.song("first", toneMs = 60_000)
            val others = List(QUEUE - 1) { i ->
                Song(
                    SongId("q$i"), "Song $i", listOf(ArtistCredit("Artist ${i % 50}")), null, 4.minutes,
                    Artwork("https://art.test/$i"), setOf(ProviderRef(ProviderId("test"), "q$i")),
                )
            }
            say("play $QUEUE songs: ${measureTime { rig.ok { play(listOf(first) + others, 0) } }}")
            rig.awaitPlaying("first")
            assertEquals(QUEUE, rig.state.queue.size)
            val raw = rig.rawController()
            device.runOnMainSync {
                repeat(WARM) { PlaybackStateReader().read(raw, ConnectionStatus.CONNECTED, null) }
                val rebuild = List(SAMPLES) { measureTime { PlaybackStateReader().read(raw, ConnectionStatus.CONNECTED, null) } }.sorted()
                val reader = PlaybackStateReader().also { it.read(raw, ConnectionStatus.CONNECTED, null) }
                val reuse = List(SAMPLES) { measureTime { reader.read(raw, ConnectionStatus.CONNECTED, null) } }.sorted()
                val states = List(SAMPLES) { reader.read(raw, ConnectionStatus.CONNECTED, null) }
                val compare = states.zipWithNext().map { (a, b) -> measureTime { a == b } }.sorted()
                val sheet = states.map { state -> measureTime { queueOf(state) } }.sorted()
                say("state rebuilt on the main thread: median ${rebuild[SAMPLES / 2]}, slowest ${rebuild.last()}")
                say("state with the songs reused: median ${reuse[SAMPLES / 2]}, slowest ${reuse.last()}")
                say("two states compared: median ${compare[compare.size / 2]}; the queue sheet's own copy: median ${sheet[SAMPLES / 2]}")
            }
        } finally {
            rig.stop()
        }
    }

    private fun say(what: String) {
        Log.i("MelofyMeasure", what)
    }

    private companion object {
        const val FAVOURITES = 5_000
        const val QUEUE = 1_000
        const val ROUNDS = 3
        const val WARM = 20
        const val SAMPLES = 40
    }
}
