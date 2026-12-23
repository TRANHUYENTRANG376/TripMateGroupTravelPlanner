package vn.udn.ute.tripmate.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import vn.udn.ute.tripmate.data.local.entity.TripActivitiesEntity

@Dao
interface TripActivitiesDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertActivity(activity: TripActivitiesEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertActivities(activities: List<TripActivitiesEntity>)

    @Update
    suspend fun updateActivity(activity: TripActivitiesEntity)

    @Query(
        """
        SELECT * FROM trip_activities
        WHERE trip_id = :tripId
        ORDER BY day_index ASC, order_index ASC
    """,
    )
    fun getActivitiesByTrip(tripId: Long): Flow<List<TripActivitiesEntity>>

    @Query(
        """
        SELECT * FROM trip_activities
        WHERE trip_id = :tripId AND day_index = :dayIndex
        ORDER BY order_index ASC
    """,
    )
    fun getActivitiesByDay(
        tripId: Long,
        dayIndex: Int,
    ): Flow<List<TripActivitiesEntity>>

    @Query(
        """
        SELECT * FROM trip_activities
        WHERE activity_id = :activityId
        LIMIT 1
    """,
    )
    suspend fun getActivityById(activityId: Long): TripActivitiesEntity?

    @Query(
        """
        UPDATE trip_activities
        SET status = :status, updated_at = :updatedAt
        WHERE activity_id = :activityId
    """,
    )
    suspend fun updateActivityStatus(
        activityId: Long,
        status: String,
        updatedAt: Long,
    )

    @Query("DELETE FROM trip_activities WHERE activity_id = :activityId")
    suspend fun deleteActivity(activityId: Long)

    @Query("DELETE FROM trip_activities WHERE trip_id = :tripId")
    suspend fun deleteActivitiesByTrip(tripId: Long)

    @Query(
        """
        SELECT * FROM trip_activities a
        WHERE a.trip_id = :tripId
        AND a.order_index = (
            SELECT MIN(b.order_index) FROM trip_activities b
            WHERE b.trip_id = a.trip_id AND b.day_index = a.day_index
        )
        ORDER BY a.day_index ASC, a.start_time_min ASC
    """,
    )
    suspend fun getFirstActivitiesByTrip(tripId: Long): List<TripActivitiesEntity>

    @Query(
        """
        SELECT * FROM trip_activities
        WHERE trip_id = :tripId AND day_index = :dayIndex
        ORDER BY order_index ASC, start_time_min ASC
    """,
    )
    suspend fun getActivitiesByDayOnce(
        tripId: Long,
        dayIndex: Int,
    ): List<TripActivitiesEntity>

    @Query(
        """
        UPDATE trip_activities
        SET order_index = :orderIndex, updated_at = :updatedAt
        WHERE activity_id = :activityId
    """,
    )
    suspend fun updateActivityOrder(
        activityId: Long,
        orderIndex: Int,
        updatedAt: Long,
    )

    @Query(
        """
        SELECT COALESCE(SUM(distance_from_prev_km), 0.0)
        FROM trip_activities
        WHERE trip_id = :tripId AND day_index = :dayIndex AND order_index > 1
    """,
    )
    suspend fun getTotalDistanceForDay(
        tripId: Long,
        dayIndex: Int,
    ): Double

    @Query(
        """
        SELECT COALESCE(SUM(travel_from_prev_min), 0)
        FROM trip_activities
        WHERE trip_id = :tripId AND day_index = :dayIndex AND order_index > 1
    """,
    )
    suspend fun getTotalTravelTimeForDay(
        tripId: Long,
        dayIndex: Int,
    ): Int

    @Query(
        """
        SELECT * FROM trip_activities
        WHERE trip_id = :tripId AND day_index = :dayIndex
        ORDER BY order_index ASC, start_time_min ASC
        LIMIT 1
    """,
    )
    suspend fun getFirstActivityOfDay(
        tripId: Long,
        dayIndex: Int,
    ): TripActivitiesEntity?
}
