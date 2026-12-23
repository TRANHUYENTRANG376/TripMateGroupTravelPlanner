package vn.udn.ute.tripmate.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import vn.udn.ute.tripmate.data.local.entity.TripMembersEntity

@Dao
interface TripMembersDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMember(member: TripMembersEntity): Long

    @Update
    suspend fun updateMember(member: TripMembersEntity)

    @Query(
        """
        SELECT * FROM trip_members
        WHERE trip_id = :tripId
        ORDER BY trip_member_id ASC
    """,
    )
    fun getMembersByTrip(tripId: Long): Flow<List<TripMembersEntity>>

    @Query(
        """
        SELECT * FROM trip_members
        WHERE trip_id = :tripId
        AND is_active = 1
        AND join_status = 'APPROVED'
        ORDER BY trip_member_id ASC
    """,
    )
    fun getActiveMembers(tripId: Long): Flow<List<TripMembersEntity>>

    @Query(
        """
        SELECT * FROM trip_members
        WHERE trip_id = :tripId AND user_id = :userId
        LIMIT 1
    """,
    )
    suspend fun getMemberByTripAndUser(
        tripId: Long,
        userId: Long,
    ): TripMembersEntity?

    @Query(
        """
        SELECT * FROM trip_members
        WHERE user_id = :userId
        ORDER BY joined_at DESC
    """,
    )
    fun getMembershipsByUser(userId: Long): Flow<List<TripMembersEntity>>

    @Query("DELETE FROM trip_members WHERE trip_member_id = :memberId")
    suspend fun deleteMember(memberId: Long)
}
