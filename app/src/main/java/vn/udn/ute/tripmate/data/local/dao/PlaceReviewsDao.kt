package vn.udn.ute.tripmate.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import vn.udn.ute.tripmate.data.local.entity.PlaceReviewsEntity

@Dao
interface PlaceReviewsDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertReview(review: PlaceReviewsEntity): Long

    @Update
    suspend fun updateReview(review: PlaceReviewsEntity)

    @Query(
        """
        SELECT * FROM place_reviews
        WHERE place_id = :placeId
        ORDER BY created_at DESC
    """,
    )
    fun getReviewsByPlace(placeId: Long): Flow<List<PlaceReviewsEntity>>

    @Query(
        """
        SELECT * FROM place_reviews
        WHERE user_id = :userId
        ORDER BY created_at DESC
    """,
    )
    fun getReviewsByUser(userId: Long): Flow<List<PlaceReviewsEntity>>

    @Query("DELETE FROM place_reviews WHERE review_id = :reviewId")
    suspend fun deleteReview(reviewId: Long)

    @Query(
        """
        SELECT AVG(rating) FROM place_reviews
        WHERE place_id = :placeId
    """,
    )
    suspend fun getAverageRating(placeId: Long): Double?

    @Query(
        """
        SELECT * FROM place_reviews
        WHERE place_id = :placeId
        ORDER BY created_at DESC
    """,
    )
    suspend fun getReviewsByPlaceOnce(placeId: Long): List<PlaceReviewsEntity>

    @Query(
        """
        SELECT COUNT(*) FROM place_reviews
        WHERE place_id = :placeId
    """,
    )
    suspend fun getReviewCountByPlace(placeId: Long): Int

    @Query("SELECT * FROM place_reviews WHERE review_id = :reviewId LIMIT 1")
    suspend fun getReviewById(reviewId: Long): PlaceReviewsEntity?
}
