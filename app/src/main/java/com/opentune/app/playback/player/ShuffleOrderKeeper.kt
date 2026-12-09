package com.opentune.app.playback.player

import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import kotlin.random.Random

/**
 * Keeps the shuffle order of the service's player in line with D-3F-4:
 *
 * - shuffle switched on: the current song first, every other song in a fresh random order;
 * - the current song changed because the playlist changed (replaced, current song removed)
 *   while shuffled: that song is moved to the front, the others keep their shuffled order;
 * - songs moved or removed while shuffled keep the shuffled order of the rest;
 * - songs added while shuffled get random places **after** the current song.
 *
 * The order is tracked by media id, which is unique in the queue (D-3F-1), and rebuilt after
 * every playlist change. Media3 alone would not do this (measured): it keeps the shuffle order's
 * indices when items move, which reshuffles the songs themselves, and it puts added songs
 * anywhere, also among the songs already played in this pass. Switching shuffle off returns to
 * playlist order with the current song unchanged (Media3 never changes the current item for that).
 *
 * [restore] (3G) sets an exact saved order instead; it holds until the playlist's songs change or
 * shuffle is switched off, so the restore's own events can't reshuffle it.
 */
@OptIn(UnstableApi::class)
class ShuffleOrderKeeper(
    private val player: ExoPlayer,
    private val random: Random = Random.Default,
) : Player.Listener {

    private val handler = Handler(player.applicationLooper)

    /** The shuffled order (media ids) as last set or checked; empty while shuffle is off. */
    private var shuffledIds: List<String> = emptyList()
    private var currentChangedByPlaylist = false

    /** A restored order (media ids) that wins over reshuffling while the playlist holds exactly its songs. */
    private var restored: List<String>? = null

    /**
     * Uses [orderIds] (media ids in shuffled playing order) as the shuffle order. Call on the player
     * thread after the songs are set; applied now if the playlist holds exactly these songs.
     */
    fun restore(orderIds: List<String>) {
        restored = orderIds
        currentChangedByPlaylist = false
        applyRestored()
    }

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        handler.post {
            when {
                !shuffleModeEnabled -> {
                    shuffledIds = emptyList()
                    restored = null
                }
                applyRestored() -> Unit
                else -> reshuffle()
            }
        }
    }

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) handler.post { afterPlaylistChange() }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
            currentChangedByPlaylist = true
            handler.post { afterPlaylistChange() }
        }
    }

    fun release() = handler.removeCallbacksAndMessages(null)

    private fun reshuffle() {
        val size = player.mediaItemCount
        if (!player.shuffleModeEnabled || size == 0) return
        set(ShuffleOrders.currentFirst(size, player.currentMediaItemIndex, random))
    }

    /**
     * Applies [restored] if the playlist holds exactly its songs; returns whether it did. Kept while
     * the playlist is still empty (the songs are about to be set), dropped once it holds other songs.
     */
    private fun applyRestored(): Boolean {
        val saved = restored ?: return false
        val order = ShuffleOrders.restoredOrder(saved, mediaIds())
        if (order == null) {
            if (player.mediaItemCount > 0) restored = null
            return false
        }
        currentChangedByPlaylist = false
        if (!order.contentEquals(player.shuffledPlayingOrder())) set(order) else remember(order)
        return true
    }

    private fun afterPlaylistChange() {
        if (applyRestored()) return
        val currentFirst = currentChangedByPlaylist
        currentChangedByPlaylist = false
        val ids = mediaIds()
        if (!player.shuffleModeEnabled || ids.isEmpty()) {
            shuffledIds = emptyList()
            return
        }
        val current = player.currentMediaItemIndex
        if (current !in ids.indices) return
        val carried = ShuffleOrders.carryOver(shuffledIds, ids)
        val fixed = ShuffleOrders.afterPlaylistChange(carried.order, current, carried.added, currentFirst, random)
        if (fixed.contentEquals(player.shuffledPlayingOrder())) remember(fixed) else set(fixed)
    }

    private fun mediaIds(): List<String> = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }

    private fun remember(order: IntArray) {
        shuffledIds = order.map { player.getMediaItemAt(it).mediaId }
    }

    private fun set(order: IntArray) {
        remember(order)
        player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, random.nextLong()))
    }
}
