package com.opentune.app.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.opentune.app.data.local.entity.PlayForgetEntity
import com.opentune.app.data.local.entity.PlaySyncEntity
import com.opentune.app.data.local.entity.SettingSyncEntity
import kotlinx.coroutines.flow.Flow

/** A song whose plays on this phone the cloud doesn't all know. */
data class UnsentPlays(
    @ColumnInfo(name = "song_id") val songId: String,
    val own: Int,
    @ColumnInfo(name = "last_played_at") val lastPlayedAt: Long,
)

/** Keeping settings and the play history the same (`HistorySync`, `SettingsSync`). Always inside a transaction, unless it is observed. */
@Dao
abstract class ExtrasSyncDao {

    @Query("UPDATE sync_account SET settings_on = :on WHERE owner = :owner")
    abstract suspend fun setSettingsOn(owner: String, on: Boolean)

    @Query("UPDATE sync_account SET history_on = :on WHERE owner = :owner")
    abstract suspend fun setHistoryOn(owner: String, on: Boolean)

    @Query("UPDATE sync_account SET history_rev = :rev WHERE owner = :owner")
    abstract suspend fun setHistoryRev(owner: String, rev: Long?)

    // What was played

    /** Changes with every play that is to be sent, and everything taken out. */
    @Query(
        "SELECT (SELECT COALESCE(MAX(last_played_at), 0) FROM play_history) || '/' || (SELECT COALESCE(MAX(made_at), 0) FROM play_forget f WHERE f.owner = a.owner) " +
            "FROM sync_account a JOIN sync_state s ON s.owner = a.owner WHERE s.id = 0 AND a.history_on = 1",
    )
    abstract fun newestPlay(): Flow<String?>

    @Query(
        "SELECT h.song_id, h.play_count - IFNULL(p.`others`, 0) AS own, IFNULL(p.own_at, h.last_played_at) AS last_played_at FROM play_history h " +
            "LEFT JOIN play_sync p ON p.song_id = h.song_id AND p.owner = :owner " +
            "WHERE h.play_count > IFNULL(p.`others` + p.sent, 0) ORDER BY h.last_played_at DESC LIMIT 500",
    )
    abstract suspend fun unsentPlays(owner: String): List<UnsentPlays>

    @Query("SELECT * FROM play_sync WHERE owner = :owner AND song_id = :songId")
    abstract suspend fun plays(owner: String, songId: String): PlaySyncEntity?

    @Upsert
    abstract suspend fun save(plays: PlaySyncEntity)

    @Query("UPDATE play_sync SET own_at = :at WHERE song_id = :songId AND owner = (SELECT owner FROM sync_state WHERE id = 0)")
    abstract suspend fun playedHere(songId: String, at: Long)

    /** The song starts from nothing, for whoever the history belongs to. */
    @Query("DELETE FROM play_sync WHERE song_id = :songId AND owner = (SELECT owner FROM sync_state WHERE id = 0)")
    abstract suspend fun startAnew(songId: String)

    @Query("DELETE FROM play_sync WHERE owner = (SELECT owner FROM sync_state WHERE id = 0)")
    abstract suspend fun startAnew()

    @Query("UPDATE play_sync SET sent = 0 WHERE owner = :owner")
    abstract suspend fun forgetSent(owner: String)

    /** Only when the cloud and this phone have met; before that it knows nothing the phone could take back. An empty [songId]: all. */
    @Query(
        "INSERT OR REPLACE INTO play_forget (owner, song_id, at, made_at) SELECT a.owner, :songId, :at, :now " +
            "FROM sync_account a JOIN sync_state s ON s.owner = a.owner WHERE s.id = 0 AND a.history_rev IS NOT NULL",
    )
    abstract suspend fun noteForgotten(songId: String, at: Long, now: Long)

    @Query("SELECT * FROM play_forget WHERE owner = :owner")
    abstract suspend fun forgotten(owner: String): List<PlayForgetEntity>

    @Query("DELETE FROM play_forget WHERE song_id = :songId AND owner = (SELECT owner FROM sync_state WHERE id = 0)")
    abstract suspend fun unforget(songId: String)

    @Query("DELETE FROM play_forget WHERE song_id <> '' AND owner = (SELECT owner FROM sync_state WHERE id = 0)")
    abstract suspend fun unforgetSongs()

    @Query("DELETE FROM play_forget WHERE owner = :owner AND song_id = :songId AND made_at = :madeAt")
    abstract suspend fun forgetWasSent(owner: String, songId: String, madeAt: Long)

    @Query("DELETE FROM play_sync WHERE owner = :owner AND song_id = :songId")
    abstract suspend fun forgetPlays(owner: String, songId: String)

    @Query("SELECT song_id FROM play_history")
    abstract suspend fun played(): List<String>

    @Query("INSERT INTO aside_play (owner, song_id, last_played_at, play_count) SELECT :owner, song_id, last_played_at, play_count FROM play_history")
    abstract suspend fun playsAside(owner: String)

    @Query("INSERT OR IGNORE INTO play_history (song_id, last_played_at, play_count) SELECT song_id, last_played_at, play_count FROM aside_play WHERE owner = :owner")
    abstract suspend fun playsBack(owner: String)

    @Query("DELETE FROM aside_play WHERE owner = :owner")
    abstract suspend fun dropAsidePlays(owner: String)

    @Query("UPDATE aside_play SET owner = :to WHERE owner = :from")
    abstract suspend fun givePlays(from: String, to: String)

    // Settings

    @Query("SELECT * FROM setting_sync WHERE owner = :owner")
    abstract suspend fun settings(owner: String): List<SettingSyncEntity>

    @Upsert
    abstract suspend fun save(setting: SettingSyncEntity)

    @Query("DELETE FROM setting_sync WHERE owner = :owner AND name = :name")
    abstract suspend fun forgetSetting(owner: String, name: String)

    @Query("DELETE FROM setting_sync WHERE owner = :owner")
    abstract suspend fun forgetSettings(owner: String)

    // Forgetting what is known of an account's cloud

    @Query("DELETE FROM play_sync WHERE owner = :owner")
    abstract suspend fun forgetPlays(owner: String)

    @Query("DELETE FROM play_forget WHERE owner = :owner")
    abstract suspend fun dropForgotten(owner: String)
}
