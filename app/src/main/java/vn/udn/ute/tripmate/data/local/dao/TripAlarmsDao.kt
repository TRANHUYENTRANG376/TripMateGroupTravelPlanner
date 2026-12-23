package vn.udn.ute.tripmate.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import vn.udn.ute.tripmate.data.local.entity.TripAlarmsEntity

@Dao
interface TripAlarmsDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAlarm(alarm: TripAlarmsEntity): Long

    @Update
    suspend fun updateAlarm(alarm: TripAlarmsEntity)

    @Query(
        """
        SELECT * FROM trip_alarms
        WHERE trip_id = :tripId AND user_id = :userId
        ORDER BY day_index ASC
    """,
    )
    suspend fun getAlarmsOnce(
        tripId: Long,
        userId: Long,
    ): List<TripAlarmsEntity>

    @Query(
        """
        SELECT * FROM trip_alarms
        WHERE trip_id = :tripId AND user_id = :userId
        ORDER BY day_index ASC
    """,
    )
    fun getAlarmsByTripAndUser(
        tripId: Long,
        userId: Long,
    ): Flow<List<TripAlarmsEntity>>

    @Query(
        """
        SELECT * FROM trip_alarms
        WHERE trip_id = :tripId
        AND user_id = :userId
        AND day_index = :dayIndex
        LIMIT 1
    """,
    )
    suspend fun getAlarm(
        tripId: Long,
        userId: Long,
        dayIndex: Int,
    ): TripAlarmsEntity?

    @Query(
        """
        UPDATE trip_alarms
        SET is_enabled = :enabled
        WHERE alarm_id = :alarmId
    """,
    )
    suspend fun setAlarmEnabled(
        alarmId: Long,
        enabled: Boolean,
    )

    @Query("DELETE FROM trip_alarms WHERE alarm_id = :alarmId")
    suspend fun deleteAlarm(alarmId: Long)

    @Query(
        """
        SELECT * FROM trip_alarms
        WHERE is_enabled = 1 AND alarm_date >= :fromDate
        ORDER BY alarm_date ASC, wake_up_time_min ASC
    """,
    )
    suspend fun getEnabledAlarmsFrom(fromDate: Long): List<TripAlarmsEntity>
}
