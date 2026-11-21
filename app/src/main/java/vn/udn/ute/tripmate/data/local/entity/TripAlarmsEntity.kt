package vn.udn.ute.tripmate.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "trip_alarms",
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
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["trip_id", "user_id", "day_index"], unique = true),
        Index(value = ["trip_id"]),
        Index(value = ["user_id"])
    ]
)
data class TripAlarmsEntity(

    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "alarm_id")
    val alarmId: Long = 0,

    @ColumnInfo(name = "trip_id")
    val tripId: Long,

    @ColumnInfo(name = "user_id")
    val userId: Long,

    @ColumnInfo(name = "day_index")
    val dayIndex: Int,

    @ColumnInfo(name = "alarm_date")
    val alarmDate: Long,

    @ColumnInfo(name = "wake_up_time_min")
    val wakeUpTimeMin: Int,

    @ColumnInfo(name = "depart_time_min")
    val departTimeMin: Int,

    @ColumnInfo(name = "first_activity_title")
    val firstActivityTitle: String,

    @ColumnInfo(name = "is_manual")
    val isManual: Boolean = false,

    @ColumnInfo(name = "is_enabled")
    val isEnabled: Boolean = true
)
