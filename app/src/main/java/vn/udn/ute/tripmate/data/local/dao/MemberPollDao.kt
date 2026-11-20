package vn.udn.ute.tripmate.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import vn.udn.ute.tripmate.data.local.entity.*

/** Read-only snapshots and deadline updates used by the H-05/H-06 feature repository.
 * No table/schema changes: the 17 entities remain managed by the team's AppDatabase.
 */
@Dao
interface MemberPollDao {
    @Query("SELECT * FROM trip_members WHERE trip_id = :tripId ORDER BY trip_member_id")
    suspend fun members(tripId: Long): List<TripMembersEntity>

    @Query("SELECT * FROM trip_members WHERE trip_id = :tripId AND user_id = :userId LIMIT 1")
    suspend fun membership(tripId: Long, userId: Long): TripMembersEntity?

    @Query("SELECT * FROM users WHERE user_id = :userId LIMIT 1")
    suspend fun user(userId: Long): UsersEntity?

    @Query("SELECT * FROM trips WHERE trip_id = :tripId LIMIT 1")
    suspend fun trip(tripId: Long): TripsEntity?

    @Query("SELECT * FROM trips WHERE trip_code = :code LIMIT 1")
    suspend fun tripByCode(code: String): TripsEntity?

    @Query("SELECT * FROM expenses WHERE trip_id = :tripId")
    suspend fun expenses(tripId: Long): List<ExpensesEntity>

    @Query("""SELECT s.* FROM expense_splits s INNER JOIN expenses e
              ON e.expense_id = s.expense_id WHERE e.trip_id = :tripId""")
    suspend fun expenseSplits(tripId: Long): List<ExpenseSplitsEntity>

    @Query("SELECT * FROM settlement_transactions WHERE trip_id = :tripId AND status = 'COMPLETED'")
    suspend fun completedSettlements(tripId: Long): List<SettlementTransactionsEntity>

    @Query("SELECT * FROM polls WHERE trip_id = :tripId ORDER BY created_at DESC")
    suspend fun polls(tripId: Long): List<PollsEntity>

    @Query("SELECT * FROM polls WHERE poll_id = :pollId LIMIT 1")
    suspend fun poll(pollId: Long): PollsEntity?

    @Query("SELECT * FROM poll_options WHERE poll_id = :pollId ORDER BY option_id")
    suspend fun options(pollId: Long): List<PollOptionsEntity>

    @Query("SELECT * FROM poll_options WHERE option_id = :optionId LIMIT 1")
    suspend fun option(optionId: Long): PollOptionsEntity?

    @Query("SELECT * FROM poll_votes WHERE poll_id = :pollId")
    suspend fun votes(pollId: Long): List<PollVotesEntity>

    @Query("SELECT * FROM poll_votes WHERE poll_id = :pollId AND member_id = :memberId LIMIT 1")
    suspend fun vote(pollId: Long, memberId: Long): PollVotesEntity?

    @Query("UPDATE polls SET status = 'CLOSED' WHERE trip_id = :tripId AND status = 'OPEN' AND deadline_at <= :now")
    suspend fun closeExpiredPolls(tripId: Long, now: Long)
}
