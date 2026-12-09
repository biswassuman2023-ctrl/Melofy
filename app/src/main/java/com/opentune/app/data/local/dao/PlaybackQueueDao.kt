package com.opentune.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.opentune.app.data.local.entity.PlaybackStateEntity
import com.opentune.app.data.local.entity.QueueItemEntity

/** The saved playback queue: `queue_item` rows plus the single `playback_state` row. */
@Dao
abstract class PlaybackQueueDao {

    @Query("SELECT * FROM queue_item ORDER BY position ASC")
    abstract suspend fun items(): List<QueueItemEntity>

    @Query("SELECT * FROM playback_state WHERE id = ${PlaybackStateEntity.ROW_ID}")
    abstract suspend fun state(): PlaybackStateEntity?

    @Query("DELETE FROM queue_item")
    abstract suspend fun deleteItems()

    @Insert
    abstract suspend fun insertItems(items: List<QueueItemEntity>)

    @Upsert
    protected abstract suspend fun upsertState(state: PlaybackStateEntity)

    /** Writes the state row, always as row [PlaybackStateEntity.ROW_ID]. */
    open suspend fun writeState(state: PlaybackStateEntity) = upsertState(state.copy(id = PlaybackStateEntity.ROW_ID))

    /** Replaces every queue row and the state in one transaction; a failure leaves the old save. */
    @Transaction
    open suspend fun replace(items: List<QueueItemEntity>, state: PlaybackStateEntity) {
        deleteItems()
        insertItems(items)
        writeState(state)
    }

    /** The queue rows and state read in one transaction, so a save can't land in between. */
    @Transaction
    open suspend fun snapshot(): Pair<List<QueueItemEntity>, PlaybackStateEntity?> = items() to state()
}
