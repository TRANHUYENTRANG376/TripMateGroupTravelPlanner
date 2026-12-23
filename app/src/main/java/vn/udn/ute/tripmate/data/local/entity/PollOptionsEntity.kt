package vn.udn.ute.tripmate.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "poll_options",
    foreignKeys = [
        ForeignKey(
            entity = PollsEntity::class,
            parentColumns = ["poll_id"],
            childColumns = ["poll_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TripMembersEntity::class,
            parentColumns = ["trip_member_id"],
            childColumns = ["added_by_member_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
    ],
    indices = [
        Index(value = ["poll_id"]),
    ],
)
data class PollOptionsEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "option_id")
    val optionId: Long = 0,
    @ColumnInfo(name = "poll_id")
    val pollId: Long,
    @ColumnInfo(name = "added_by_member_id")
    val addedByMemberId: Long,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "subtitle")
    val subtitle: String? = null,
)
