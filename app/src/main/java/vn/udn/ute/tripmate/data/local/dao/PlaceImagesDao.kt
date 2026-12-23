package vn.udn.ute.tripmate.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import vn.udn.ute.tripmate.data.local.entity.PlaceImagesEntity

@Dao
interface PlaceImagesDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertImage(image: PlaceImagesEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertImages(images: List<PlaceImagesEntity>)

    @Update
    suspend fun updateImage(image: PlaceImagesEntity)

    @Query(
        """
        SELECT * FROM place_images
        WHERE place_id = :placeId
        ORDER BY sort_order ASC
    """,
    )
    fun getImagesByPlace(placeId: Long): Flow<List<PlaceImagesEntity>>

    @Query("DELETE FROM place_images WHERE image_id = :imageId")
    suspend fun deleteImage(imageId: Long)

    @Query("DELETE FROM place_images WHERE place_id = :placeId")
    suspend fun deleteImagesByPlace(placeId: Long)

    @Query(
        """
        SELECT * FROM place_images
        WHERE place_id = :placeId
        ORDER BY sort_order ASC
    """,
    )
    suspend fun getImagesByPlaceOnce(placeId: Long): List<PlaceImagesEntity>
}
