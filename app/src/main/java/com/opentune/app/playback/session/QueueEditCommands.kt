package com.opentune.app.playback.session

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.os.BundleCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import com.opentune.app.domain.model.SongId

/**
 * [QueueEdit]s as Media3 custom session commands, from Melofy's own controller to the service. The
 * service runs in the app's process, so a long list of songs is not limited by the binder's size.
 */
@OptIn(UnstableApi::class)
object QueueEditCommands {
    private const val ACTION_REMOVE = "com.opentune.app.queue.REMOVE"
    private const val ACTION_MOVE = "com.opentune.app.queue.MOVE"
    private const val ACTION_SKIP_TO = "com.opentune.app.queue.SKIP_TO"
    private const val ACTION_ADD = "com.opentune.app.queue.ADD"
    private const val KEY_SONG_ID = "songId"
    private const val KEY_AFTER = "after"
    private const val KEY_PLACE = "place"
    private const val KEY_ITEMS = "items"

    private val remove = SessionCommand(ACTION_REMOVE, Bundle.EMPTY)
    private val move = SessionCommand(ACTION_MOVE, Bundle.EMPTY)
    private val skipTo = SessionCommand(ACTION_SKIP_TO, Bundle.EMPTY)
    private val add = SessionCommand(ACTION_ADD, Bundle.EMPTY)

    /** The session commands of a controller with full access. */
    val available: SessionCommands = SessionCommands.Builder().add(remove).add(move).add(skipTo).add(add).build()

    fun commandFor(edit: QueueEdit): SessionCommand = when (edit) {
        is QueueEdit.Remove -> remove
        is QueueEdit.Move -> move
        is QueueEdit.SkipTo -> skipTo
        is QueueEdit.Add -> add
    }

    fun argsFor(edit: QueueEdit): Bundle = Bundle().apply {
        when (edit) {
            is QueueEdit.Remove -> putString(KEY_SONG_ID, edit.songId.value)
            is QueueEdit.SkipTo -> putString(KEY_SONG_ID, edit.songId.value)
            is QueueEdit.Move -> {
                putString(KEY_SONG_ID, edit.songId.value)
                putString(KEY_AFTER, edit.after?.value)
            }
            is QueueEdit.Add -> {
                putString(KEY_PLACE, edit.place.name)
                putParcelableArrayList(KEY_ITEMS, edit.items.mapTo(ArrayList()) { it.toBundleIncludeLocalConfiguration() })
            }
        }
    }

    /** Null for an unknown command or malformed arguments. */
    fun parse(command: SessionCommand, args: Bundle): QueueEdit? = when (command.customAction) {
        ACTION_REMOVE -> args.songId(KEY_SONG_ID)?.let { QueueEdit.Remove(it) }
        ACTION_SKIP_TO -> args.songId(KEY_SONG_ID)?.let { QueueEdit.SkipTo(it) }
        ACTION_MOVE -> parseMove(args)
        ACTION_ADD -> parseAdd(args)
        else -> null
    }

    private fun parseMove(args: Bundle): QueueEdit.Move? {
        val songId = args.songId(KEY_SONG_ID) ?: return null
        return when {
            !args.containsKey(KEY_AFTER) -> null
            args.getString(KEY_AFTER) == null -> QueueEdit.Move(songId, after = null)
            else -> args.songId(KEY_AFTER)?.let { QueueEdit.Move(songId, it) }
        }
    }

    private fun parseAdd(args: Bundle): QueueEdit.Add? {
        val place = AddPlace.entries.find { it.name == args.getString(KEY_PLACE) } ?: return null
        val items = BundleCompat.getParcelableArrayList(args, KEY_ITEMS, Bundle::class.java)
            ?.map { MediaItem.fromBundle(it) }
            ?.takeIf { it.isNotEmpty() } ?: return null
        return QueueEdit.Add(place, items)
    }

    private fun Bundle.songId(key: String): SongId? = getString(key)?.takeIf { it.isNotBlank() }?.let(::SongId)
}
