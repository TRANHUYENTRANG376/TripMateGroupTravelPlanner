package vn.udn.ute.tripmate.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "places",
    indices = [
        Index(value = ["name"]),
        Index(value = ["category"])
    ]
)
data class PlacesEntity(

    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "place_id")
    val placeId: Long = 0,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "address")
    val address: String,

    @ColumnInfo(name = "category")
    val category: String,

    @ColumnInfo(name = "latitude")
    val latitude: Double,

    @ColumnInfo(name = "longitude")
    val longitude: Double,

    @ColumnInfo(name = "open_hours")
    val openHours: String,

    @ColumnInfo(name = "suggested_duration_min")
    val suggestedDurationMin: Int = 120,

    @ColumnInfo(name = "ticket_price")
    val ticketPrice: Long = 0,

    @ColumnInfo(name = "rating_avg")
    val ratingAvg: Double = 0.0,

    @ColumnInfo(name = "review_count")
    val reviewCount: Int = 0,

    @ColumnInfo(name = "highlights_note")
    val highlightsNote: String = ""
)
