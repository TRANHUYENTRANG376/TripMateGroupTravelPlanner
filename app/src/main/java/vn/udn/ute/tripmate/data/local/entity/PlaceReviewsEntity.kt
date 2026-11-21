package vn.udn.ute.tripmate.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "place_reviews",
    foreignKeys = [
        ForeignKey(
            entity = PlacesEntity::class,
            parentColumns = ["place_id"],
            childColumns = ["place_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = UsersEntity::class,
            parentColumns = ["user_id"],
            childColumns = ["user_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["place_id"]),
        Index(value = ["user_id"])
    ]
)
data class PlaceReviewsEntity(

    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "review_id")
    val reviewId: Long = 0,

    @ColumnInfo(name = "place_id")
    val placeId: Long,

    @ColumnInfo(name = "user_id")
    val userId: Long,

    @ColumnInfo(name = "rating")
    val rating: Int,

    @ColumnInfo(name = "highlight_tags")
    val highlightTags: String = "",

    @ColumnInfo(name = "comment")
    val comment: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Long
)
