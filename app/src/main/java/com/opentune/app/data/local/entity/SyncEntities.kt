package com.opentune.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Whose library the phone's own tables hold, and which phone this is. One row. There is no owner
 * until someone signs in; signing out changes nothing here.
 */
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val id: Int = 0,
    val owner: String? = null,
    /** Made once with the database, so it never outlives what was synced. */
    @ColumnInfo(name = "phone") val phone: String,
    /** The number of the last push. Each try takes the next, so that one held up on the way is known by it. */
    val turn: Long = 0,
    /** Set only inside a transaction that writes what came from elsewhere, so that isn't taken for the user's changes. */
    val applying: Boolean = false,
)

/** What this phone knows of one account's library in the cloud. */
@Entity(tableName = "sync_account")
data class SyncAccountEntity(
    @PrimaryKey val owner: String,
    val email: String?,
    /** Everything up to this change of the cloud's is in the library here. */
    @ColumnInfo(name = "applied_rev") val appliedRev: Long = 0,
    /** Everything up to this one has been fetched, and waits in `sync_inbox`. */
    @ColumnInfo(name = "pulled_rev") val pulledRev: Long = 0,
    /** The library here and the one in the cloud haven't met yet. */
    @ColumnInfo(name = "needs_merge") val needsMerge: Boolean = true,
    /** The latest stamp seen, so that a change made after seeing it always counts as later. */
    @ColumnInfo(name = "last_stamp") val lastStamp: Long = 0,
    @ColumnInfo(name = "synced_at") val syncedAt: Long? = null,
    /** Playlists of the same name but not the same songs that a first sync kept side by side. */
    @ColumnInfo(name = "same_name") val sameName: Int = 0,
    /** Whether this phone's settings, and what was played on it, are kept in this account. Only the user turns them on. */
    @ColumnInfo(name = "settings_on", defaultValue = "0") val settingsOn: Boolean = false,
    @ColumnInfo(name = "history_on", defaultValue = "0") val historyOn: Boolean = false,
    /** The history here has everything up to this change of the cloud's; null until the two have met. */
    @ColumnInfo(name = "history_rev") val historyRev: Long? = null,
)

/**
 * The outbox: what the user changed and the cloud hasn't confirmed. Database triggers write it
 * (`SyncTriggers`) in the transaction of the change itself. It says what changed, not to what:
 * that is read when it is sent, so ten changes of one thing are sent as one.
 */
@Entity(
    tableName = "sync_change",
    indices = [Index("owner", "kind", "playlist_id", "song_id", unique = true)],
)
data class SyncChangeEntity(
    /** Rises for ever. The same thing changed again gets a new one, so an answer never clears a later change. */
    @PrimaryKey(autoGenerate = true) val seq: Long = 0,
    val owner: String,
    /** `favourite`, `playlist`, `track` (in the list or not), `place`, or `order`, which becomes `place`s before sending. */
    val kind: String,
    @ColumnInfo(name = "playlist_id") val playlistId: String,
    @ColumnInfo(name = "song_id") val songId: String,
    /** 0 until the end of the transaction. */
    @ColumnInfo(name = "changed_at") val changedAt: Long,
    /** What the user could have seen of the cloud's changes when making this one. */
    @ColumnInfo(name = "base_rev") val baseRev: Long,
    /** Not a change, but something that was here before the first sync. */
    @ColumnInfo(name = "is_first") val isFirst: Boolean,
)

/** A song's place in the cloud's terms: a text that sorts between its neighbours', so moving one song changes one row. */
@Entity(tableName = "sync_rank", primaryKeys = ["owner", "playlist_id", "song_id"])
data class SyncRankEntity(
    val owner: String,
    @ColumnInfo(name = "playlist_id") val playlistId: String,
    @ColumnInfo(name = "song_id") val songId: String,
    val rank: String,
)

/** Rows fetched but not yet in the library; they go there together. */
@Entity(tableName = "sync_inbox", primaryKeys = ["owner", "kind", "playlist_id", "song_key"])
data class SyncInboxEntity(
    val owner: String,
    val kind: String,
    @ColumnInfo(name = "playlist_id") val playlistId: String,
    @ColumnInfo(name = "song_key") val songKey: String,
    val body: String,
)

/** The library of an account that isn't the one in use, set aside whole until it is. */
@Entity(tableName = "aside_favourite", primaryKeys = ["owner", "song_id"])
data class AsideFavouriteEntity(
    val owner: String,
    @ColumnInfo(name = "song_id") val songId: String,
    @ColumnInfo(name = "added_at") val addedAt: Long,
)

@Entity(tableName = "aside_playlist", primaryKeys = ["owner", "playlist_id"])
data class AsidePlaylistEntity(
    val owner: String,
    @ColumnInfo(name = "playlist_id") val playlistId: String,
    val name: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(tableName = "aside_playlist_song", primaryKeys = ["owner", "playlist_id", "song_id"], indices = [Index("song_id")])
data class AsidePlaylistSongEntity(
    val owner: String,
    @ColumnInfo(name = "playlist_id") val playlistId: String,
    @ColumnInfo(name = "song_id") val songId: String,
    val position: Int,
    @ColumnInfo(name = "added_at") val addedAt: Long,
)

@Entity(tableName = "aside_play", primaryKeys = ["owner", "song_id"])
data class AsidePlayEntity(
    val owner: String,
    @ColumnInfo(name = "song_id") val songId: String,
    @ColumnInfo(name = "last_played_at") val lastPlayedAt: Long,
    @ColumnInfo(name = "play_count") val playCount: Int,
)

/** How a song's plays in `play_history` are made up: [others] were on other phones, the rest here, of which the cloud knows [sent]. */
@Entity(tableName = "play_sync", primaryKeys = ["owner", "song_id"])
data class PlaySyncEntity(
    val owner: String,
    @ColumnInfo(name = "song_id") val songId: String,
    val others: Int = 0,
    val sent: Int = 0,
    /** When it was last played here; 0 if never. */
    @ColumnInfo(name = "own_at") val ownAt: Long = 0,
)

/** Taken out of the history here, and still to be told to the cloud. No song: all of it, up to [at]. */
@Entity(tableName = "play_forget", primaryKeys = ["owner", "song_id"])
data class PlayForgetEntity(
    val owner: String,
    @ColumnInfo(name = "song_id") val songId: String,
    val at: Long,
    @ColumnInfo(name = "made_at") val madeAt: Long,
)

/** A setting as the cloud last had it. [changedAt] is set while the user's newer choice waits to be sent. */
@Entity(tableName = "setting_sync", primaryKeys = ["owner", "name"])
data class SettingSyncEntity(
    val owner: String,
    val name: String,
    val value: String,
    val stamp: Long,
    @ColumnInfo(name = "changed_at") val changedAt: Long? = null,
)
