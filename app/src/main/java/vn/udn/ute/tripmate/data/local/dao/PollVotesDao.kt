package vn.udn.ute.tripmate.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import vn.udn.ute.tripmate.data.local.entity.PollVotesEntity

@Dao
interface PollVotesDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertVote(vote: PollVotesEntity): Long

    @Update
    suspend fun updateVote(vote: PollVotesEntity)

    @Query(
        """
        SELECT * FROM poll_votes
        WHERE poll_id = :pollId
        ORDER BY voted_at DESC
    """,
    )
    fun getVotesByPoll(pollId: Long): Flow<List<PollVotesEntity>>

    @Query(
        """
        SELECT * FROM poll_votes
        WHERE poll_id = :pollId AND member_id = :memberId
        LIMIT 1
    """,
    )
    suspend fun getVoteByMember(
        pollId: Long,
        memberId: Long,
    ): PollVotesEntity?

    @Query(
        """
        SELECT COUNT(*) FROM poll_votes
        WHERE option_id = :optionId
    """,
    )
    fun getVoteCountByOption(optionId: Long): Flow<Int>

    @Query(
        """
        SELECT option_id, COUNT(*) AS total_votes
        FROM poll_votes
        WHERE poll_id = :pollId
        GROUP BY option_id
    """,
    )
    suspend fun getVoteCountsByPoll(pollId: Long): List<VoteCountResult>

    @Query("DELETE FROM poll_votes WHERE vote_id = :voteId")
    suspend fun deleteVote(voteId: Long)
}

data class VoteCountResult(
    @androidx.room.ColumnInfo(name = "option_id")
    val optionId: Long,
    @androidx.room.ColumnInfo(name = "total_votes")
    val totalVotes: Int,
)
