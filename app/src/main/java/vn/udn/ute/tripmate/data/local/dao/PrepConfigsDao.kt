package vn.udn.ute.tripmate.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import vn.udn.ute.tripmate.data.local.entity.PrepConfigsEntity

@Dao
interface PrepConfigsDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertConfig(config: PrepConfigsEntity): Long

    @Update
    suspend fun updateConfig(config: PrepConfigsEntity)

    @Query(
        """
        SELECT * FROM prep_configs
        WHERE trip_id = :tripId AND user_id = :userId
        LIMIT 1
    """,
    )
    suspend fun getConfig(
        tripId: Long,
        userId: Long,
    ): PrepConfigsEntity?

    @Query(
        """
        SELECT * FROM prep_configs
        WHERE trip_id = :tripId
    """,
    )
    fun getConfigsByTrip(tripId: Long): Flow<List<PrepConfigsEntity>>

    @Query(
        """
        DELETE FROM prep_configs
        WHERE trip_id = :tripId AND user_id = :userId
    """,
    )
    suspend fun deleteConfig(
        tripId: Long,
        userId: Long,
    )
}
