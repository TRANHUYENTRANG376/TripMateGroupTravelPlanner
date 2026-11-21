package vn.udn.ute.tripmate.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "trip_members",
    foreignKeys = [
        ForeignKey(
            entity = TripsEntity::class,
            parentColumns = ["trip_id"],
            childColumns = ["trip_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = UsersEntity::class,
            parentColumns = ["user_id"],
            childColumns = ["user_id"],
            onDelete = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(value = ["trip_id", "user_id"], unique = true),
        Index(value = ["trip_id"]),
        Index(value = ["user_id"]),
        Index(value = ["is_active"])
    ]
)
data class TripMembersEntity(

    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "trip_member_id")
    val tripMemberId: Long = 0,

    @ColumnInfo(name = "trip_id")
    val tripId: Long,

    @ColumnInfo(name = "user_id")
    val userId: Long,

    @ColumnInfo(name = "nickname")
    val nickname: String,

    @ColumnInfo(name = "role")
    val role: String = "MEMBER",

    @ColumnInfo(name = "sub_role")
    val subRole: String? = null,

    @ColumnInfo(name = "join_status")
    val joinStatus: String = "APPROVED",

    @ColumnInfo(name = "is_active")
    val isActive: Boolean = true,

    @ColumnInfo(name = "joined_at")
    val joinedAt: Long,

    @ColumnInfo(name = "left_at")
    val leftAt: Long? = null
)
