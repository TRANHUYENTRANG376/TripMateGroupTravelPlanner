package vn.udn.ute.tripmate.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import vn.udn.ute.tripmate.data.local.entity.ExpensesEntity

@Dao
interface ExpensesDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertExpense(expense: ExpensesEntity): Long

    @Update
    suspend fun updateExpense(expense: ExpensesEntity)

    @Query("SELECT * FROM expenses WHERE expense_id = :expenseId LIMIT 1")
    suspend fun getExpenseById(expenseId: Long): ExpensesEntity?

    @Query(
        """
        SELECT * FROM expenses
        WHERE trip_id = :tripId
        ORDER BY expense_date DESC
    """,
    )
    fun getExpensesByTrip(tripId: Long): Flow<List<ExpensesEntity>>

    @Query(
        """
        SELECT * FROM expenses
        WHERE trip_id = :tripId
        AND payer_member_id = :memberId
        ORDER BY expense_date DESC
    """,
    )
    fun getExpensesByPayer(
        tripId: Long,
        memberId: Long,
    ): Flow<List<ExpensesEntity>>

    @Query(
        """
        SELECT SUM(amount) FROM expenses
        WHERE trip_id = :tripId
    """,
    )
    fun getTotalExpense(tripId: Long): Flow<Long?>

    @Query("DELETE FROM expenses WHERE expense_id = :expenseId")
    suspend fun deleteExpense(expenseId: Long)
}
