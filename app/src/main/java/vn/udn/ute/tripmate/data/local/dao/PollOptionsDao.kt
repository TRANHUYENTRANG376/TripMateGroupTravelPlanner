package vn.udn.ute.tripmate.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import vn.udn.ute.tripmate.data.local.entity.PollOptionsEntity

@Dao
interface PollOptionsDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOption(option: PollOptionsEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOptions(options: List<PollOptionsEntity>)

    @Update
    suspend fun updateOption(option: PollOptionsEntity)

    @Query(
        """
        SELECT * FROM poll_options
        WHERE poll_id = :pollId
        ORDER BY option_id ASC
    """,
    )
    fun getOptionsByPoll(pollId: Long): Flow<List<PollOptionsEntity>>

    @Query(
        """
        SELECT * FROM poll_options
        WHERE option_id = :optionId
        LIMIT 1
    """,
    )
    suspend fun getOptionById(optionId: Long): PollOptionsEntity?

    @Query("DELETE FROM poll_options WHERE option_id = :optionId")
    suspend fun deleteOption(optionId: Long)

    @Query("DELETE FROM poll_options WHERE poll_id = :pollId")
    suspend fun deleteOptionsByPoll(pollId: Long)
}
