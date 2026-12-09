package com.opentune.app.playback.session

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.controller.QueueCommands
import com.opentune.app.playback.controller.QueueOp
import com.opentune.app.playback.controller.QueuePlan
import com.opentune.app.playback.player.start

/**
 * Applies [edit] to this player's own playlist (the queue), looking its songs up now. Returns false,
 * changing nothing, when a named song isn't queued. Call on the player's thread, in the service.
 */
internal fun Player.applyQueueEdit(edit: QueueEdit): Boolean = when (edit) {
    is QueueEdit.Queued -> applyStep(stepFor(songIds(), edit))
    is QueueEdit.Add -> add(edit)
}

private fun Player.applyStep(step: QueueEditStep): Boolean {
    when (step) {
        is QueueEditStep.Remove -> removeMediaItem(step.index)
        is QueueEditStep.Move -> moveMediaItem(step.from, step.to)
        is QueueEditStep.SkipTo -> {
            seekToDefaultPosition(step.index)
            start()
        }
        QueueEditStep.InPlace -> Unit
        QueueEditStep.NotFound -> return false
    }
    return true
}

private fun Player.add(edit: QueueEdit.Add): Boolean {
    val items = edit.items.distinctBy { it.mediaId }.associateBy { SongId(it.mediaId) }
    val ids = items.keys.toList()
    val current = currentMediaItemIndex.takeIf { mediaItemCount > 0 }
    val plan = when (edit.place) {
        AddPlace.PLAY_NOW -> QueueCommands.playNow(songIds(), current, ids.first())
        AddPlace.PLAY_NEXT -> QueueCommands.playNext(songIds(), current, ids)
        AddPlace.END -> QueueCommands.addToQueue(songIds(), current, ids)
    }
    return (plan as? AppResult.Success)?.let { apply(it.value, items) } != null
}

private fun Player.apply(plan: QueuePlan, items: Map<SongId, MediaItem>) {
    val wasEmpty = mediaItemCount == 0
    for (op in plan.ops) {
        when (op) {
            is QueueOp.Replace -> setMediaItems(op.songs.map(items::getValue), op.startIndex, 0)
            is QueueOp.Insert -> addMediaItems(op.index, op.songs.map(items::getValue))
            is QueueOp.Move -> moveMediaItem(op.from, op.to)
            is QueueOp.SeekTo -> seekToDefaultPosition(op.index)
        }
    }
    when {
        plan.startPlayback -> start()
        wasEmpty && mediaItemCount > 0 -> {
            pause() // D-3F-6: prepared, not playing
            prepare()
        }
    }
}

private fun Player.songIds(): List<SongId> = (0 until mediaItemCount).map { SongId(getMediaItemAt(it).mediaId) }
