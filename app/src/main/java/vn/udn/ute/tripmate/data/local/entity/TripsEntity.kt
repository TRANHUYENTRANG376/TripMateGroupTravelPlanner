package vn.udn.ute.tripmate.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "trips",
    foreignKeys = [
        ForeignKey(
            entity = UsersEntity::class,
            parentColumns = ["user_id"],
            childColumns = ["created_by_id"],
            onDelete = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(value = ["trip_code"], unique = true),
        Index(value = ["created_by_id"])
    ]
)
data class TripsEntity(

    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "trip_id")
    val tripId: Long = 0,

    @ColumnInfo(name = "trip_code")
    val tripCode: String,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "destination")
    val destination: String,

    @ColumnInfo(name = "lodging_name")
    val lodgingName: String? = null,

    @ColumnInfo(name = "lodging_lat")
    val lodgingLat: Double? = null,

    @ColumnInfo(name = "lodging_lng")
    val lodgingLng: Double? = null,

    @ColumnInfo(name = "expected_member_count")
    val expectedMemberCount: Int = 1,

    @ColumnInfo(name = "total_budget")
    val totalBudget: Long = 0,

    @ColumnInfo(name = "start_date")
    val startDate: Long,

    @ColumnInfo(name = "end_date")
    val endDate: Long,

    @ColumnInfo(name = "pace_level")
    val paceLevel: String = "BALANCED",

    @ColumnInfo(name = "budget_tier")
    val budgetTier: String = "MODERATE",

    @ColumnInfo(name = "preferred_topics")
    val preferredTopics: String = "",

    @ColumnInfo(name = "cover_image_path")
    val coverImagePath: String? = null,

    @ColumnInfo(name = "status")
    val status: String = "PLANNING",

    @ColumnInfo(name = "created_by_id")
    val createdById: Long,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)
