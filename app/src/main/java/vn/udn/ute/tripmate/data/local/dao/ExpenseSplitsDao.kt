package vn.udn.ute.tripmate.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import vn.udn.ute.tripmate.data.local.entity.ExpenseSplitsEntity

@Dao
interface ExpenseSplitsDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSplit(split: ExpenseSplitsEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSplits(splits: List<ExpenseSplitsEntity>)

    @Update
    suspend fun updateSplit(split: ExpenseSplitsEntity)

    @Query(
        """
        SELECT * FROM expense_splits
        WHERE expense_id = :expenseId
        ORDER BY split_id ASC
    """,
    )
    fun getSplitsByExpense(expenseId: Long): Flow<List<ExpenseSplitsEntity>>

    @Query(
        """
        SELECT * FROM expense_splits
        WHERE member_id = :memberId
        ORDER BY split_id DESC
    """,
    )
    fun getSplitsByMember(memberId: Long): Flow<List<ExpenseSplitsEntity>>

    @Query(
        """
        SELECT SUM(split_amount) FROM expense_splits
        WHERE expense_id = :expenseId
    """,
    )
    suspend fun getTotalSplitAmount(expenseId: Long): Long?

    @Query("SELECT * FROM expense_splits WHERE expense_id = :expenseId ORDER BY split_id ASC")
    suspend fun getSplitsByExpenseOnce(expenseId: Long): List<ExpenseSplitsEntity>

    @Query("DELETE FROM expense_splits WHERE split_id = :splitId")
    suspend fun deleteSplit(splitId: Long)

    @Query("DELETE FROM expense_splits WHERE expense_id = :expenseId")
    suspend fun deleteSplitsByExpense(expenseId: Long)
}
