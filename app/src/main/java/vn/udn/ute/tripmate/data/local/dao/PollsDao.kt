package vn.udn.ute.tripmate.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import vn.udn.ute.tripmate.data.local.entity.PollsEntity

@Dao
interface PollsDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPoll(poll: PollsEntity): Long

    @Update
    suspend fun updatePoll(poll: PollsEntity)

    @Query(
        """
        SELECT * FROM polls
        WHERE trip_id = :tripId
        ORDER BY created_at DESC
    """,
    )
    fun getPollsByTrip(tripId: Long): Flow<List<PollsEntity>>

    @Query(
        """
        SELECT * FROM polls
        WHERE poll_id = :pollId
        LIMIT 1
    """,
    )
    suspend fun getPollById(pollId: Long): PollsEntity?

    @Query(
        """
        SELECT * FROM polls
        WHERE trip_id = :tripId AND status = 'OPEN'
        ORDER BY deadline_at ASC
    """,
    )
    fun getOpenPolls(tripId: Long): Flow<List<PollsEntity>>

    @Query(
        """
        UPDATE polls
        SET status = 'CLOSED'
        WHERE poll_id = :pollId
    """,
    )
    suspend fun closePoll(pollId: Long)

    @Query("DELETE FROM polls WHERE poll_id = :pollId")
    suspend fun deletePoll(pollId: Long)
}
