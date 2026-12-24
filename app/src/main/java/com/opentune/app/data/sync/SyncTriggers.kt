package com.opentune.app.data.sync

import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import java.util.UUID

/**
 * The database itself writes down what the user changes in favourites and playlists, in the same
 * transaction, whoever makes the change. So nothing that is saved can be missing from the outbox,
 * and nothing in the outbox can be about a change that was undone.
 *
 * They stand still while nobody has ever signed in, and while something from the cloud is written.
 * Made at every start if they are missing; SQLite can't have two of one name.
 */
object SyncTriggers : RoomDatabase.Callback() {

    override fun onOpen(db: SupportSQLiteDatabase) {
        db.execSQL("INSERT OR IGNORE INTO sync_state (id, owner, phone, turn, applying) VALUES (0, NULL, ?, 0, 0)", arrayOf(UUID.randomUUID().toString()))
        ALL.forEach(db::execSQL)
    }

    private const val TRACKING = "(SELECT applying = 0 AND owner IS NOT NULL FROM sync_state WHERE id = 0)"

    /** Deleted and put in anew, for a new number; never `OR REPLACE`, which SQLite drops inside an `INSERT OR IGNORE`. */
    private fun note(kind: String, playlist: String, song: String) =
        "DELETE FROM sync_change WHERE owner = (SELECT owner FROM sync_state) AND kind = '$kind' AND playlist_id = $playlist AND song_id = $song; " +
            "INSERT INTO sync_change (owner, kind, playlist_id, song_id, changed_at, base_rev, is_first) " +
            "SELECT owner, '$kind', $playlist, $song, 0, applied_rev, 0 FROM sync_account WHERE owner = (SELECT owner FROM sync_state); "

    private fun forget(where: String) = "DELETE FROM sync_change WHERE owner = (SELECT owner FROM sync_state) AND $where; "

    private fun trigger(name: String, event: String, condition: String, body: String) =
        "CREATE TRIGGER IF NOT EXISTS sync_$name AFTER $event WHEN $TRACKING$condition BEGIN $body END"

    /** Once per transaction is enough for a whole playlist's order. */
    private fun orderIsNoted(playlist: String) =
        "EXISTS (SELECT 1 FROM sync_change WHERE owner = (SELECT owner FROM sync_state) AND kind = 'order' " +
            "AND playlist_id = $playlist AND song_id = '' AND changed_at = 0)"

    /** A playlist's songs go after it has gone, and then say nothing: it is deleted as one. */
    private const val PLAYLIST_IS_THERE = " AND EXISTS (SELECT 1 FROM playlist WHERE playlist_id = OLD.playlist_id)"

    val ALL = listOf(
        trigger("favourite_in", "INSERT ON favourite", "", note("favourite", "''", "NEW.song_id")),
        trigger("favourite_out", "DELETE ON favourite", "", note("favourite", "''", "OLD.song_id")),
        trigger("playlist_in", "INSERT ON playlist", "", note("playlist", "NEW.playlist_id", "''")),
        trigger("playlist_name", "UPDATE OF name ON playlist", " AND OLD.name <> NEW.name", note("playlist", "NEW.playlist_id", "''")),
        trigger(
            "playlist_out", "DELETE ON playlist", "",
            forget("playlist_id = OLD.playlist_id") +
                "DELETE FROM sync_rank WHERE owner = (SELECT owner FROM sync_state) AND playlist_id = OLD.playlist_id; " +
                note("playlist", "OLD.playlist_id", "''"),
        ),
        trigger("track_in", "INSERT ON playlist_song", "", note("track", "NEW.playlist_id", "NEW.song_id")),
        trigger(
            "track_out", "DELETE ON playlist_song", PLAYLIST_IS_THERE,
            forget("kind = 'place' AND playlist_id = OLD.playlist_id AND song_id = OLD.song_id") +
                "DELETE FROM sync_rank WHERE owner = (SELECT owner FROM sync_state) AND playlist_id = OLD.playlist_id AND song_id = OLD.song_id; " +
                note("track", "OLD.playlist_id", "OLD.song_id"),
        ),
        trigger("order_in", "INSERT ON playlist_song", " AND NOT ${orderIsNoted("NEW.playlist_id")}", note("order", "NEW.playlist_id", "''")),
        trigger("order", "UPDATE OF position ON playlist_song", " AND NOT ${orderIsNoted("NEW.playlist_id")}", note("order", "NEW.playlist_id", "''")),
    )
}
