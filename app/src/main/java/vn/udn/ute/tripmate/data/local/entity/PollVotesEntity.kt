package vn.udn.ute.tripmate.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "poll_votes",
    foreignKeys = [
        ForeignKey(
            entity = PollsEntity::class,
            parentColumns = ["poll_id"],
            childColumns = ["poll_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
        ForeignKey(
            entity = PollOptionsEntity::class,
            parentColumns = ["option_id"],
            childColumns = ["option_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TripMembersEntity::class,
            parentColumns = ["trip_member_id"],
            childColumns = ["member_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
    ],
    indices = [
        Index(value = ["poll_id", "member_id"], unique = true),
        Index(value = ["poll_id"]),
        Index(value = ["option_id"]),
    ],
)
data class PollVotesEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "vote_id")
    val voteId: Long = 0,
    @ColumnInfo(name = "poll_id")
    val pollId: Long,
    @ColumnInfo(name = "option_id")
    val optionId: Long,
    @ColumnInfo(name = "member_id")
    val memberId: Long,
    @ColumnInfo(name = "voted_at")
    val votedAt: Long,
)
