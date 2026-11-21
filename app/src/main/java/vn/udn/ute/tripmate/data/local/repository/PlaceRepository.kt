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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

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
    private val appDatabase: AppDatabase? = null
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
        val placeIds = activities.mapNotNull { it.placeId }.distinct()
        val placesById =
            if (placeIds.isEmpty()) {
                emptyMap()
            } else {
                placesDao.getPlacesByIds(placeIds).associateBy { it.placeId }
            }
        return calculateRouteSummary(activities, placesById)
    }

    fun calculateRouteSummary(
        activities: List<TripActivitiesEntity>,
        placesById: Map<Long, PlacesEntity> = emptyMap()
    ): RouteSummary {
        if (activities.isEmpty()) return RouteSummary(0.0, 0, 0)
        val ordered =
            activities.sortedWith(
                compareBy<TripActivitiesEntity> { it.orderIndex }
                    .thenBy { it.startTimeMin }
                    .thenBy { it.activityId }
            )
        if (ordered.size == 1) return RouteSummary(0.0, 0, 1)

        var totalDistanceKm = 0.0
        var totalDurationMin = 0
        for (i in 1 until ordered.size) {
            val prev = ordered[i - 1]
            val curr = ordered[i]
            val prevPlace = prev.placeId?.let { placesById[it] }
            val currPlace = curr.placeId?.let { placesById[it] }
            val legDistanceKm =
                if (
                    prevPlace != null &&
                    currPlace != null &&
                    isValidCoordinate(prevPlace.latitude, prevPlace.longitude) &&
                    isValidCoordinate(currPlace.latitude, currPlace.longitude)
                ) {
                    haversineDistanceKm(
                        prevPlace.latitude,
                        prevPlace.longitude,
                        currPlace.latitude,
                        currPlace.longitude
                    )
                } else {
                    curr.distanceFromPrevKm.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
                }
            totalDistanceKm += legDistanceKm

            val explicitMin = curr.travelFromPrevMin.takeIf { it > 0 }
            totalDurationMin += explicitMin ?: estimateUrbanTravelMinutes(legDistanceKm)
        }

        return RouteSummary(
            totalDistanceKm = roundOneDecimal(totalDistanceKm),
            totalDurationMin = totalDurationMin,
            stopCount = ordered.size
        )
    }

    fun calculateRouteSummaryFromPlaces(
        places: List<PlacesEntity>,
        travelMinutesBetweenStops: List<Int> = emptyList()
    ): RouteSummary {
        if (places.isEmpty()) return RouteSummary(0.0, 0, 0)
        if (places.size == 1) return RouteSummary(0.0, 0, 1)

        var totalDistanceKm = 0.0
        var totalDurationMin = 0
        for (i in 1 until places.size) {
            val prev = places[i - 1]
            val curr = places[i]
            val legDistanceKm =
                if (
                    isValidCoordinate(prev.latitude, prev.longitude) &&
                    isValidCoordinate(curr.latitude, curr.longitude)
                ) {
                    haversineDistanceKm(prev.latitude, prev.longitude, curr.latitude, curr.longitude)
                } else {
                    0.0
                }
            totalDistanceKm += legDistanceKm

            val explicitMin = travelMinutesBetweenStops.getOrNull(i - 1)?.takeIf { it > 0 }
            totalDurationMin += explicitMin ?: estimateUrbanTravelMinutes(legDistanceKm)
        }

        return RouteSummary(
            totalDistanceKm = roundOneDecimal(totalDistanceKm),
            totalDurationMin = totalDurationMin,
            stopCount = places.size
        )
    }

    fun haversineDistanceKm(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        if (!isValidCoordinate(lat1, lon1) || !isValidCoordinate(lat2, lon2)) return 0.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val a = sin(dLat / 2.0).pow(2.0) + cos(rLat1) * cos(rLat2) * sin(dLon / 2.0).pow(2.0)
        val c = 2.0 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
        return EARTH_RADIUS_KM * c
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

    private suspend fun <T> runInTransaction(block: suspend () -> T): T {
        val db = appDatabase
        return if (db != null) {
            db.withTransaction { block() }
        } else {
            block()
        }
    }

    private fun isValidCoordinate(
        lat: Double,
        lng: Double
    ): Boolean =
        lat.isFinite() &&
                lng.isFinite() &&
                lat in -90.0..90.0 &&
                lng in -180.0..180.0 &&
                !(lat == 0.0 && lng == 0.0)

    private fun estimateUrbanTravelMinutes(distanceKm: Double): Int {
        if (!distanceKm.isFinite() || distanceKm <= 0.0) return 0
        return ((distanceKm / URBAN_SPEED_KMH) * 60.0).roundToInt().coerceAtLeast(1)
    }

    private fun roundOneDecimal(value: Double): Double = round(value * 10.0) / 10.0

    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_IN_PROGRESS = "IN_PROGRESS"
        const val STATUS_COMPLETED = "COMPLETED"
        const val STATUS_SKIPPED = "SKIPPED"

        private const val MIN_RATING = 1
        private const val MAX_RATING = 5
        private const val MINUTES_PER_DAY = 24 * 60
        private const val EARTH_RADIUS_KM = 6371.0
        private const val URBAN_SPEED_KMH = 30.0
    }
}
