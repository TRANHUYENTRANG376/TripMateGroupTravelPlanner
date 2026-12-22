package vn.udn.ute.tripmate.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
import vn.udn.ute.tripmate.utils.PlaceSearchMatch
import vn.udn.ute.tripmate.utils.toSearchKey
import java.text.Normalizer
import java.util.Locale

/**
 * Địa điểm, đánh giá, yêu thích (K-02, K-09; BAO_CAO Mục 4.11; DAC_TA_V7 Mục 5.1).
 * places là chỉ đọc với client. Client KHÔNG ghi ratingAvg/reviewCount: chỉ ghi places/{pid}/reviews/{uid}.
 * Gói Spark không có Cloud Functions nên điểm hiển thị tính ở client từ tối đa REVIEW_DISPLAY_LIMIT đánh giá
 * mới nhất (summarizeRating); ratingAvg/reviewCount có sẵn trên places chỉ dùng làm dự phòng.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaceRepository(
    private val auth: FirebaseAuth,
    private val db: () -> FirebaseFirestore,
) {
    private val uid: String? get() = auth.currentUser?.uid

    /**
     * Tìm theo tiền tố searchKey (toSearchKey: bỏ dấu, đ→d, gộp khoảng trắng), limit(20) (K-09, TC-17).
     * destination lọc bằng whereIn trên dạng gốc, dạng Unicode NFC và dạng toSearchKey, để dữ liệu lưu "Đà Nẵng" hay
     * "da nang" đều khớp; dùng chỉ mục (destination, searchKey). Lọc category ngay trong truy vấn, cần chỉ mục
     * (category, destination, searchKey) hoặc (category, searchKey) trong firestore.indexes.json.
     *
     * Khi lọc theo điểm đến mà không có kết quả, thử thêm (chỉ đọc, miễn phí trong hạn mức Spark):
     * 1. Từ khóa nằm giữa tên ("xuân hương" ra "Hồ Xuân Hương"): đọc tối đa SEARCH_SCAN_LIMIT địa điểm của điểm đến
     *    rồi lọc ở máy.
     * 2. Điểm đến gõ khác dạng ("Da Lat", "TP. Đà Lạt", "Đà Lạt, Lâm Đồng"): tìm không lọc điểm đến rồi so điểm đến
     *    ở máy bằng PlaceSearchMatch.
     * Cần mạng thì bọc withTimeout 15 giây; mất mạng Firestore trả từ cache.
     */
    suspend fun searchPlaces(
        query: String,
        destination: String?,
        category: PlaceCategory? = null,
    ): List<Place> {
        val key = query.toSearchKey()
        val variants = destinationVariants(destination)
        // Lọc loại TRƯỚC limit, nếu không thì loại ít gặp có thể rơi ngoài 20 kết quả đầu.
        val primary = fetch(byPrefix(filtered(variants, category), key).limit(Constants.PLACE_SEARCH_LIMIT))
        if (primary.isNotEmpty() || variants == null) return primary

        // Gõ đúng tên điểm đến của chuyến ("Hà nội" khi chuyến đi Hà Nội) thì liệt kê địa điểm của điểm đó.
        if (key.isNotEmpty() && PlaceSearchMatch.destinationMatches(destination.orEmpty(), query)) {
            val all = fetch(byPrefix(filtered(variants, category), "").limit(Constants.PLACE_SEARCH_LIMIT))
            if (all.isNotEmpty()) return all
        }

        if (key.isNotEmpty()) {
            val inName =
                fetch(filtered(variants, category).limit(SEARCH_SCAN_LIMIT))
                    .filter { PlaceSearchMatch.nameMatches(it.name, it.searchKey, key) }
                    .sortedBy { it.searchKey }
            if (inName.isNotEmpty()) return inName.take(Constants.PLACE_SEARCH_LIMIT.toInt())
        }

        val wanted = destination.orEmpty()
        val anywhere =
            fetch(byPrefix(filtered(null, null), key).limit(SEARCH_SCAN_LIMIT))
                .filter { category == null || it.category == category }
        val loose = anywhere.filter { PlaceSearchMatch.destinationMatches(it.destination, wanted) }
        if (loose.isNotEmpty()) return loose.take(Constants.PLACE_SEARCH_LIMIT.toInt())
        // Điểm đến của chuyến không có kết quả: tìm trên mọi địa điểm để ô tìm kiếm luôn tìm được.
        if (anywhere.isNotEmpty() || key.isEmpty()) return anywhere.take(Constants.PLACE_SEARCH_LIMIT.toInt())

        // 3. Cả điểm đến lẫn từ khóa đều gõ khác dạng ("xuan huong" trong chuyến "Đà lạt"): đọc tối đa
        //    SEARCH_WIDE_LIMIT địa điểm rồi lọc cả hai ở máy. Chỉ chạy khi mọi bước trước đều rỗng.
        return fetch(filtered(null, null).limit(SEARCH_WIDE_LIMIT))
            .asSequence()
            .filter { category == null || it.category == category }
            .filter { PlaceSearchMatch.nameMatches(it.name, it.searchKey, key) }
            .sortedBy { it.searchKey }
            .take(Constants.PLACE_SEARCH_LIMIT.toInt())
            .toList()
    }

    private fun filtered(
        variants: List<String>?,
        category: PlaceCategory?,
    ): Query {
        var q: Query = FirestorePaths.places(db())
        variants?.let { q = q.whereIn(FirestorePaths.FIELD_DESTINATION, it) }
        category?.let { q = q.whereEqualTo(FIELD_CATEGORY, it.name) }
        return q
    }

    private fun byPrefix(
        q: Query,
        key: String,
    ): Query =
        if (key.isEmpty()) {
            q.orderBy(FirestorePaths.FIELD_SEARCH_KEY)
        } else {
            q.orderBy(FirestorePaths.FIELD_SEARCH_KEY).startAt(key).endAt(key + PREFIX_END)
        }

    private suspend fun fetch(q: Query): List<Place> =
        withTimeout(Constants.NETWORK_TIMEOUT_MS) { q.get().await() }.documents.mapNotNull { it.toPlace() }

    fun observePlace(placeId: String): Flow<Place?> = FirestorePaths.place(db(), placeId).snapshotFlow().map { it.toPlace() }

    suspend fun getPlace(placeId: String): Place? =
        FirestorePaths
            .place(db(), placeId)
            .get()
            .await()
            .toPlace()

    /** Mới nhất trước, tối đa limit đánh giá (chỉ mục đơn trường createdAt có sẵn). */
    fun observeReviews(
        placeId: String,
        limit: Long = REVIEW_DISPLAY_LIMIT,
    ): Flow<List<PlaceReview>> =
        FirestorePaths
            .reviews(db(), placeId)
            .orderBy(FIELD_CREATED_AT, Query.Direction.DESCENDING)
            .limit(limit)
            .snapshotFlow()
            .map { snap -> snap.documents.mapNotNull { it.toPlaceReview(placeId) }.filterNot { it.hidden } }

    fun observeMyReview(placeId: String): Flow<PlaceReview?> {
        val u = uid ?: return emptyFlow()
        return FirestorePaths
            .review(db(), placeId, u)
            .snapshotFlow()
            .map { if (it.exists()) it.toPlaceReview(placeId) else null }
    }

    /**
     * Mỗi người một đánh giá (ID = uid). Rules kiểm tra rating 1..5 và comment ≤ 1000 ký tự.
     * Sửa đánh giá cũ (isEdit) thì giữ nguyên createdAt để thứ tự "mới nhất" không nhảy, chỉ cập nhật updatedAt.
     * Không await; không ghi ratingAvg/reviewCount (điểm hiển thị tính bằng summarizeRating).
     */
    fun submitReview(
        placeId: String,
        rating: Int,
        highlightTags: List<String>,
        comment: String,
        authorName: String,
        authorAvatarUrl: String?,
        isEdit: Boolean = false,
    ) {
        val u = uid ?: return
        require(rating in 1..5) { "Số sao phải từ 1 đến 5" }
        val text = comment.trim()
        require(text.length <= MAX_COMMENT_LENGTH) { "Nhận xét tối đa $MAX_COMMENT_LENGTH ký tự" }
        val data =
            reviewPayload(
                rating = rating,
                highlightTags = highlightTags,
                comment = text,
                authorName = authorName,
                authorAvatarUrl = authorAvatarUrl,
                isEdit = isEdit,
                serverTime = FieldValue.serverTimestamp(),
            )
        val ref = FirestorePaths.review(db(), placeId, u)
        if (isEdit) {
            ref.set(data, SetOptions.merge()).reportFailure("Sửa đánh giá")
        } else {
            ref.set(data).reportFailure("Đánh giá")
        }
    }

    /** Chủ đánh giá bị ẩn gửi khiếu nại; Rules chỉ cho đổi đúng trường appeal. */
    fun appealReview(
        placeId: String,
        text: String,
    ) {
        val u = uid ?: return
        val reason = text.trim().take(MAX_APPEAL_LENGTH)
        if (reason.isEmpty()) return
        FirestorePaths.review(db(), placeId, u).update("appeal", reason).reportFailure("Gửi khiếu nại")
    }

    /** Báo cáo vi phạm một đánh giá; web admin xử lý trong mục Báo cáo. */
    fun reportReview(
        placeId: String,
        reviewUid: String,
        reason: String,
    ) {
        val u = uid ?: return
        val data =
            mapOf(
                "reporterUid" to u,
                "targetType" to "REVIEW",
                "targetId" to "$placeId/$reviewUid",
                "reason" to reason.trim().take(MAX_APPEAL_LENGTH),
                "status" to "OPEN",
                FIELD_CREATED_AT to FieldValue.serverTimestamp(),
            )
        db().collection("reports").add(data).reportFailure("Gửi báo cáo")
    }

    fun observeFavoriteIds(): Flow<Set<String>> {
        val u = uid ?: return emptyFlow()
        return FirestorePaths.favorites(db(), u).snapshotFlow().map { snap -> snap.documents.map { it.id }.toSet() }
    }

    /** Danh sách yêu thích mới lưu trước; đọc places theo lô 10 ID (giới hạn whereIn an toàn). */
    fun observeFavoritePlaces(): Flow<List<Place>> {
        val u = uid ?: return emptyFlow()
        return FirestorePaths
            .favorites(db(), u)
            .snapshotFlow()
            .map { snap -> snap.documents.mapNotNull { it.toFavoritePlace() }.sortedByDescending { it.savedAtMillis } }
            .mapLatest { favorites ->
                val ids = favorites.map { it.placeId }
                val byId =
                    ids
                        .chunked(WHERE_IN_CHUNK)
                        .flatMap { chunk -> fetchPlacesById(chunk) }
                        .associateBy { it.id }
                ids.mapNotNull { byId[it] }
            }
    }

    /**
     * Đọc một lô địa điểm theo ID. Mất mạng hoặc hết giờ thì lấy bản trong cache; cache cũng không có thì bỏ lô đó
     * (danh sách hiện thiếu tạm thời) thay vì ném lỗi, vì lỗi sẽ làm luồng yêu thích dừng hẳn tới khi mở lại màn.
     */
    private suspend fun fetchPlacesById(ids: List<String>): List<Place> {
        val query = FirestorePaths.places(db()).whereIn(FieldPath.documentId(), ids)
        return try {
            withTimeout(Constants.NETWORK_TIMEOUT_MS) { query.get().await() }.documents.mapNotNull { it.toPlace() }
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) fromCache(query) else throw e
        } catch (e: Exception) {
            fromCache(query)
        }
    }

    private suspend fun fromCache(query: Query): List<Place> =
        try {
            query.get(Source.CACHE).await().documents.mapNotNull { it.toPlace() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }

    /** Đếm số đánh giá của chính người dùng trên danh sách địa điểm (dự phòng khi server SQL tắt). */
    suspend fun countMyReviews(): Int {
        val u = uid ?: return 0
        return withTimeout(Constants.NETWORK_TIMEOUT_MS) {
            val placeDocs =
                FirestorePaths
                    .places(db())
                    .limit(REVIEW_COUNT_PLACE_SCAN_LIMIT)
                    .get()
                    .await()
                    .documents
            coroutineScope {
                placeDocs
                    .map { doc ->
                        async {
                            runCatching {
                                FirestorePaths
                                    .review(db(), doc.id, u)
                                    .get()
                                    .await()
                                    .exists()
                            }.getOrDefault(false)
                        }
                    }.awaitAll()
                    .count { it }
            }
        }
    }

    /** Toggle tim: ghi/xóa users/{uid}/favorites/{placeId}, không await. */
    fun setFavorite(
        placeId: String,
        favorite: Boolean,
    ) {
        val u = uid ?: return
        val ref = FirestorePaths.favorite(db(), u, placeId)
        if (favorite) {
            ref.set(mapOf(FIELD_SAVED_AT to FieldValue.serverTimestamp())).reportFailure("Yêu thích")
        } else {
            ref.delete().reportFailure("Bỏ yêu thích")
        }
    }

    companion object {
        /** Số đánh giá mới nhất được đọc để hiển thị và tính điểm (gói Spark, không có Cloud Function). */
        const val REVIEW_DISPLAY_LIMIT = 50L
        const val MAX_APPEAL_LENGTH = 500

        /** Ký tự cuối của truy vấn tiền tố (Mục 5.1). */
        private val WHITESPACE = Regex("\\s+")
        private const val PREFIX_END = ""
        private const val FIELD_CREATED_AT = "createdAt"
        private const val FIELD_UPDATED_AT = "updatedAt"
        private const val FIELD_SAVED_AT = "savedAt"
        private const val MAX_COMMENT_LENGTH = 1000
        private const val WHERE_IN_CHUNK = 10
        private const val REVIEW_COUNT_PLACE_SCAN_LIMIT = 30L

        /**
         * Hàm thuần: điểm trung bình (làm tròn 1 chữ số) từ các đánh giá đã đọc; chỉ tính rating 1..5.
         * Không có đánh giá hợp lệ thì dùng ratingAvg/reviewCount của places làm dự phòng.
         * isPartial = true khi đã đọc đủ limit (có thể còn đánh giá cũ hơn chưa tính).
         */
        fun summarizeRating(
            ratings: List<Int>,
            limit: Long = REVIEW_DISPLAY_LIMIT,
            fallbackAvg: Double = 0.0,
            fallbackCount: Long = 0L,
        ): RatingSummary {
            val valid = ratings.filter { it in 1..5 }
            if (valid.isEmpty()) {
                return RatingSummary(
                    average = if (fallbackCount > 0) fallbackAvg.coerceIn(0.0, 5.0) else 0.0,
                    count = fallbackCount.coerceAtLeast(0L),
                    isFromReviews = false,
                    isPartial = false,
                )
            }
            val average = Math.round(valid.average() * 10) / 10.0
            return RatingSummary(average, valid.size.toLong(), isFromReviews = true, isPartial = ratings.size >= limit)
        }

        private const val FIELD_CATEGORY = "category"

        /** Số địa điểm đọc tối đa ở bước tìm dự phòng (giữ số lượt đọc trong hạn mức miễn phí). */
        private const val SEARCH_SCAN_LIMIT = 50L
        private const val SEARCH_WIDE_LIMIT = 100L

        /**
         * Hàm thuần: dữ liệu ghi một đánh giá. Sửa (isEdit) chỉ đặt updatedAt để giữ createdAt cũ;
         * đánh giá mới đặt cả createdAt và updatedAt.
         */
        internal fun <T> reviewPayload(
            rating: Int,
            highlightTags: List<String>,
            comment: String,
            authorName: String,
            authorAvatarUrl: String?,
            isEdit: Boolean,
            serverTime: T,
        ): Map<String, Any?> {
            val base: Map<String, Any?> =
                mapOf(
                    "rating" to rating,
                    "highlightTags" to highlightTags,
                    "comment" to comment,
                    "authorName" to authorName,
                    "authorAvatarUrl" to authorAvatarUrl,
                    FIELD_UPDATED_AT to serverTime,
                )
            return if (isEdit) base else base + (FIELD_CREATED_AT to serverTime)
        }

        /**
         * Hàm thuần: dạng gốc (đã trim), dạng Unicode NFC và dạng toSearchKey, bỏ trùng; null khi không lọc điểm đến.
         * Bộ gõ "Unicode tổ hợp" cho chuỗi trông giống hệt nhưng khác mã, nên cần thêm dạng NFC để vẫn khớp dữ liệu.
         */
        internal fun destinationVariants(destination: String?): List<String>? {
            val raw = destination?.trim().orEmpty()
            if (raw.isEmpty()) return null
            val composed = Normalizer.normalize(raw, Normalizer.Form.NFC)
            return listOf(raw, composed, titleCase(composed), raw.toSearchKey()).distinct()
        }

        /** "đà lạt" / "ĐÀ LẠT" / "Đà lạt" -> "Đà Lạt": dữ liệu mẫu lưu điểm đến viết hoa đầu mỗi từ. */
        internal fun titleCase(text: String): String {
            val vi = Locale.forLanguageTag("vi-VN")
            return text
                .split(WHITESPACE)
                .filter { it.isNotEmpty() }
                .joinToString(" ") { word -> word.lowercase(vi).replaceFirstChar { it.titlecase(vi) } }
        }
    }
}

/** Điểm hiển thị của một địa điểm (tính ở client, gói Spark). */
data class RatingSummary(
    val average: Double,
    val count: Long,
    val isFromReviews: Boolean,
    val isPartial: Boolean,
)
