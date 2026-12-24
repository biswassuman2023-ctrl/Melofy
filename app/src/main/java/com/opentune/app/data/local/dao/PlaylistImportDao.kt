package com.opentune.app.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.opentune.app.data.local.entity.PlaylistImportEntity
import com.opentune.app.data.local.entity.PlaylistImportSongEntity

/** How many songs of a linked playlist were read, and what they are. */
data class LinkCounts(
    @ColumnInfo(name = "song_count") val read: Int,
    /** Playable songs, each counted once. */
    @ColumnInfo(name = "available") val available: Int,
    @ColumnInfo(name = "unavailable") val unavailable: Int,
)

/** How many songs of a playlist from a file are in which state; see `FileSongs`. */
data class FileCounts(
    @ColumnInfo(name = "import_id") val importId: String,
    @ColumnInfo(name = "total") val total: Int,
    @ColumnInfo(name = "waiting") val waiting: Int,
    @ColumnInfo(name = "matched") val matched: Int,
    @ColumnInfo(name = "ready") val ready: Int,
    @ColumnInfo(name = "to_check") val toCheck: Int,
    @ColumnInfo(name = "not_found") val notFound: Int,
    @ColumnInfo(name = "left_out") val leftOut: Int,
    @ColumnInfo(name = "local") val local: Int,
    @ColumnInfo(name = "episodes") val episodes: Int,
    @ColumnInfo(name = "unnamed") val unnamed: Int,
    @ColumnInfo(name = "repeats") val repeats: Int,
    @ColumnInfo(name = "added") val added: Int,
)

@Dao
abstract class PlaylistImportDao {

    @Query("SELECT * FROM playlist_import WHERE import_id = :id")
    abstract suspend fun find(id: String): PlaylistImportEntity?

    @Insert
    abstract suspend fun insert(import: PlaylistImportEntity)

    @Insert
    abstract suspend fun insert(songs: List<PlaylistImportSongEntity>)

    @Query("UPDATE playlist_import SET playlist_id = :playlistId WHERE import_id = :id")
    abstract suspend fun setPlaylist(id: String, playlistId: String)

    @Query("DELETE FROM playlist_import WHERE import_id = :id")
    abstract suspend fun delete(id: String)

    /** The finished import a playlist came from; the newest, if several did. */
    @Query("SELECT * FROM playlist_import WHERE playlist_id = :playlistId AND stage = 'DONE' ORDER BY created_at DESC LIMIT 1")
    abstract suspend fun importOf(playlistId: String): PlaylistImportEntity?

    @Query("UPDATE playlist_import_song SET state = :state WHERE import_id = :id AND position = :position")
    abstract suspend fun setState(id: String, position: Int, state: String)

    @Query("UPDATE playlist_import SET total = :total WHERE import_id = :id")
    abstract suspend fun setTotal(id: String, total: Int?)

    // From a file.

    @Query("SELECT * FROM playlist_import WHERE source IS NULL ORDER BY created_at DESC, import_id")
    abstract suspend fun fromFiles(): List<PlaylistImportEntity>

    @Query(
        "SELECT import_id, COUNT(*) AS total, " +
            "COUNT(CASE WHEN state = 'WAITING' AND picked THEN 1 END) AS waiting, " +
            "COUNT(CASE WHEN state = 'MATCHED' AND picked THEN 1 END) AS matched, " +
            "COUNT(DISTINCT CASE WHEN state = 'MATCHED' AND picked THEN external_id END) AS ready, " +
            "COUNT(CASE WHEN state = 'CHECK' AND picked THEN 1 END) AS to_check, " +
            "COUNT(CASE WHEN state = 'NOT_FOUND' AND picked THEN 1 END) AS not_found, " +
            "COUNT(CASE WHEN state IN ('WAITING', 'MATCHED', 'CHECK', 'NOT_FOUND') AND NOT picked THEN 1 END) AS left_out, " +
            "COUNT(CASE WHEN state = 'LOCAL' THEN 1 END) AS local, " +
            "COUNT(CASE WHEN state = 'EPISODE' THEN 1 END) AS episodes, " +
            "COUNT(CASE WHEN state = 'UNNAMED' THEN 1 END) AS unnamed, " +
            "COUNT(CASE WHEN state = 'REPEAT' THEN 1 END) AS repeats, " +
            "COUNT(CASE WHEN state = 'ADDED' THEN 1 END) AS added " +
            "FROM playlist_import_song WHERE import_id IN (SELECT import_id FROM playlist_import WHERE source IS NULL) GROUP BY import_id",
    )
    abstract suspend fun fileCounts(): List<FileCounts>

    @Query("SELECT artwork_url FROM playlist_import_song WHERE import_id = :id AND artwork_url IS NOT NULL ORDER BY position LIMIT 1")
    abstract suspend fun firstArtwork(id: String): String?

    /** Entries in one of [states]; with [picked] null, ticked or not. */
    @Query(
        "SELECT * FROM playlist_import_song WHERE import_id = :id AND state IN (:states) AND (:picked IS NULL OR picked = :picked) " +
            "ORDER BY position LIMIT :limit",
    )
    abstract suspend fun inState(id: String, states: List<String>, picked: Boolean?, limit: Int): List<PlaylistImportSongEntity>

    @Query("SELECT * FROM playlist_import_song WHERE import_id = :id AND position = :position")
    abstract suspend fun song(id: String, position: Int): PlaylistImportSongEntity?

    /** Imports whose songs nobody has looked for yet. */
    @Query("DELETE FROM playlist_import WHERE source IS NULL AND stage = 'READ' AND (source_id IS NULL OR source_id NOT IN (:keep))")
    abstract suspend fun deleteUntouched(keep: List<String>)

    /** What was found for a song that still waits. The user may have chosen one meanwhile; that stays. */
    @Query(
        "UPDATE playlist_import_song SET state = :state, external_id = :ref, artwork_url = :artwork, found = :found, choices = :choices " +
            "WHERE import_id = :id AND position = :position AND state = 'WAITING'",
    )
    abstract suspend fun setFound(id: String, position: Int, state: String, ref: String?, artwork: String?, found: String?, choices: String?)

    @Query(
        "UPDATE playlist_import_song SET state = 'MATCHED', picked = 1, external_id = :ref, artwork_url = :artwork, found = :found, choices = :choices " +
            "WHERE import_id = :id AND position = :position AND state IN ('WAITING', 'MATCHED', 'CHECK', 'NOT_FOUND', 'LOCAL')",
    )
    abstract suspend fun setChosen(id: String, position: Int, ref: String, artwork: String?, found: String, choices: String?)

    @Query("UPDATE playlist_import_song SET picked = :picked WHERE import_id = :id AND position = :position AND state IN ('WAITING', 'MATCHED', 'CHECK', 'NOT_FOUND')")
    abstract suspend fun pick(id: String, position: Int, picked: Boolean)

    @Query("UPDATE playlist_import_song SET picked = :picked WHERE import_id = :id AND state IN ('WAITING', 'MATCHED', 'CHECK', 'NOT_FOUND')")
    abstract suspend fun pickAll(id: String, picked: Boolean)

    @Query("UPDATE playlist_import_song SET state = 'WAITING' WHERE import_id = :id AND state = 'NOT_FOUND'")
    abstract suspend fun lookAgain(id: String)

    @Query("UPDATE playlist_import_song SET state = 'ADDED' WHERE import_id = :id AND state = 'MATCHED' AND picked")
    abstract suspend fun setAdded(id: String)

    // From a link.

    @Query("SELECT * FROM playlist_import WHERE source IS NOT NULL ORDER BY created_at DESC, import_id")
    abstract suspend fun linked(): List<PlaylistImportEntity>

    @Query("SELECT * FROM playlist_import WHERE source IS NOT NULL AND stage != 'DONE' LIMIT 1")
    abstract suspend fun unfinished(): PlaylistImportEntity?

    @Query("DELETE FROM playlist_import WHERE source IS NOT NULL AND stage != 'DONE'")
    abstract suspend fun deleteUnfinished()

    @Query("UPDATE playlist_import SET stage = :stage WHERE import_id = :id")
    abstract suspend fun setStage(id: String, stage: String)

    @Query("UPDATE playlist_import SET next_page = :next WHERE import_id = :id")
    abstract suspend fun setNextPage(id: String, next: String?)

    @Query("DELETE FROM playlist_import_song WHERE import_id = :id")
    abstract suspend fun deleteSongs(id: String)

    /** Positions from [from] up to, but not including, [to]. */
    @Query("SELECT * FROM playlist_import_song WHERE import_id = :id AND position >= :from AND position < :to ORDER BY position")
    abstract suspend fun songs(id: String, from: Int, to: Int): List<PlaylistImportSongEntity>

    @Query("SELECT * FROM playlist_import_song WHERE import_id = :id AND state = 'UNAVAILABLE' ORDER BY position LIMIT :most")
    abstract suspend fun unavailable(id: String, most: Int): List<PlaylistImportSongEntity>

    @Query(
        "SELECT COUNT(*) AS song_count, COUNT(DISTINCT CASE WHEN state = 'WAITING' THEN external_id END) AS available, " +
            "COUNT(CASE WHEN state = 'UNAVAILABLE' THEN 1 END) AS unavailable FROM playlist_import_song WHERE import_id = :id",
    )
    abstract suspend fun counts(id: String): LinkCounts
}
