package vn.udn.ute.tripmate.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "place_images",
    foreignKeys = [
        ForeignKey(
            entity = PlacesEntity::class,
            parentColumns = ["place_id"],
            childColumns = ["place_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["place_id"]),
    ],
)
data class PlaceImagesEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "image_id")
    val imageId: Long = 0,
    @ColumnInfo(name = "place_id")
    val placeId: Long,
    @ColumnInfo(name = "image_res_or_path")
    val imageResOrPath: String,
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int = 0,
)
