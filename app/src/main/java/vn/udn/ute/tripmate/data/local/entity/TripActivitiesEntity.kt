package vn.udn.ute.tripmate.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "trip_activities",
    foreignKeys = [
        ForeignKey(
            entity = TripsEntity::class,
            parentColumns = ["trip_id"],
            childColumns = ["trip_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = PlacesEntity::class,
            parentColumns = ["place_id"],
            childColumns = ["place_id"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["trip_id", "day_index", "order_index"]),
        Index(value = ["place_id"])
    ]
)
data class TripActivitiesEntity(

    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "activity_id")
    val activityId: Long = 0,

    @ColumnInfo(name = "trip_id")
    val tripId: Long,

    @ColumnInfo(name = "place_id")
    val placeId: Long? = null,

    @ColumnInfo(name = "day_index")
    val dayIndex: Int = 1,

    @ColumnInfo(name = "order_index")
    val orderIndex: Int = 1,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "category")
    val category: String,

    @ColumnInfo(name = "location")
    val location: String,

    @ColumnInfo(name = "start_time_min")
    val startTimeMin: Int,

    @ColumnInfo(name = "end_time_min")
    val endTimeMin: Int,

    @ColumnInfo(name = "transport_mode")
    val transportMode: String? = null,

    @ColumnInfo(name = "travel_from_prev_min")
    val travelFromPrevMin: Int = 0,

    @ColumnInfo(name = "distance_from_prev_km")
    val distanceFromPrevKm: Double = 0.0,

    @ColumnInfo(name = "cost_estimate")
    val costEstimate: Long = 0,

    @ColumnInfo(name = "note")
    val note: String? = null,

    @ColumnInfo(name = "status")
    val status: String = "PENDING",

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)
