package com.opentune.app.playback.session

import androidx.media3.common.MediaItem
import com.opentune.app.domain.model.SongId

/** A queue change that names songs by id, so it can't hit another song when positions change (CLAUDE.md §3.3). */
sealed interface QueueEdit {
    /** An edit of songs that are already queued. */
    sealed interface Queued : QueueEdit

    /** Remove [songId]. */
    data class Remove(val songId: SongId) : Queued

    /** Move [songId] right after [after] in playlist order, or to the front when [after] is null. */
    data class Move(val songId: SongId, val after: SongId?) : Queued

    /** Play [songId]. */
    data class SkipTo(val songId: SongId) : Queued

    /** Add [items] (media id = song id) at [place]; songs already queued are moved or selected, never copied. */
    data class Add(val place: AddPlace, val items: List<MediaItem>) : QueueEdit
}

/** Where [QueueEdit.Add] puts songs, as [com.opentune.app.playback.controller.QueueCommands] describes. */
enum class AddPlace { PLAY_NOW, PLAY_NEXT, END }

/** What a [QueueEdit.Queued] means for one particular queue. Indices follow Media3's meaning. */
sealed interface QueueEditStep {
    /** `removeMediaItem(index)`. */
    data class Remove(val index: Int) : QueueEditStep

    /** `moveMediaItem(from, to)`: [to] is the item's index after the move. */
    data class Move(val from: Int, val to: Int) : QueueEditStep

    /** `seekToDefaultPosition(index)`, then play. */
    data class SkipTo(val index: Int) : QueueEditStep

    /** The song is already in place. */
    data object InPlace : QueueEditStep

    /** A named song is not in the queue (or a song should go after itself): change nothing. */
    data object NotFound : QueueEditStep
}

/**
 * Finds [edit]'s songs in [queue] (the playlist's song ids in order). Call it right before applying
 * the step, on the player's thread. Ids are unique in the queue (D-3F-1); should that ever be
 * broken, the first copy is used, as everywhere else.
 */
fun stepFor(queue: List<SongId>, edit: QueueEdit.Queued): QueueEditStep = when (edit) {
    is QueueEdit.Remove -> queue.indexOf(edit.songId).let { if (it < 0) QueueEditStep.NotFound else QueueEditStep.Remove(it) }
    is QueueEdit.SkipTo -> queue.indexOf(edit.songId).let { if (it < 0) QueueEditStep.NotFound else QueueEditStep.SkipTo(it) }
    is QueueEdit.Move -> moveStep(queue, edit)
}

private fun moveStep(queue: List<SongId>, edit: QueueEdit.Move): QueueEditStep {
    val from = queue.indexOf(edit.songId)
    if (from < 0 || edit.after == edit.songId) return QueueEditStep.NotFound
    val to = if (edit.after == null) {
        0
    } else {
        val anchor = queue.indexOf(edit.after)
        if (anchor < 0) return QueueEditStep.NotFound
        if (from < anchor) anchor else anchor + 1 // taking the song out shifts a later anchor down by one
    }
    return if (from == to) QueueEditStep.InPlace else QueueEditStep.Move(from, to)
}
