package vn.udn.ute.tripmate.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import vn.udn.ute.tripmate.data.local.entity.SettlementTransactionsEntity

@Dao
interface SettlementTransactionsDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSettlement(settlement: SettlementTransactionsEntity): Long

    @Update
    suspend fun updateSettlement(settlement: SettlementTransactionsEntity)

    @Query(
        """
        SELECT * FROM settlement_transactions
        WHERE trip_id = :tripId
        ORDER BY settlement_id DESC
    """,
    )
    fun getSettlementsByTrip(tripId: Long): Flow<List<SettlementTransactionsEntity>>

    @Query(
        """
        SELECT * FROM settlement_transactions
        WHERE settlement_id = :settlementId
        LIMIT 1
    """,
    )
    suspend fun getSettlementById(settlementId: Long): SettlementTransactionsEntity?

    @Query(
        """
        SELECT * FROM settlement_transactions
        WHERE trip_id = :tripId
        AND status = :status
        ORDER BY settlement_id DESC
    """,
    )
    fun getSettlementsByStatus(
        tripId: Long,
        status: String,
    ): Flow<List<SettlementTransactionsEntity>>

    @Query("SELECT * FROM settlement_transactions WHERE trip_id = :tripId ORDER BY settlement_id DESC")
    suspend fun getSettlementsByTripOnce(tripId: Long): List<SettlementTransactionsEntity>

    @Query(
        """
        UPDATE settlement_transactions
        SET status = 'COMPLETED', settled_at = :settledAt
        WHERE settlement_id = :settlementId
    """,
    )
    suspend fun completeSettlement(
        settlementId: Long,
        settledAt: Long,
    )

    @Query(
        """
        DELETE FROM settlement_transactions
        WHERE settlement_id = :settlementId
    """,
    )
    suspend fun deleteSettlement(settlementId: Long)
}
