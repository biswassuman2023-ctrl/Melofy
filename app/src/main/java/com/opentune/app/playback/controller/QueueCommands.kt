package com.opentune.app.playback.controller

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId

/** One change to apply to Media3's playlist, in order. Indices follow Media3's meaning. */
sealed interface QueueOp {
    /** `setMediaItems(songs, startIndex, 0)`. */
    data class Replace(val songs: List<Song>, val startIndex: Int) : QueueOp

    /** `addMediaItems(index, songs)`. */
    data class Insert(val index: Int, val songs: List<Song>) : QueueOp

    /** `moveMediaItem(from, to)`: [to] is the item's index after the move. */
    data class Move(val from: Int, val to: Int) : QueueOp

    /** `seekToDefaultPosition(index)`. */
    data class SeekTo(val index: Int) : QueueOp
}

/** The ops for one command, and whether playback should start afterwards. */
data class QueuePlan(val ops: List<QueueOp>, val startPlayback: Boolean)

/**
 * Turns queue commands into Media3 playlist ops, keeping song ids unique (D-3F-1) and the
 * default behaviour of D-3F-6. Pure: [queue] is the playlist's song ids in order, [current]
 * the current index (null when empty). Never touches Media3 itself.
 */
object QueueCommands {

    /** Replace the queue with [songs] (first copy of each id kept) and play from [startIndex]. */
    fun play(songs: List<Song>, startIndex: Int): AppResult<QueuePlan> {
        if (songs.isEmpty()) return invalid("Nothing to play")
        checkIndex(startIndex, songs.size)?.let { return it }
        val unique = songs.distinctBy { it.id }
        val start = unique.indexOfFirst { it.id == songs[startIndex].id }
        return AppResult.Success(QueuePlan(listOf(QueueOp.Replace(unique, start)), startPlayback = true))
    }

    /** Play [song] now: jump to it if queued, else insert it after the current song and jump. */
    fun playNow(queue: List<SongId>, current: Int?, song: Song): AppResult<QueuePlan> {
        val existing = queue.indexOf(song.id)
        if (existing >= 0) return AppResult.Success(QueuePlan(listOf(QueueOp.SeekTo(existing)), startPlayback = true))
        val at = if (queue.isEmpty()) 0 else currentOrFirst(queue, current) + 1
        return AppResult.Success(QueuePlan(listOf(QueueOp.Insert(at, listOf(song)), QueueOp.SeekTo(at)), startPlayback = true))
    }

    /**
     * Put [songs] right after the current song, in order. A song already queued is moved there;
     * the current song itself stays where it is. An empty queue just gets the songs, not playing.
     */
    fun playNext(queue: List<SongId>, current: Int?, songs: List<Song>): AppResult<QueuePlan> {
        val unique = songs.distinctBy { it.id }
        if (queue.isEmpty()) return fillEmpty(unique)
        val list = queue.toMutableList()
        var cur = currentOrFirst(queue, current)
        var at = cur + 1
        val ops = mutableListOf<QueueOp>()
        for (song in unique) {
            if (song.id == list[cur]) continue
            val existing = list.indexOf(song.id)
            if (existing >= 0) {
                list.removeAt(existing)
                if (existing < cur) cur--
                if (existing < at) at--
                list.add(at, song.id)
                if (existing != at) ops += QueueOp.Move(existing, at)
            } else {
                list.add(at, song.id)
                ops += QueueOp.Insert(at, listOf(song))
            }
            at++
        }
        return AppResult.Success(QueuePlan(mergeInserts(ops), startPlayback = false))
    }

    /**
     * Append [songs]. A song already queued is moved to the end (the current song stays put).
     * An empty queue just gets the songs, prepared but not playing.
     */
    fun addToQueue(queue: List<SongId>, current: Int?, songs: List<Song>): AppResult<QueuePlan> {
        val unique = songs.distinctBy { it.id }
        if (queue.isEmpty()) return fillEmpty(unique)
        val list = queue.toMutableList()
        val currentId = list[currentOrFirst(queue, current)]
        val ops = mutableListOf<QueueOp>()
        for (song in unique) {
            if (song.id == currentId) continue
            val existing = list.indexOf(song.id)
            if (existing >= 0) {
                list.removeAt(existing)
                list.add(song.id)
                if (existing != list.lastIndex) ops += QueueOp.Move(existing, list.lastIndex)
            } else {
                list.add(song.id)
                ops += QueueOp.Insert(list.lastIndex, listOf(song))
            }
        }
        return AppResult.Success(QueuePlan(mergeInserts(ops), startPlayback = false))
    }

    /** Null when [index] is a valid queue index, else the failure to return. */
    fun checkIndex(index: Int, size: Int): AppResult.Failure? =
        if (index in 0 until size) null else invalid("Queue index $index is outside 0 until $size")

    private fun fillEmpty(songs: List<Song>): AppResult<QueuePlan> = AppResult.Success(
        QueuePlan(if (songs.isEmpty()) emptyList() else listOf(QueueOp.Insert(0, songs)), startPlayback = false),
    )

    private fun currentOrFirst(queue: List<SongId>, current: Int?): Int =
        current?.takeIf { it in queue.indices } ?: 0

    /** Joins inserts that continue right where the previous one ended into one Media3 call. */
    private fun mergeInserts(ops: List<QueueOp>): List<QueueOp> = ops.fold(mutableListOf()) { merged, op ->
        val last = merged.lastOrNull()
        if (op is QueueOp.Insert && last is QueueOp.Insert && op.index == last.index + last.songs.size) {
            merged[merged.lastIndex] = QueueOp.Insert(last.index, last.songs + op.songs)
        } else {
            merged += op
        }
        merged
    }

    private fun invalid(message: String) = AppResult.Failure(AppError.Unexpected(message))
}
