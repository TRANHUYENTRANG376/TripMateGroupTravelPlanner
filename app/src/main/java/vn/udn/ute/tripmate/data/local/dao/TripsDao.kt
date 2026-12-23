package vn.udn.ute.tripmate.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import vn.udn.ute.tripmate.data.local.entity.TripsEntity

@Dao
interface TripsDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTrip(trip: TripsEntity): Long

    @Update
    suspend fun updateTrip(trip: TripsEntity)

    @Query("SELECT * FROM trips WHERE trip_id = :tripId LIMIT 1")
    suspend fun getTripById(tripId: Long): TripsEntity?

    @Query("SELECT * FROM trips WHERE trip_code = :tripCode LIMIT 1")
    suspend fun getTripByCode(tripCode: String): TripsEntity?

    @Query(
        """
        SELECT * FROM trips
        WHERE created_by_id = :userId
        ORDER BY created_at DESC
    """,
    )
    fun getTripsCreatedByUser(userId: Long): Flow<List<TripsEntity>>

    @Query(
        """
        SELECT t.* FROM trips t
        INNER JOIN trip_members tm ON t.trip_id = tm.trip_id
        WHERE tm.user_id = :userId
        AND tm.is_active = 1
        AND tm.join_status = 'APPROVED'
        ORDER BY t.created_at DESC
    """,
    )
    fun getTripsOfUser(userId: Long): Flow<List<TripsEntity>>

    @Query("DELETE FROM trips WHERE trip_id = :tripId")
    suspend fun deleteTripById(tripId: Long)

    @Query(
        """
        SELECT DISTINCT t.* FROM trips t
        WHERE (
            t.created_by_id = :userId
            OR EXISTS (
                SELECT 1 FROM trip_members tm
                WHERE tm.trip_id = t.trip_id
                AND tm.user_id = :userId
                AND tm.is_active = 1
                AND tm.join_status = 'APPROVED'
            )
        )
        AND (
            t.title LIKE '%' || :keyword || '%'
            OR t.destination LIKE '%' || :keyword || '%'
            OR t.trip_code LIKE '%' || :keyword || '%'
        )
        ORDER BY t.created_at DESC
    """,
    )
    fun searchTrips(
        userId: Long,
        keyword: String,
    ): Flow<List<TripsEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM trips WHERE trip_code = :tripCode)")
    suspend fun existsByTripCode(tripCode: String): Boolean

    @Query(
        """
    UPDATE trips
    SET status = 'CANCELLED',
        updated_at = :updatedAt
    WHERE trip_id = :tripId
""",
    )
    suspend fun softDeleteTrip(
        tripId: Long,
        updatedAt: Long,
    )
}
