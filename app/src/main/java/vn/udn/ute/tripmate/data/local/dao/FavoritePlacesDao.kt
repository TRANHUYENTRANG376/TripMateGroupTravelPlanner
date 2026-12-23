package vn.udn.ute.tripmate.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import vn.udn.ute.tripmate.data.local.entity.FavoritePlacesEntity

@Dao
interface FavoritePlacesDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addFavorite(favorite: FavoritePlacesEntity): Long

    @Query(
        """
        SELECT p.* FROM places p
        INNER JOIN favorite_places f ON p.place_id = f.place_id
        WHERE f.user_id = :userId
        ORDER BY f.saved_at DESC
    """,
    )
    fun getFavoritePlaces(userId: Long): Flow<List<vn.udn.ute.tripmate.data.local.entity.PlacesEntity>>

    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM favorite_places
            WHERE user_id = :userId AND place_id = :placeId
        )
    """,
    )
    suspend fun isFavorite(
        userId: Long,
        placeId: Long,
    ): Boolean

    @Query(
        """
        DELETE FROM favorite_places
        WHERE user_id = :userId AND place_id = :placeId
    """,
    )
    suspend fun removeFavorite(
        userId: Long,
        placeId: Long,
    )

    @Query("DELETE FROM favorite_places WHERE user_id = :userId")
    suspend fun clearFavorites(userId: Long)

    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM favorite_places
            WHERE user_id = :userId AND place_id = :placeId
        )
    """,
    )
    fun observeIsFavorite(
        userId: Long,
        placeId: Long,
    ): Flow<Boolean>

    @Query("SELECT COUNT(*) FROM favorite_places WHERE user_id = :userId")
    fun observeFavoriteCount(userId: Long): Flow<Int>
}
