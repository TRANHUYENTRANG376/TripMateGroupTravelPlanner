package vn.udn.ute.tripmate.data.local.repository

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import vn.udn.ute.tripmate.data.local.AppDatabase
import vn.udn.ute.tripmate.data.local.dao.FavoritePlacesDao
import vn.udn.ute.tripmate.data.local.dao.PlaceImagesDao
import vn.udn.ute.tripmate.data.local.dao.PlaceReviewsDao
import vn.udn.ute.tripmate.data.local.dao.PlacesDao
import vn.udn.ute.tripmate.data.local.dao.TripActivitiesDao
import vn.udn.ute.tripmate.data.local.entity.FavoritePlacesEntity
import vn.udn.ute.tripmate.data.local.entity.PlaceImagesEntity
import vn.udn.ute.tripmate.data.local.entity.PlaceReviewsEntity
import vn.udn.ute.tripmate.data.local.entity.PlacesEntity
import vn.udn.ute.tripmate.data.local.entity.TripActivitiesEntity
import kotlin.math.round

data class RouteSummary(
    val totalDistanceKm: Double,
    val totalDurationMin: Int,
    val stopCount: Int
)

class PlaceRepository(
    private val placesDao: PlacesDao,
    private val placeImagesDao: PlaceImagesDao,
    private val favoritePlacesDao: FavoritePlacesDao,
    private val placeReviewsDao: PlaceReviewsDao,
    private val tripActivitiesDao: TripActivitiesDao,
    private val appDatabase: AppDatabase
) {
    constructor(appDatabase: AppDatabase) : this(
        placesDao = appDatabase.placesDao(),
        placeImagesDao = appDatabase.placeImagesDao(),
        favoritePlacesDao = appDatabase.favoritePlacesDao(),
        placeReviewsDao = appDatabase.placeReviewsDao(),
        tripActivitiesDao = appDatabase.tripActivitiesDao(),
        appDatabase = appDatabase
    )

    fun observeActivitiesByDay(
        tripId: Long,
        dayNumber: Int
    ): Flow<List<TripActivitiesEntity>> {
        require(tripId > 0L)
        require(dayNumber > 0)
        return tripActivitiesDao.getActivitiesByDay(tripId, dayNumber)
    }

    fun observeAllActivities(tripId: Long): Flow<List<TripActivitiesEntity>> {
        require(tripId > 0L)
        return tripActivitiesDao.getActivitiesByTrip(tripId)
    }

    suspend fun getActivityById(activityId: Long): TripActivitiesEntity? {
        require(activityId > 0L)
        return tripActivitiesDao.getActivityById(activityId)
    }

    suspend fun addActivity(activity: TripActivitiesEntity): Long {
        require(activity.tripId > 0L)
        require(activity.dayIndex > 0)
        require(activity.title.isNotBlank())
        require(activity.startTimeMin in 0 until MINUTES_PER_DAY)
        require(activity.endTimeMin in 0 until MINUTES_PER_DAY)

        val now = System.currentTimeMillis()
        return runInTransaction {
            val existing = tripActivitiesDao.getActivitiesByDayOnce(activity.tripId, activity.dayIndex)
            val targetOrder =
                if (activity.orderIndex > 0) {
                    activity.orderIndex
                } else {
                    (existing.maxOfOrNull { it.orderIndex } ?: 0) + 1
                }
            val toInsert =
                activity.copy(
                    activityId = 0L,
                    title = activity.title.trim(),
                    location = activity.location.trim(),
                    orderIndex = targetOrder,
                    updatedAt = now
                )
            val newId = tripActivitiesDao.insertActivity(toInsert)
            normalizeDayOrder(activity.tripId, activity.dayIndex, prioritizedActivityId = newId, updatedAt = now)
            newId
        }
    }

    suspend fun updateActivity(activity: TripActivitiesEntity) {
        require(activity.activityId > 0L)
        require(activity.tripId > 0L)
        require(activity.dayIndex > 0)
        require(activity.title.isNotBlank())
        require(activity.startTimeMin in 0 until MINUTES_PER_DAY)
        require(activity.endTimeMin in 0 until MINUTES_PER_DAY)

        val previous = tripActivitiesDao.getActivityById(activity.activityId)
        val now = System.currentTimeMillis()
        val toUpdate =
            activity.copy(
                title = activity.title.trim(),
                location = activity.location.trim(),
                orderIndex = activity.orderIndex.coerceAtLeast(1),
                updatedAt = now
            )

        runInTransaction {
            tripActivitiesDao.updateActivity(toUpdate)
            if (previous != null && previous.tripId == toUpdate.tripId && previous.dayIndex != toUpdate.dayIndex) {
                normalizeDayOrder(previous.tripId, previous.dayIndex, updatedAt = now)
            }
            val prioritize = if (previous?.orderIndex != toUpdate.orderIndex) toUpdate.activityId else null
            normalizeDayOrder(toUpdate.tripId, toUpdate.dayIndex, prioritizedActivityId = prioritize, updatedAt = now)
        }
    }

    suspend fun deleteActivity(activityId: Long) {
        require(activityId > 0L)
        val existing = tripActivitiesDao.getActivityById(activityId) ?: return
        deleteActivity(existing)
    }

    suspend fun deleteActivity(activity: TripActivitiesEntity) {
        require(activity.activityId > 0L)
        require(activity.tripId > 0L)
        require(activity.dayIndex > 0)

        val now = System.currentTimeMillis()
        runInTransaction {
            tripActivitiesDao.deleteActivity(activity.activityId)
            normalizeDayOrder(activity.tripId, activity.dayIndex, updatedAt = now)
        }
    }

    suspend fun updateActivityStatus(
        activityId: Long,
        status: String
    ) {
        require(activityId > 0L)
        require(status.isNotBlank())
        tripActivitiesDao.updateActivityStatus(activityId, status.trim(), System.currentTimeMillis())
    }

    suspend fun toggleActivityCompleted(
        activityId: Long,
        completed: Boolean? = null
    ): String {
        require(activityId > 0L)
        val existing =
            tripActivitiesDao.getActivityById(activityId)
                ?: throw IllegalArgumentException("Activity not found: $activityId")
        val targetCompleted = completed ?: (existing.status != STATUS_COMPLETED)
        val newStatus = if (targetCompleted) STATUS_COMPLETED else STATUS_PENDING
        tripActivitiesDao.updateActivityStatus(activityId, newStatus, System.currentTimeMillis())
        return newStatus
    }

    suspend fun reorderActivities(
        tripId: Long,
        dayNumber: Int,
        orderedActivityIds: List<Long>? = null
    ) {
        require(tripId > 0L)
        require(dayNumber > 0)
        val now = System.currentTimeMillis()
        runInTransaction {
            val current = tripActivitiesDao.getActivitiesByDayOnce(tripId, dayNumber)
            if (current.isEmpty()) return@runInTransaction
            val reordered =
                if (orderedActivityIds.isNullOrEmpty()) {
                    current.sortedWith(
                        compareBy<TripActivitiesEntity> { it.orderIndex }
                            .thenBy { it.startTimeMin }
                            .thenBy { it.activityId }
                    )
                } else {
                    val byId = current.associateBy { it.activityId }
                    val specified = orderedActivityIds.distinct().mapNotNull { byId[it] }
                    val specifiedIds = specified.mapTo(HashSet()) { it.activityId }
                    val remaining =
                        current
                            .filterNot { it.activityId in specifiedIds }
                            .sortedWith(
                                compareBy<TripActivitiesEntity> { it.orderIndex }
                                    .thenBy { it.startTimeMin }
                                    .thenBy { it.activityId }
                            )
                    specified + remaining
                }
            reordered.forEachIndexed { index, item ->
                val expectedOrder = index + 1
                if (item.orderIndex != expectedOrder) {
                    tripActivitiesDao.updateActivityOrder(item.activityId, expectedOrder, now)
                }
            }
        }
    }

    fun observeAllPlaces(): Flow<List<PlacesEntity>> = placesDao.getAllPlaces()

    fun observePlacesByCategory(category: String): Flow<List<PlacesEntity>> {
        val normalized = category.trim()
        return if (normalized.isEmpty()) {
            placesDao.getAllPlaces()
        } else {
            placesDao.getPlacesByCategory(normalized)
        }
    }

    fun searchPlaces(
        keyword: String,
        category: String? = null
    ): Flow<List<PlacesEntity>> {
        val cleanKeyword = keyword.trim()
        val cleanCategory = category?.trim()?.takeIf { it.isNotEmpty() }
        return when {
            cleanKeyword.isEmpty() && cleanCategory == null -> placesDao.getAllPlaces()
            cleanKeyword.isEmpty() && cleanCategory != null -> placesDao.getPlacesByCategory(cleanCategory)
            cleanKeyword.isNotEmpty() && cleanCategory == null -> placesDao.searchPlaces(cleanKeyword)
            else -> placesDao.searchPlacesByCategory(cleanKeyword, cleanCategory!!)
        }
    }

    suspend fun getPlaceById(placeId: Long): PlacesEntity? {
        require(placeId > 0L)
        return placesDao.getPlaceById(placeId)
    }

    fun observePlaceById(placeId: Long): Flow<PlacesEntity?> {
        require(placeId > 0L)
        return placesDao.observePlaceById(placeId)
    }

    fun observeImagesByPlace(placeId: Long): Flow<List<PlaceImagesEntity>> {
        require(placeId > 0L)
        return placeImagesDao.getImagesByPlace(placeId)
    }

    suspend fun getImagesByPlaceOnce(placeId: Long): List<PlaceImagesEntity> {
        require(placeId > 0L)
        return placeImagesDao.getImagesByPlaceOnce(placeId)
    }

    fun observeFavoritePlaces(userId: Long): Flow<List<PlacesEntity>> {
        require(userId > 0L)
        return favoritePlacesDao.getFavoritePlaces(userId)
    }

    fun observeIsFavorite(
        userId: Long,
        placeId: Long
    ): Flow<Boolean> {
        require(userId > 0L)
        require(placeId > 0L)
        return favoritePlacesDao.observeIsFavorite(userId, placeId)
    }

    fun observeFavoriteCount(userId: Long): Flow<Int> {
        require(userId > 0L)
        return favoritePlacesDao.observeFavoriteCount(userId)
    }

    suspend fun isFavorite(
        userId: Long,
        placeId: Long
    ): Boolean {
        require(userId > 0L)
        require(placeId > 0L)
        return favoritePlacesDao.isFavorite(userId, placeId)
    }

    suspend fun toggleFavorite(
        userId: Long,
        placeId: Long
    ): Boolean {
        require(userId > 0L)
        require(placeId > 0L)
        return runInTransaction {
            if (favoritePlacesDao.isFavorite(userId, placeId)) {
                favoritePlacesDao.removeFavorite(userId, placeId)
                false
            } else {
                favoritePlacesDao.addFavorite(
                    FavoritePlacesEntity(
                        userId = userId,
                        placeId = placeId,
                        savedAt = System.currentTimeMillis()
                    )
                )
                true
            }
        }
    }

    fun observeReviewsByPlace(placeId: Long): Flow<List<PlaceReviewsEntity>> {
        require(placeId > 0L)
        return placeReviewsDao.getReviewsByPlace(placeId)
    }

    suspend fun addReview(review: PlaceReviewsEntity): Long {
        require(review.placeId > 0L)
        require(review.userId > 0L)
        require(review.rating in MIN_RATING..MAX_RATING)
        require(review.comment.isNotBlank())

        val sanitized =
            review.copy(
                reviewId = 0L,
                highlightTags = review.highlightTags.trim(),
                comment = review.comment.trim(),
                createdAt = if (review.createdAt > 0L) review.createdAt else System.currentTimeMillis()
            )

        return runInTransaction {
            val insertedId = placeReviewsDao.insertReview(sanitized)
            recalculatePlaceRating(sanitized.placeId)
            insertedId
        }
    }

    suspend fun addReview(
        placeId: Long,
        userId: Long,
        rating: Int,
        comment: String,
        highlightTags: String = ""
    ): Long =
        addReview(
            PlaceReviewsEntity(
                placeId = placeId,
                userId = userId,
                rating = rating,
                highlightTags = highlightTags,
                comment = comment,
                createdAt = System.currentTimeMillis()
            )
        )

    suspend fun deleteReview(
        reviewId: Long,
        placeId: Long? = null
    ) {
        require(reviewId > 0L)
        runInTransaction {
            val targetPlaceId = placeId ?: placeReviewsDao.getReviewById(reviewId)?.placeId
            placeReviewsDao.deleteReview(reviewId)
            if (targetPlaceId != null && targetPlaceId > 0L) {
                recalculatePlaceRating(targetPlaceId)
            }
        }
    }

    suspend fun getRouteSummaryForDay(
        tripId: Long,
        dayNumber: Int
    ): RouteSummary {
        require(tripId > 0L)
        require(dayNumber > 0)
        val activities = tripActivitiesDao.getActivitiesByDayOnce(tripId, dayNumber)
        if (activities.size <= 1) {
            return RouteSummary(0.0, 0, activities.size)
        }
        val totalDistanceKm = roundOneDecimal(tripActivitiesDao.getTotalDistanceForDay(tripId, dayNumber))
        val totalDurationMin = tripActivitiesDao.getTotalTravelTimeForDay(tripId, dayNumber)
        return RouteSummary(
            totalDistanceKm = totalDistanceKm,
            totalDurationMin = totalDurationMin,
            stopCount = activities.size
        )
    }

    private suspend fun normalizeDayOrder(
        tripId: Long,
        dayIndex: Int,
        prioritizedActivityId: Long? = null,
        updatedAt: Long
    ) {
        val current = tripActivitiesDao.getActivitiesByDayOnce(tripId, dayIndex)
        if (current.isEmpty()) return
        val sorted =
            current.sortedWith(
                compareBy<TripActivitiesEntity> { it.orderIndex }
                    .thenBy { if (prioritizedActivityId != null && it.activityId == prioritizedActivityId) 0 else 1 }
                    .thenBy { it.startTimeMin }
                    .thenBy { it.activityId }
            )
        sorted.forEachIndexed { index, item ->
            val expectedOrder = index + 1
            if (item.orderIndex != expectedOrder) {
                tripActivitiesDao.updateActivityOrder(item.activityId, expectedOrder, updatedAt)
            }
        }
    }

    private suspend fun recalculatePlaceRating(placeId: Long) {
        val reviews = placeReviewsDao.getReviewsByPlaceOnce(placeId)
        val reviewCount = reviews.size
        val ratingAvg =
            if (reviewCount == 0) {
                0.0
            } else {
                roundOneDecimal(reviews.sumOf { it.rating }.toDouble() / reviewCount)
            }
        placesDao.updatePlaceRatingStats(placeId, ratingAvg, reviewCount)
    }

    private suspend fun <T> runInTransaction(block: suspend () -> T): T = appDatabase.withTransaction { block() }

    private fun roundOneDecimal(value: Double): Double = round(value * 10.0) / 10.0

    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_IN_PROGRESS = "IN_PROGRESS"
        const val STATUS_COMPLETED = "COMPLETED"
        const val STATUS_SKIPPED = "SKIPPED"

        private const val MIN_RATING = 1
        private const val MAX_RATING = 5
        private const val MINUTES_PER_DAY = 24 * 60
    }
}
