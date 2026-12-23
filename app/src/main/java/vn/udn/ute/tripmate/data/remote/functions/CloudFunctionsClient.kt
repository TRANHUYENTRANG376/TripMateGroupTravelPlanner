package vn.udn.ute.tripmate.data.remote.functions

import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import vn.udn.ute.tripmate.utils.Constants

/** Kết quả joinTripByCode: chuyến được tìm thấy và trạng thái tham gia (thường là PENDING). */
data class JoinTripResult(
    val tripId: String,
    val joinStatus: String,
)

/** leaveTrip bị từ chối vì số dư ròng khác 0 (DAC_TA_V7 Mục 5.6); balance tính ở server, đơn vị VNĐ. */
class LeaveTripBlockedException(
    val balance: Long,
) : Exception("Còn số dư $balance chưa tất toán")

/**
 * Gọi Cloud Functions callable (DAC_TA_V7 Mục 2.1 data/remote/functions, 5.6).
 * Các thao tác này cần mạng (Mục 12.2): bọc withTimeout; lỗi ném FirebaseFunctionsException
 * để ViewModel đổi sang thông báo. Tên hàm và dạng dữ liệu khớp functions/ (giai đoạn P7).
 */
class CloudFunctionsClient(
    private val functions: FirebaseFunctions,
) {
    // CHẾ ĐỘ SPARK (S1): joinTripByCode, reviewJoinRequest, leaveTrip không còn được gọi (Function chưa triển
    // khai); app ghi thẳng Firestore trong TripMemberDataSource. Giữ lại để dùng khi lên Blaze.
    suspend fun joinTripByCode(code: String): JoinTripResult {
        val data =
            call(JOIN_TRIP_BY_CODE, mapOf("code" to code)) as? Map<*, *>
                ?: throw IllegalStateException("$JOIN_TRIP_BY_CODE trả dữ liệu không hợp lệ")
        return JoinTripResult(
            tripId = data["tripId"] as? String ?: throw IllegalStateException("Thiếu tripId"),
            joinStatus = data["joinStatus"] as? String ?: "PENDING",
        )
    }

   
    suspend fun reviewJoinRequest(
        tripId: String,
        targetUid: String,
        approve: Boolean,
    ) {
        call(
            REVIEW_JOIN_REQUEST,
            mapOf(
                "tripId" to tripId,
                "targetUid" to targetUid,
                "decision" to if (approve) "APPROVED" else "REJECTED",
            ),
        )
    }

    /** Ném LeaveTripBlockedException khi server trả FAILED_PRECONDITION kèm details.balance. */
    suspend fun leaveTrip(tripId: String) {
        try {
            call(LEAVE_TRIP, mapOf("tripId" to tripId))
        } catch (e: FirebaseFunctionsException) {
            val balance = ((e.details as? Map<*, *>)?.get("balance") as? Number)?.toLong()
            if (e.code == FirebaseFunctionsException.Code.FAILED_PRECONDITION && balance != null) {
                throw LeaveTripBlockedException(balance)
            }
            throw e
        }
    }

    /**
     * Trả danh sách hoạt động thô (mỗi phần tử là map trường activities); client ghi bằng một batch.
     * LLM chạy lâu hơn thao tác thường nên dùng thời gian chờ riêng.
     */
    // CHẾ ĐỘ SPARK (S4): không còn được gọi; app dùng ItineraryPlanner. Giữ lại để dùng khi lên Blaze.
    suspend fun generateItinerary(
        tripId: String,
        paceLevel: String,
        budgetTier: String,
        preferredTopics: List<String>,
    ): List<Map<String, Any?>> {
        val data =
            call(
                GENERATE_ITINERARY,
                mapOf(
                    "tripId" to tripId,
                    "paceLevel" to paceLevel,
                    "budgetTier" to budgetTier,
                    "preferredTopics" to preferredTopics,
                ),
                timeoutMillis = GENERATE_TIMEOUT_MS,
            ) as? Map<*, *> ?: throw IllegalStateException("$GENERATE_ITINERARY trả dữ liệu không hợp lệ")
        val items = data["activities"] as? List<*> ?: emptyList<Any?>()
        return items.mapNotNull { item ->
            (item as? Map<*, *>)?.entries?.associate { (k, v) -> k.toString() to v }
        }
    }

    /** Hard Delete, chỉ Trưởng nhóm; confirmDataLoss sau hộp thoại xác nhận hai bước (Mục 12.6). */
    suspend fun deleteTrip(
        tripId: String,
        confirmDataLoss: Boolean = false,
    ) {
        call(DELETE_TRIP, mapOf("tripId" to tripId, "confirmDataLoss" to confirmDataLoss))
    }

    private suspend fun call(
        name: String,
        payload: Map<String, Any?>,
        timeoutMillis: Long = Constants.NETWORK_TIMEOUT_MS,
    ): Any? =
        withTimeout(timeoutMillis) {
            functions
                .getHttpsCallable(name)
                .call(payload)
                .await()
                .getData()
        }

    companion object {
        const val JOIN_TRIP_BY_CODE = "joinTripByCode"
        const val REVIEW_JOIN_REQUEST = "reviewJoinRequest"
        const val LEAVE_TRIP = "leaveTrip"
        const val GENERATE_ITINERARY = "generateItinerary"
        const val DELETE_TRIP = "deleteTrip"
        private const val GENERATE_TIMEOUT_MS = 60_000L
    }
}
