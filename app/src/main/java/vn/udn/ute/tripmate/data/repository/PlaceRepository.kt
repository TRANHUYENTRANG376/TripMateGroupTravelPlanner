package vn.udn.ute.tripmate.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import vn.udn.ute.tripmate.data.remote.firestore.FirestorePaths
import vn.udn.ute.tripmate.data.remote.firestore.WriteEvents.reportFailure
import vn.udn.ute.tripmate.data.remote.firestore.snapshotFlow
import vn.udn.ute.tripmate.data.remote.firestore.toFavoritePlace
import vn.udn.ute.tripmate.data.remote.firestore.toPlace
import vn.udn.ute.tripmate.data.remote.firestore.toPlaceReview
import vn.udn.ute.tripmate.model.Place
import vn.udn.ute.tripmate.model.PlaceCategory
import vn.udn.ute.tripmate.model.PlaceReview
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.toSearchKey

@OptIn(ExperimentalCoroutinesApi::class)
class PlaceRepository(
    private val auth: FirebaseAuth,
    private val db: () -> FirebaseFirestore
) {
    private val uid: String? get() = auth.currentUser?.uid

    suspend fun searchPlaces(query: String, destination: String?, category: PlaceCategory? = null): List<Place> {
        val key = query.toSearchKey()
        var q: Query = FirestorePaths.places(db())
        destinationVariants(destination)?.let { q = q.whereIn(FirestorePaths.FIELD_DESTINATION, it) }
        q = if (key.isEmpty()) {
            q.orderBy(FirestorePaths.FIELD_SEARCH_KEY)
        } else {
            q.orderBy(FirestorePaths.FIELD_SEARCH_KEY).startAt(key).endAt(key + PREFIX_END)
        }
        val places = withTimeout(Constants.NETWORK_TIMEOUT_MS) {
            q.limit(Constants.PLACE_SEARCH_LIMIT).get().await()
        }.documents.mapNotNull { it.toPlace() }
        return if (category == null) places else places.filter { it.category == category }
    }

    fun observePlace(placeId: String): Flow<Place?> =
        FirestorePaths.place(db(), placeId).snapshotFlow().map { it.toPlace() }

    suspend fun getPlace(placeId: String): Place? = FirestorePaths.place(db(), placeId).get().await().toPlace()

    fun observeReviews(placeId: String, limit: Long = REVIEW_DISPLAY_LIMIT): Flow<List<PlaceReview>> =
        FirestorePaths.reviews(db(), placeId)
            .orderBy(FIELD_CREATED_AT, Query.Direction.DESCENDING)
            .limit(limit)
            .snapshotFlow()
            .map { snap -> snap.documents.mapNotNull { it.toPlaceReview(placeId) } }

    fun observeMyReview(placeId: String): Flow<PlaceReview?> {
        val u = uid ?: return emptyFlow()
        return FirestorePaths.review(db(), placeId, u).snapshotFlow()
            .map { if (it.exists()) it.toPlaceReview(placeId) else null }
    }

    fun submitReview(
        placeId: String,
        rating: Int,
        highlightTags: List<String>,
        comment: String,
        authorName: String,
        authorAvatarUrl: String?
    ) {
        val u = uid ?: return
        require(rating in 1..5) { "Số sao phải từ 1 đến 5" }
        val text = comment.trim()
        require(text.length <= MAX_COMMENT_LENGTH) { "Nhận xét tối đa $MAX_COMMENT_LENGTH ký tự" }
        val data = mapOf(
            "rating" to rating,
            "highlightTags" to highlightTags,
            "comment" to text,
            "authorName" to authorName,
            "authorAvatarUrl" to authorAvatarUrl,
            FIELD_CREATED_AT to FieldValue.serverTimestamp()
        )
        FirestorePaths.review(db(), placeId, u).set(data).reportFailure("Đánh giá")
    }

    fun observeFavoriteIds(): Flow<Set<String>> {
        val u = uid ?: return emptyFlow()
        return FirestorePaths.favorites(db(), u).snapshotFlow().map { snap -> snap.documents.map { it.id }.toSet() }
    }

    fun observeFavoritePlaces(): Flow<List<Place>> {
        val u = uid ?: return emptyFlow()
        return FirestorePaths.favorites(db(), u).snapshotFlow()
            .map { snap -> snap.documents.mapNotNull { it.toFavoritePlace() }.sortedByDescending { it.savedAtMillis } }
            .mapLatest { favorites ->
                val ids = favorites.map { it.placeId }
                val byId = ids.chunked(WHERE_IN_CHUNK).flatMap { chunk ->
                    FirestorePaths.places(db()).whereIn(FieldPath.documentId(), chunk).get().await()
                        .documents.mapNotNull { it.toPlace() }
                }.associateBy { it.id }
                ids.mapNotNull { byId[it] }
            }
    }

    fun setFavorite(placeId: String, favorite: Boolean) {
        val u = uid ?: return
        val ref = FirestorePaths.favorite(db(), u, placeId)
        if (favorite) {
            ref.set(mapOf(FIELD_SAVED_AT to FieldValue.serverTimestamp())).reportFailure("Yêu thích")
        } else {
            ref.delete().reportFailure("Bỏ yêu thích")
        }
    }

    companion object {
        const val REVIEW_DISPLAY_LIMIT = 50L

        private const val PREFIX_END = ""
        private const val FIELD_CREATED_AT = "createdAt"
        private const val FIELD_SAVED_AT = "savedAt"
        private const val MAX_COMMENT_LENGTH = 1000
        private const val WHERE_IN_CHUNK = 10

        fun summarizeRating(
            ratings: List<Int>,
            limit: Long = REVIEW_DISPLAY_LIMIT,
            fallbackAvg: Double = 0.0,
            fallbackCount: Long = 0L
        ): RatingSummary {
            val valid = ratings.filter { it in 1..5 }
            if (valid.isEmpty()) {
                return RatingSummary(
                    average = if (fallbackCount > 0) fallbackAvg.coerceIn(0.0, 5.0) else 0.0,
                    count = fallbackCount.coerceAtLeast(0L),
                    isFromReviews = false,
                    isPartial = false
                )
            }
            val average = Math.round(valid.average() * 10) / 10.0
            return RatingSummary(average, valid.size.toLong(), isFromReviews = true, isPartial = ratings.size >= limit)
        }

        internal fun destinationVariants(destination: String?): List<String>? {
            val raw = destination?.trim().orEmpty()
            if (raw.isEmpty()) return null
            return listOf(raw, raw.toSearchKey()).distinct()
        }
    }
}

data class RatingSummary(
    val average: Double,
    val count: Long,
    val isFromReviews: Boolean,
    val isPartial: Boolean
)
