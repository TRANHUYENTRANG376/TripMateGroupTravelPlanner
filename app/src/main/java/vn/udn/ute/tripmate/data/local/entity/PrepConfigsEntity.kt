package vn.udn.ute.tripmate.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "prep_configs",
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
        Index(value = ["trip_id", "user_id"], unique = true),
        Index(value = ["trip_id"]),
        Index(value = ["user_id"])
    ]
)
data class PrepConfigsEntity(

    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "prep_config_id")
    val prepConfigId: Long = 0,

    @ColumnInfo(name = "trip_id")
    val tripId: Long,

    @ColumnInfo(name = "user_id")
    val userId: Long,

    @ColumnInfo(name = "speed_mode")
    val speedMode: String = "NORMAL",

    @ColumnInfo(name = "hygiene_min")
    val hygieneMin: Int = 25,

    @ColumnInfo(name = "outfit_min")
    val outfitMin: Int = 20,

    @ColumnInfo(name = "breakfast_min")
    val breakfastMin: Int = 30,

    @ColumnInfo(name = "buffer_min")
    val bufferMin: Int = 15,

    @ColumnInfo(name = "auto_alarm_enabled")
    val autoAlarmEnabled: Boolean = true,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)
