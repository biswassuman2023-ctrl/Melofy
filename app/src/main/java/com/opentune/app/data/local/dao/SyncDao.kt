package com.opentune.app.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import com.opentune.app.data.local.entity.PlaylistSongEntity
import com.opentune.app.data.local.entity.SyncAccountEntity
import com.opentune.app.data.local.entity.SyncChangeEntity
import com.opentune.app.data.local.entity.SyncInboxEntity
import com.opentune.app.data.local.entity.SyncRankEntity
import com.opentune.app.data.local.entity.SyncStateEntity
import kotlinx.coroutines.flow.Flow

/** A song in a playlist, with the name the cloud knows it by. */
data class KeyedPlace(
    @ColumnInfo(name = "song_id") val songId: String,
    @ColumnInfo(name = "song_key") val key: String,
    val position: Int,
    @ColumnInfo(name = "added_at") val addedAt: Long,
)

data class SyncOverview(
    val owner: String,
    @ColumnInfo(name = "needs_merge") val needsMerge: Boolean,
    @ColumnInfo(name = "synced_at") val syncedAt: Long?,
    @ColumnInfo(name = "same_name") val sameName: Int,
    @ColumnInfo(name = "settings_on") val settingsOn: Boolean,
    @ColumnInfo(name = "history_on") val historyOn: Boolean,
    val waiting: Int,
)

/** The song's name on every phone: its source and its id there. A song with several has the first of them. */
private const val KEY = "(SELECT MIN(provider_id || '/' || external_id) FROM song_identity WHERE song_identity.song_id = "

/** What synchronising needs (`data/sync`). Everything here is called inside a transaction, unless it is observed. */
@Dao
abstract class SyncDao {

    @Query("SELECT * FROM sync_state WHERE id = 0")
    abstract suspend fun state(): SyncStateEntity?

    @Query("UPDATE sync_state SET owner = :owner WHERE id = 0")
    abstract suspend fun setOwner(owner: String?)

    @Query("UPDATE sync_state SET turn = turn + 1 WHERE id = 0")
    abstract suspend fun takeTurn()

    @Query("UPDATE sync_state SET applying = :applying WHERE id = 0")
    abstract suspend fun setApplying(applying: Boolean)

    @Query("SELECT * FROM sync_account WHERE owner = :owner")
    abstract suspend fun account(owner: String): SyncAccountEntity?

    @Query("SELECT owner FROM sync_account WHERE email = :email COLLATE NOCASE AND owner <> :owner LIMIT 1")
    abstract suspend fun ownerWithEmail(email: String, owner: String): String?

    @Upsert
    abstract suspend fun save(account: SyncAccountEntity)

    @Query(
        "SELECT a.owner, a.needs_merge, a.synced_at, a.same_name, a.settings_on, a.history_on, " +
            "(SELECT COUNT(DISTINCT kind || '/' || playlist_id || '/' || song_id) FROM sync_change c WHERE c.owner = a.owner AND c.kind <> 'order') AS waiting " +
            "FROM sync_account a JOIN sync_state s ON s.owner = a.owner WHERE s.id = 0",
    )
    abstract fun overview(): Flow<SyncOverview?>

    /** The number of the newest change: it rises with every one, also when it is of something changed before. */
    @Query("SELECT COALESCE(MAX(seq), 0) FROM sync_change WHERE owner = (SELECT owner FROM sync_state WHERE id = 0)")
    abstract fun newestChange(): Flow<Long>

    /** Later than anything seen from another phone, whatever this phone's clock says. */
    @Query(
        "UPDATE sync_change SET changed_at = MAX(:now, 1 + COALESCE((SELECT last_stamp FROM sync_account a WHERE a.owner = sync_change.owner), 0)) " +
            "WHERE changed_at = 0",
    )
    abstract suspend fun stamp(now: Long)

    // The outbox

    /** Playlists before the songs in them, and songs before their places. */
    @Query(
        "SELECT * FROM sync_change WHERE owner = :owner AND kind <> 'order' " +
            "ORDER BY CASE kind WHEN 'playlist' THEN 0 WHEN 'favourite' THEN 1 WHEN 'track' THEN 2 ELSE 3 END, playlist_id, seq LIMIT :limit",
    )
    abstract suspend fun changes(owner: String, limit: Int): List<SyncChangeEntity>

    @Query("SELECT * FROM sync_change WHERE owner = :owner AND kind = 'order'")
    abstract suspend fun orders(owner: String): List<SyncChangeEntity>

    @Query("SELECT * FROM sync_change WHERE owner = :owner AND playlist_id = :playlistId AND playlist_id <> ''")
    abstract suspend fun changesOf(owner: String, playlistId: String): List<SyncChangeEntity>

    @Query("SELECT * FROM sync_change WHERE owner = :owner AND kind = 'favourite'")
    abstract suspend fun favouriteChanges(owner: String): List<SyncChangeEntity>

    @Insert
    abstract suspend fun insert(changes: List<SyncChangeEntity>)

    @Query("DELETE FROM sync_change WHERE seq IN (:seqs)")
    abstract suspend fun deleteChanges(seqs: List<Long>)

    @Query("DELETE FROM sync_change WHERE owner = :owner AND playlist_id = :playlistId AND playlist_id <> ''")
    abstract suspend fun deleteChangesOf(owner: String, playlistId: String)

    /** Everything here, as if just made, except what the outbox already speaks of. */
    @Query(
        "INSERT INTO sync_change (owner, kind, playlist_id, song_id, changed_at, base_rev, is_first) " +
            "SELECT :owner, 'playlist', playlist_id, '', updated_at, 0, 1 FROM playlist WHERE NOT EXISTS " +
            "(SELECT 1 FROM sync_change c WHERE c.owner = :owner AND c.kind = 'playlist' AND c.playlist_id = playlist.playlist_id AND c.song_id = '')",
    )
    abstract suspend fun offerPlaylists(owner: String)

    @Query(
        "INSERT INTO sync_change (owner, kind, playlist_id, song_id, changed_at, base_rev, is_first) " +
            "SELECT :owner, 'favourite', '', song_id, added_at, 0, 1 FROM favourite WHERE NOT EXISTS " +
            "(SELECT 1 FROM sync_change c WHERE c.owner = :owner AND c.kind = 'favourite' AND c.playlist_id = '' AND c.song_id = favourite.song_id)",
    )
    abstract suspend fun offerFavourites(owner: String)

    @Query(
        "INSERT INTO sync_change (owner, kind, playlist_id, song_id, changed_at, base_rev, is_first) " +
            "SELECT :owner, 'track', playlist_id, song_id, added_at, 0, 1 FROM playlist_song WHERE NOT EXISTS " +
            "(SELECT 1 FROM sync_change c WHERE c.owner = :owner AND c.kind = 'track' AND c.playlist_id = playlist_song.playlist_id AND c.song_id = playlist_song.song_id) " +
            "ORDER BY playlist_id, position",
    )
    abstract suspend fun offerTracks(owner: String)

    @Query(
        "INSERT INTO sync_change (owner, kind, playlist_id, song_id, changed_at, base_rev, is_first) " +
            "SELECT :owner, 'order', playlist_id, '', updated_at, 0, 1 FROM playlist WHERE NOT EXISTS " +
            "(SELECT 1 FROM sync_change c WHERE c.owner = :owner AND c.kind = 'order' AND c.playlist_id = playlist.playlist_id AND c.song_id = '')",
    )
    abstract suspend fun offerOrders(owner: String)

    // Names and places

    @Query("SELECT MIN(provider_id || '/' || external_id) FROM song_identity WHERE song_id = :songId")
    abstract suspend fun keyOf(songId: String): String?

    @Query(
        "SELECT song_id, $KEY playlist_song.song_id) AS song_key, position, added_at FROM playlist_song " +
            "WHERE playlist_id = :playlistId AND song_key IS NOT NULL ORDER BY position",
    )
    abstract suspend fun places(playlistId: String): List<KeyedPlace>

    @Query("SELECT added_at FROM playlist_song WHERE playlist_id = :playlistId AND song_id = :songId")
    abstract suspend fun trackAddedAt(playlistId: String, songId: String): Long?

    @Query("SELECT * FROM sync_rank WHERE owner = :owner AND playlist_id = :playlistId")
    abstract suspend fun ranks(owner: String, playlistId: String): List<SyncRankEntity>

    @Query("SELECT rank FROM sync_rank WHERE owner = :owner AND playlist_id = :playlistId AND song_id = :songId")
    abstract suspend fun rank(owner: String, playlistId: String, songId: String): String?

    @Upsert
    abstract suspend fun saveRanks(ranks: List<SyncRankEntity>)

    @Query("DELETE FROM sync_rank WHERE owner = :owner AND playlist_id = :playlistId")
    abstract suspend fun deleteRanks(owner: String, playlistId: String)

    @Query("DELETE FROM sync_rank WHERE owner = :owner AND playlist_id = :playlistId AND song_id = :songId")
    abstract suspend fun deleteRank(owner: String, playlistId: String, songId: String)

    // The inbox

    @Upsert
    abstract suspend fun stage(rows: List<SyncInboxEntity>)

    @Query("SELECT * FROM sync_inbox WHERE owner = :owner AND kind = :kind")
    abstract suspend fun inbox(owner: String, kind: String): List<SyncInboxEntity>

    @Query("SELECT DISTINCT playlist_id FROM sync_inbox WHERE owner = :owner AND kind = 'track'")
    abstract suspend fun inboxPlaylists(owner: String): List<String>

    @Query("SELECT * FROM sync_inbox WHERE owner = :owner AND kind = 'track' AND playlist_id = :playlistId")
    abstract suspend fun inboxTracks(owner: String, playlistId: String): List<SyncInboxEntity>

    @Query("DELETE FROM sync_inbox WHERE owner = :owner")
    abstract suspend fun clearInbox(owner: String)

    // A playlist here that turns out to be one in the cloud

    @Query("INSERT INTO playlist (playlist_id, name, created_at, updated_at) SELECT :to, name, created_at, updated_at FROM playlist WHERE playlist_id = :from")
    abstract suspend fun copyPlaylist(from: String, to: String)

    @Query("UPDATE playlist_song SET playlist_id = :to WHERE playlist_id = :from")
    abstract suspend fun moveTracks(from: String, to: String)

    @Query("UPDATE OR IGNORE download_owner SET owner = :to WHERE owner = :from")
    abstract suspend fun moveDownloads(from: String, to: String)

    @Query("UPDATE playlist_import SET playlist_id = :to WHERE playlist_id = :from")
    abstract suspend fun moveImports(from: String, to: String)

    @Query("DELETE FROM playlist WHERE playlist_id = :id")
    abstract suspend fun deletePlaylist(id: String)

    @Query("UPDATE favourite SET added_at = :at WHERE song_id = :songId AND added_at <> :at")
    abstract suspend fun setFavouriteAddedAt(songId: String, at: Long)

    @Query("UPDATE playlist_song SET added_at = :at WHERE playlist_id = :playlistId AND song_id = :songId")
    abstract suspend fun setTrackAddedAt(playlistId: String, songId: String, at: Long)

    @Insert
    abstract suspend fun insertTracks(tracks: List<PlaylistSongEntity>)

    // Setting a library aside, and taking it up again

    @Query("INSERT INTO aside_favourite (owner, song_id, added_at) SELECT :owner, song_id, added_at FROM favourite")
    abstract suspend fun favouritesAside(owner: String)

    @Query("INSERT INTO aside_playlist (owner, playlist_id, name, created_at, updated_at) SELECT :owner, playlist_id, name, created_at, updated_at FROM playlist")
    abstract suspend fun playlistsAside(owner: String)

    @Query("INSERT INTO aside_playlist_song (owner, playlist_id, song_id, position, added_at) SELECT :owner, playlist_id, song_id, position, added_at FROM playlist_song")
    abstract suspend fun tracksAside(owner: String)

    @Query("DELETE FROM favourite")
    abstract suspend fun emptyFavourites()

    @Query("DELETE FROM playlist")
    abstract suspend fun emptyPlaylists()

    @Query("INSERT OR IGNORE INTO favourite (song_id, added_at) SELECT song_id, added_at FROM aside_favourite WHERE owner = :owner")
    abstract suspend fun favouritesBack(owner: String)

    @Query("INSERT OR IGNORE INTO playlist (playlist_id, name, created_at, updated_at) SELECT playlist_id, name, created_at, updated_at FROM aside_playlist WHERE owner = :owner")
    abstract suspend fun playlistsBack(owner: String)

    @Query("INSERT OR IGNORE INTO playlist_song (playlist_id, song_id, position, added_at) SELECT playlist_id, song_id, position, added_at FROM aside_playlist_song WHERE owner = :owner")
    abstract suspend fun tracksBack(owner: String)

    @Query("DELETE FROM aside_favourite WHERE owner = :owner")
    abstract suspend fun dropAsideFavourites(owner: String)

    @Query("DELETE FROM aside_playlist WHERE owner = :owner")
    abstract suspend fun dropAsidePlaylists(owner: String)

    @Query("DELETE FROM aside_playlist_song WHERE owner = :owner")
    abstract suspend fun dropAsideTracks(owner: String)

    @Query("SELECT EXISTS(SELECT 1 FROM aside_favourite) OR EXISTS(SELECT 1 FROM aside_playlist) OR EXISTS(SELECT 1 FROM aside_play)")
    abstract fun hasAside(): Flow<Boolean>

    // The same person's account, made anew

    @Query("UPDATE aside_favourite SET owner = :to WHERE owner = :from")
    abstract suspend fun giveFavourites(from: String, to: String)

    @Query("UPDATE aside_playlist SET owner = :to WHERE owner = :from")
    abstract suspend fun givePlaylists(from: String, to: String)

    @Query("UPDATE aside_playlist_song SET owner = :to WHERE owner = :from")
    abstract suspend fun giveTracks(from: String, to: String)

    // Forgetting what is known of an account's cloud, never its songs

    @Query("DELETE FROM sync_account WHERE owner = :owner")
    abstract suspend fun forgetAccount(owner: String)

    /** Nothing that waits was made knowing the cloud as it is now. */
    @Query("UPDATE sync_change SET base_rev = 0 WHERE owner = :owner")
    abstract suspend fun forgetBases(owner: String)

    @Query("DELETE FROM sync_change WHERE owner = :owner")
    abstract suspend fun forgetChanges(owner: String)

    @Query("DELETE FROM sync_rank WHERE owner = :owner")
    abstract suspend fun forgetRanks(owner: String)
}
