package com.opentune.app.playback.player

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.playback.testing.ServiceTestHarness.context
import com.opentune.app.playback.testing.ServiceTestHarness.onMain
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 3H: [ShuffleOrderKeeper] on a local ExoPlayer (no service, no controllers, never prepared, so
 * no audio and no network), driven by 200 queue operations chosen with a fixed seed. After each
 * operation (and once the main thread is idle, so the keeper's posted fixes have run) the shuffled
 * order must hold every song once, keep the current song first, and keep the songs that stayed in
 * their previous relative order (D-3F-4). Rules out the keeper itself, without cross-process timing.
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class ShuffleKeeperStressTest {

    private lateinit var player: ExoPlayer
    private lateinit var keeper: ShuffleOrderKeeper
    private val ops = Random(SEED)
    private var nextId = 0

    @Before
    fun setUp() = onMain {
        player = ExoPlayer.Builder(context).build()
        keeper = ShuffleOrderKeeper(player, Random(SEED + 1))
        player.addListener(keeper)
        player.setMediaItems((0 until 8).map { item() }, 3, 0)
        player.shuffleModeEnabled = true
    }

    @After
    fun tearDown() = onMain {
        keeper.release()
        player.release()
    }

    @Test
    fun twoHundredSeededQueueOperationsKeepTheShuffleRules() {
        idle()
        assertState("start", previous = null)
        repeat(OPERATIONS) { step ->
            val before = shuffledIds()
            val (name, kept) = onMain { operate() }
            idle()
            assertState("op $step ($name)", previous = before.filter { it in kept })
        }
    }

    /** Runs one seeded operation; returns its name and the ids whose relative order must be kept. */
    private fun operate(): Pair<String, Set<String>> {
        val size = player.mediaItemCount
        val current = player.currentMediaItemIndex
        val ids = ids()
        val others = (0 until size).filter { it != current }
        return when (if (size <= 3) 0 else ops.nextInt(6)) {
            0 -> "add at end".also { player.addMediaItems(List(ops.nextInt(1, 3)) { item() }) } to ids.toSet()
            1 -> "play next".also { player.addMediaItems(current + 1, List(ops.nextInt(1, 3)) { item() }) } to ids.toSet()
            2 -> {
                val index = others.random(ops)
                "remove ${ids[index]}".also { player.removeMediaItem(index) } to (ids.toSet() - ids[index])
            }
            3 -> "remove current ${ids[current]}".also { player.removeMediaItem(current) } to emptySet()
            4 -> {
                val from = ops.nextInt(size)
                val to = ops.nextInt(size)
                "move $from to $to".also { player.moveMediaItem(from, to) } to ids.toSet()
            }
            else -> {
                player.shuffleModeEnabled = false
                player.shuffleModeEnabled = true
                "shuffle off and on" to emptySet()
            }
        }
    }

    private fun assertState(what: String, previous: List<String>?) {
        val (ids, order, current) = onMain { Triple(ids(), player.shuffledPlayingOrder().toList(), player.currentMediaItemIndex) }
        val detail = "$what: queue=$ids current=${ids.getOrNull(current)} shuffled=${order.map { ids[it] }}"
        assertEquals("not a permutation; $detail", ids.indices.toSet(), order.toSet())
        assertEquals("duplicates; $detail", ids.size, order.size)
        assertEquals("current not first; $detail", current, order.first())
        previous?.let { expected ->
            val now = order.map { ids[it] }.filter { it in expected }
            assertTrue("relative order changed: was $expected; $detail", now == expected)
        }
    }

    private fun shuffledIds(): List<String> = onMain { player.shuffledPlayingOrder().map { player.getMediaItemAt(it).mediaId } }

    private fun ids(): List<String> = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }

    private fun item(): MediaItem {
        val id = "s${nextId++}"
        return MediaItem.Builder().setMediaId(id).setUri("opentune://song/$id").build()
    }

    /** Waits until the main thread has run every posted fix (the keeper's work is posted). */
    private fun idle() = InstrumentationRegistry.getInstrumentation().waitForIdleSync()

    private companion object {
        const val SEED = 3_800L
        const val OPERATIONS = 200
    }
}
