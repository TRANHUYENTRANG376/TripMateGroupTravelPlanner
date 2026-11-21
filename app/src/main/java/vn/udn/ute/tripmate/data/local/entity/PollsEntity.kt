package vn.udn.ute.tripmate.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "polls",
    foreignKeys = [
        ForeignKey(
            entity = TripsEntity::class,
            parentColumns = ["trip_id"],
            childColumns = ["trip_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TripMembersEntity::class,
            parentColumns = ["trip_member_id"],
            childColumns = ["created_by_member_id"],
            onDelete = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(value = ["trip_id"])
    ]
)
data class PollsEntity(

    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "poll_id")
    val pollId: Long = 0,

    @ColumnInfo(name = "trip_id")
    val tripId: Long,

    @ColumnInfo(name = "created_by_member_id")
    val createdByMemberId: Long,

    @ColumnInfo(name = "question")
    val question: String,

    @ColumnInfo(name = "deadline_at")
    val deadlineAt: Long,

    @ColumnInfo(name = "status")
    val status: String = "OPEN",

    @ColumnInfo(name = "created_at")
    val createdAt: Long
)
