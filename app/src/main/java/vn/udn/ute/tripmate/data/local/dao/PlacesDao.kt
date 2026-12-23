package vn.udn.ute.tripmate.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import vn.udn.ute.tripmate.data.local.entity.PlacesEntity

@Dao
interface PlacesDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPlace(place: PlacesEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPlaces(places: List<PlacesEntity>)

    @Update
    suspend fun updatePlace(place: PlacesEntity)

    @Query("SELECT * FROM places WHERE place_id = :placeId LIMIT 1")
    suspend fun getPlaceById(placeId: Long): PlacesEntity?

    @Query("SELECT * FROM places ORDER BY name ASC")
    fun getAllPlaces(): Flow<List<PlacesEntity>>

    @Query(
        """
        SELECT * FROM places
        WHERE category = :category
        ORDER BY rating_avg DESC
    """,
    )
    fun getPlacesByCategory(category: String): Flow<List<PlacesEntity>>

    @Query(
        """
        SELECT * FROM places
        WHERE name LIKE '%' || :keyword || '%'
        OR address LIKE '%' || :keyword || '%'
        ORDER BY name ASC
    """,
    )
    fun searchPlaces(keyword: String): Flow<List<PlacesEntity>>

    @Query("DELETE FROM places WHERE place_id = :placeId")
    suspend fun deletePlace(placeId: Long)

    @Query("SELECT * FROM places WHERE place_id = :placeId LIMIT 1")
    fun observePlaceById(placeId: Long): Flow<PlacesEntity?>

    @Query("SELECT * FROM places WHERE place_id IN (:placeIds)")
    suspend fun getPlacesByIds(placeIds: List<Long>): List<PlacesEntity>

    @Query(
        """
        SELECT * FROM places
        WHERE category = :category
        AND (name LIKE '%' || :keyword || '%' OR address LIKE '%' || :keyword || '%')
        ORDER BY rating_avg DESC, name ASC
    """,
    )
    fun searchPlacesByCategory(
        keyword: String,
        category: String,
    ): Flow<List<PlacesEntity>>

    @Query(
        """
        UPDATE places
        SET rating_avg = :ratingAvg, review_count = :reviewCount
        WHERE place_id = :placeId
    """,
    )
    suspend fun updatePlaceRatingStats(
        placeId: Long,
        ratingAvg: Double,
        reviewCount: Int,
    )
}
