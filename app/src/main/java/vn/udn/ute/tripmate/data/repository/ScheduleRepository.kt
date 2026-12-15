package vn.udn.ute.tripmate.data.repository

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.remote.firestore.FirestorePaths
import vn.udn.ute.tripmate.data.remote.firestore.WriteEvents.reportFailure
import vn.udn.ute.tripmate.data.remote.firestore.snapshotFlow
import vn.udn.ute.tripmate.data.remote.firestore.toActivity
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.utils.CrashReporter

/** Dữ liệu tạo hoạt động mới (chưa có id, tripId, status). */
data class NewActivity(
    val dayIndex: Int,
    val orderIndex: Int,
    val placeId: String?,
    val title: String,
    val category: String,
    val location: String,
    val lat: Double,
    val lng: Double,
    val startTimeMin: Int,
    val endTimeMin: Int,
    val transportMode: String = "",
    val travelFromPrevMin: Int = 0,
    val distanceFromPrevKm: Double = 0.0,
    val costEstimate: Long = 0L,
    val note: String? = null,
)

/**
 * Lịch trình theo ngày (K-01; DAC_TA_V7 Mục 5.1, 7.2). trips/{tripId}/activities.
 * Truy vấn (dayIndex, orderIndex) khớp chỉ mục tổng hợp "activities: dayIndex ASC, orderIndex ASC" trong firestore.indexes.json.
 * Ghi không await; lỗi qua WriteEvents. Hoạt động đầu ngày (orderIndex nhỏ nhất) đổi, kể cả từ máy khác qua snapshot,
 * thì gọi PrepRepository.syncAlarmForDay. Ghi hoạt động do AI sinh nằm ở TripRepository.saveGeneratedActivities (Trang).
 */
class ScheduleRepository(
    private val db: () -> FirebaseFirestore,
    private val prepRepository: PrepRepository,
    private val appScope: CoroutineScope,
) {
    /** Cả chuyến, sắp theo ngày rồi thứ tự. */
    fun observeActivities(tripId: String): Flow<List<Activity>> =
        withFirstActivitySync(tripId) {
            FirestorePaths
                .activities(db(), tripId)
                .orderBy(FirestorePaths.FIELD_DAY_INDEX)
                .orderBy(FirestorePaths.FIELD_ORDER_INDEX)
                .snapshotFlow()
                .map { snap -> snap.documents.mapNotNull { it.toActivity(tripId) } }
        }

    /** Một ngày, sắp theo orderIndex. */
    fun observeDay(
        tripId: String,
        dayIndex: Int,
    ): Flow<List<Activity>> =
        withFirstActivitySync(tripId, onlyDay = dayIndex) {
            FirestorePaths
                .activities(db(), tripId)
                .whereEqualTo(FirestorePaths.FIELD_DAY_INDEX, dayIndex)
                .orderBy(FirestorePaths.FIELD_ORDER_INDEX)
                .snapshotFlow()
                .map { snap -> snap.documents.mapNotNull { it.toActivity(tripId) } }
        }

    /** @return ID tài liệu mới (tạo ngay ở client, không chờ mạng). */
    fun addActivity(
        tripId: String,
        input: NewActivity,
    ): String {
        require(input.dayIndex >= 1) { "dayIndex phải >= 1" }
        require(input.startTimeMin in 0 until MINUTES_PER_DAY) { "Giờ bắt đầu không hợp lệ" }
        val ref = FirestorePaths.activities(db(), tripId).document()
        ref.set(input.toMap()).reportFailure("Hoạt động")
        if (input.orderIndex <= 1) requestAlarmSync(tripId, input.dayIndex)
        return ref.id
    }

    fun updateActivityTime(
        tripId: String,
        activity: Activity,
        startTimeMin: Int,
        endTimeMin: Int,
    ) {
        require(startTimeMin in 0 until MINUTES_PER_DAY) { "Giờ bắt đầu không hợp lệ" }
        FirestorePaths
            .activities(db(), tripId)
            .document(activity.id)
            .update(
                mapOf(
                    FIELD_START_TIME_MIN to startTimeMin,
                    FIELD_END_TIME_MIN to endTimeMin,
                    FirestorePaths.FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                ),
            ).reportFailure("Giờ hoạt động")
        if (activity.orderIndex <= 1) requestAlarmSync(tripId, activity.dayIndex)
    }

    /** status: PENDING, IN_PROGRESS, COMPLETED, SKIPPED (ActivityStatus). */
    fun updateActivityStatus(
        tripId: String,
        activityId: String,
        status: String,
    ) {
        FirestorePaths
            .activities(db(), tripId)
            .document(activityId)
            .update(mapOf(FIELD_STATUS to status, FirestorePaths.FIELD_UPDATED_AT to FieldValue.serverTimestamp()))
            .reportFailure("Trạng thái hoạt động")
    }

    /** Xóa một thao tác; ViewModel giữ bản sao để HOÀN TÁC bằng restoreActivity. */
    fun deleteActivity(
        tripId: String,
        activity: Activity,
    ) {
        FirestorePaths
            .activities(db(), tripId)
            .document(activity.id)
            .delete()
            .reportFailure("Xóa hoạt động")
        if (activity.orderIndex <= 1) requestAlarmSync(tripId, activity.dayIndex)
    }

    /** HOÀN TÁC xóa: ghi lại đúng ID và mọi trường của model Activity (merge). */
    fun restoreActivity(
        tripId: String,
        activity: Activity,
    ) {
        val data =
            mapOf(
                FirestorePaths.FIELD_DAY_INDEX to activity.dayIndex,
                FirestorePaths.FIELD_ORDER_INDEX to activity.orderIndex,
                "placeId" to activity.placeId,
                "title" to activity.title,
                "location" to activity.location,
                "lat" to activity.lat,
                "lng" to activity.lng,
                FIELD_START_TIME_MIN to activity.startTimeMin,
                FIELD_END_TIME_MIN to activity.endTimeMin,
                "travelFromPrevMin" to activity.travelFromPrevMin,
                "distanceFromPrevKm" to activity.distanceFromPrevKm,
                "category" to activity.category,
                "transportMode" to activity.transportMode,
                "costEstimate" to activity.costEstimate,
                "note" to activity.note,
                FIELD_STATUS to activity.status,
                FirestorePaths.FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
            )
        FirestorePaths
            .activities(db(), tripId)
            .document(activity.id)
            .set(data, SetOptions.merge())
            .reportFailure("Hoàn tác hoạt động")
        if (activity.orderIndex <= 1) requestAlarmSync(tripId, activity.dayIndex)
    }

    /** Sắp xếp lại một ngày: orderedIds theo thứ tự mới, orderIndex = 1, 2, 3... trong một batch. */
    fun reorderDay(
        tripId: String,
        dayIndex: Int,
        orderedIds: List<String>,
    ) {
        if (orderedIds.isEmpty()) return
        val firestore = db()
        val batch = firestore.batch()
        orderedIds.forEachIndexed { index, id ->
            batch.update(
                FirestorePaths.activities(firestore, tripId).document(id),
                mapOf(
                    FirestorePaths.FIELD_ORDER_INDEX to index + 1,
                    FirestorePaths.FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                ),
            )
        }
        batch.commit().reportFailure("Thứ tự hoạt động")
        requestAlarmSync(tripId, dayIndex)
    }

    /**
     * So sánh hoạt động đầu ngày giữa hai lần phát của snapshot (ID, giờ bắt đầu, thời gian đi, tên, còn hay đã xóa)
     * và chỉ gọi đồng bộ báo thức cho ngày đổi, để không ghi lại báo thức liên tục. Lần phát đầu chỉ ghi nhớ.
     */
    private fun withFirstActivitySync(
        tripId: String,
        onlyDay: Int? = null,
        source: () -> Flow<List<Activity>>,
    ): Flow<List<Activity>> =
        flow {
            var previous: Map<Int, FirstKey>? = null
            emitAll(
                source().onEach { list ->
                    val current = firstKeys(list)
                    previous?.let { old -> changedDays(old, current, onlyDay).forEach { requestAlarmSync(tripId, it) } }
                    previous = current
                },
            )
        }

    private fun requestAlarmSync(
        tripId: String,
        dayIndex: Int,
    ) {
        appScope.launch {
            runCatching { prepRepository.syncAlarmForDay(tripId, dayIndex) }
                .onFailure { CrashReporter.recordNonFatal(it) }
        }
    }

    private fun NewActivity.toMap(): Map<String, Any?> =
        mapOf(
            FirestorePaths.FIELD_DAY_INDEX to dayIndex,
            FirestorePaths.FIELD_ORDER_INDEX to orderIndex,
            "placeId" to placeId,
            "title" to title,
            "category" to category,
            "location" to location,
            "lat" to lat,
            "lng" to lng,
            FIELD_START_TIME_MIN to startTimeMin,
            FIELD_END_TIME_MIN to endTimeMin,
            "transportMode" to transportMode,
            "travelFromPrevMin" to travelFromPrevMin,
            "distanceFromPrevKm" to distanceFromPrevKm,
            "costEstimate" to costEstimate,
            "note" to note,
            FIELD_STATUS to STATUS_PENDING,
            FirestorePaths.FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
        )

    internal data class FirstKey(
        val id: String,
        val startTimeMin: Int,
        val travelFromPrevMin: Int,
        val title: String,
    )

    companion object {
        private const val MINUTES_PER_DAY = 24 * 60
        private const val FIELD_START_TIME_MIN = "startTimeMin"
        private const val FIELD_END_TIME_MIN = "endTimeMin"
        private const val FIELD_STATUS = "status"
        const val STATUS_PENDING = "PENDING"

        internal fun firstKeys(activities: List<Activity>): Map<Int, FirstKey> =
            activities.groupBy { it.dayIndex }.mapValues { (_, list) ->
                list.minBy { it.orderIndex }.let { FirstKey(it.id, it.startTimeMin, it.travelFromPrevMin, it.title) }
            }

        /** Hàm thuần: ngày có hoạt động đầu ngày được thêm, đổi hoặc mất. onlyDay giới hạn trong một ngày. */
        internal fun changedDays(
            old: Map<Int, FirstKey>,
            new: Map<Int, FirstKey>,
            onlyDay: Int? = null,
        ): Set<Int> =
            (old.keys + new.keys)
                .filter { onlyDay == null || it == onlyDay }
                .filter { old[it] != new[it] }
                .toSet()
    }
}
