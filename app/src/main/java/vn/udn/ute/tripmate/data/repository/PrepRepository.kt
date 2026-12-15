package vn.udn.ute.tripmate.data.repository

import android.content.Context
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.tasks.await
import vn.udn.ute.tripmate.data.remote.firestore.FirestorePaths
import vn.udn.ute.tripmate.data.remote.firestore.WriteEvents.reportFailure
import vn.udn.ute.tripmate.data.remote.firestore.snapshotFlow
import vn.udn.ute.tripmate.data.remote.firestore.toActivity
import vn.udn.ute.tripmate.data.remote.firestore.toAlarm
import vn.udn.ute.tripmate.data.remote.firestore.toDto
import vn.udn.ute.tripmate.data.remote.firestore.toPrepConfig
import vn.udn.ute.tripmate.data.remote.firestore.toTrip
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.PrepConfig
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.model.TripAlarm
import vn.udn.ute.tripmate.utils.AlarmScheduler
import vn.udn.ute.tripmate.utils.AlarmSyncPlanner
import vn.udn.ute.tripmate.utils.AlarmTime
import vn.udn.ute.tripmate.utils.AutoAlarmPolicy
import vn.udn.ute.tripmate.utils.WakeSummary
import vn.udn.ute.tripmate.utils.WakeTimes
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Date

/**
 * Chuẩn bị buổi sáng và báo thức V7 (BAO_CAO Mục 4.6; DAC_TA_V7 Mục 5.2, 7.2, 12.4; TC-21).
 * trips/{tripId}/prepConfigs/{uid} và trips/{tripId}/alarms/{uid}_{dayIndex}. Ghi không await, lỗi qua WriteEvents.
 * Báo thức hẹn cục bộ trên máy này; Firestore chỉ đồng bộ cấu hình giữa các máy của cùng một người.
 * Ngày isManual = true không bao giờ bị ghi đè hay hủy bởi đồng bộ tự động.
 */
class PrepRepository(
    context: Context,
    private val auth: FirebaseAuth,
    private val db: () -> FirebaseFirestore,
    private val clock: Clock,
) {
    private val appContext = context.applicationContext
    private val uid: String? get() = auth.currentUser?.uid

    /** Cấu hình của người đang đăng nhập; chưa có tài liệu thì trả cấu hình mặc định (NORMAL). */
    fun observePrepConfig(tripId: String): Flow<PrepConfig> {
        val u = uid ?: return emptyFlow()
        return FirestorePaths.prepConfig(db(), tripId, u).snapshotFlow().map { it.toPrepConfig() ?: PrepConfig() }
    }

    /**
     * Báo thức của chính mình (Rules chỉ cho đọc theo where userId == uid); sắp xếp phía client để không cần
     * chỉ mục tổng hợp. Mỗi lần dữ liệu đổi (kể cả từ máy khác) thì hẹn lại AlarmManager trên máy này (K-05);
     * báo thức vừa bị xóa (ví dụ tắt "Nhắc tôi dậy" ở máy khác) thì hủy hẹn trên máy này.
     */
    fun observeAlarms(
        tripId: String,
        tripTitle: () -> String = { "" },
    ): Flow<List<TripAlarm>> {
        val u = uid ?: return emptyFlow()
        var knownIds = emptySet<String>()
        return FirestorePaths
            .alarms(db(), tripId)
            .whereEqualTo(FIELD_USER_ID, u)
            .snapshotFlow()
            .map { snap -> snap.documents.mapNotNull { it.toAlarm(tripId) }.sortedBy { it.dayIndex } }
            .onEach { alarms ->
                val currentIds = alarms.mapTo(mutableSetOf()) { it.id }
                AutoAlarmPolicy.removedIds(knownIds, currentIds).forEach { AlarmScheduler.cancel(appContext, tripId, it) }
                knownIds = currentIds
                alarms.forEach { scheduleOrCancel(it, tripTitle()) }
            }
    }

    /** Hoạt động đầu mỗi ngày (dayIndex -> hoạt động), chỉ để hiển thị giờ bắt đầu và tên. */
    fun observeFirstActivities(tripId: String): Flow<Map<Int, Activity>> =
        FirestorePaths
            .activities(db(), tripId)
            .orderBy(FirestorePaths.FIELD_DAY_INDEX)
            .orderBy(FirestorePaths.FIELD_ORDER_INDEX)
            .snapshotFlow()
            .map { snap ->
                snap.documents
                    .mapNotNull { it.toActivity(tripId) }
                    .groupBy { it.dayIndex }
                    .mapValues { (_, list) -> list.minBy { it.orderIndex } }
            }

    /**
     * Giờ dậy/giờ đi của một ngày, chỉ đọc: không hẹn AlarmManager và không ghi gì. Chưa đủ dữ liệu thì phát null.
     */
    fun observeWakeTimes(
        tripId: String,
        dayIndex: Int,
        lodgingKnown: Boolean,
    ): Flow<WakeTimes?> {
        val u = uid ?: return flowOf(null)
        val alarms =
            FirestorePaths
                .alarms(db(), tripId)
                .whereEqualTo(FIELD_USER_ID, u)
                .snapshotFlow()
                .map { snap -> snap.documents.mapNotNull { it.toAlarm(tripId) }.firstOrNull { it.dayIndex == dayIndex } }
        val config = FirestorePaths.prepConfig(db(), tripId, u).snapshotFlow().map { it.toPrepConfig() }
        return combine(observeFirstActivities(tripId), alarms, config) { activities, alarm, prep ->
            WakeSummary.pick(activities[dayIndex], alarm, prep, lodgingKnown)
        }
    }

    /** Ghi không await: offline vẫn trả về ngay. */
    fun savePrepConfig(
        tripId: String,
        config: PrepConfig,
    ) {
        val u = uid ?: return
        FirestorePaths.prepConfig(db(), tripId, u).set(config.toDto()).reportFailure("Cấu hình chuẩn bị")
    }

    /**
     * "Lưu và áp dụng cho cả chuyến": lưu cấu hình rồi đồng bộ mọi ngày. Ngày isManual giữ nguyên; ngày hết hoạt động
     * bị hủy; không tạo báo thức đã qua. Tắt "Nhắc tôi dậy" thì xóa và hủy hẹn mọi báo thức tự động của mình trong
     * chuyến (giữ ngày isManual); bật lại thì lần áp dụng sau tạo lại đủ các ngày.
     * @return kết quả đồng bộ (null khi chưa đăng nhập, tắt tự động hoặc thiếu chuyến).
     */
    suspend fun applyToTrip(
        tripId: String,
        config: PrepConfig,
    ): AlarmSyncPlanner.SyncResult? {
        savePrepConfig(tripId, config)
        if (!config.autoAlarmEnabled) {
            cancelAutoAlarms(tripId)
            return null
        }
        return syncDays(tripId, config, dayIndex = null)
    }

    /** Xóa (không chờ) và hủy hẹn các báo thức tự động của mình trong chuyến. @return số báo thức bị hủy. */
    private suspend fun cancelAutoAlarms(tripId: String): Int {
        val u = uid ?: return 0
        val alarms =
            FirestorePaths
                .alarms(db(), tripId)
                .whereEqualTo(FIELD_USER_ID, u)
                .get()
                .await()
                .documents
                .mapNotNull { it.toAlarm(tripId) }
        val targets = AutoAlarmPolicy.toCancelWhenAutoOff(alarms)
        targets.forEach { delete(tripId, it) }
        return targets.size
    }

    /**
     * Gọi khi hoạt động đầu ngày được thêm, sửa giờ hoặc xóa, kể cả khi thay đổi đến từ máy khác (K-01).
     * Đọc cấu hình đã lưu; chưa có cấu hình hoặc tắt tự động thì không làm gì.
     */
    suspend fun syncAlarmForDay(
        tripId: String,
        dayIndex: Int,
    ): AlarmSyncPlanner.SyncResult? {
        val u = uid ?: return null
        val config =
            FirestorePaths
                .prepConfig(db(), tripId, u)
                .get()
                .await()
                .toPrepConfig() ?: return null
        if (!config.autoAlarmEnabled) return null
        return syncDays(tripId, config, dayIndex)
    }

    /**
     * Ngày chuyến đổi (kể cả từ máy khác): đồng bộ lại cả chuyến. Chỉ đọc từ server để không xóa nhầm báo thức vì
     * cache thiếu hoạt động; mất mạng thì ném lỗi để lần sau thử lại. Tắt tự động vẫn xóa báo thức tự động của ngày bị cắt.
     * Báo thức chỉnh tay luôn được dời theo ngày mới (giữ giờ đã chọn); previousStart là ngày bắt đầu cũ đã ghi nhớ
     * trên máy (null nếu chưa có).
     */
    suspend fun syncAfterDatesChanged(
        tripId: String,
        previousStart: LocalDate? = null,
    ) {
        val u = uid ?: return
        val firestore = db()
        shiftManualAlarms(tripId, u, previousStart)
        val config =
            FirestorePaths
                .prepConfig(firestore, tripId, u)
                .get(Source.SERVER)
                .await()
                .toPrepConfig()
        if (config?.autoAlarmEnabled == true) {
            syncDays(tripId, config, dayIndex = null, source = Source.SERVER)
            return
        }
        val trip =
            FirestorePaths
                .trip(firestore, tripId)
                .get(Source.SERVER)
                .await()
                .toTrip() ?: return
        val tripDays = tripDays(trip)
        FirestorePaths
            .alarms(firestore, tripId)
            .whereEqualTo(FIELD_USER_ID, u)
            .get(Source.SERVER)
            .await()
            .documents
            .mapNotNull { it.toAlarm(tripId) }
            .filter { it.dayIndex > tripDays && !it.isManual }
            .forEach { delete(tripId, it) }
    }

    /** Dời ngày báo thức chỉnh tay theo ngày bắt đầu mới, chỉ đổi alarmDate (không đụng giờ, isManual, isEnabled). */
    private suspend fun shiftManualAlarms(
        tripId: String,
        u: String,
        previousStart: LocalDate?,
    ) {
        val firestore = db()
        val trip =
            FirestorePaths
                .trip(firestore, tripId)
                .get(Source.SERVER)
                .await()
                .toTrip() ?: return
        val tripDays = tripDays(trip)
        FirestorePaths
            .alarms(firestore, tripId)
            .whereEqualTo(FIELD_USER_ID, u)
            .get(Source.SERVER)
            .await()
            .documents
            .mapNotNull { it.toAlarm(tripId) }
            .filter { it.isManual && it.dayIndex <= tripDays }
            .forEach { alarm ->
                val stored = Instant.ofEpochMilli(alarm.alarmDateMillis).atZone(clock.zone).toLocalDate()
                val target =
                    AlarmSyncPlanner.manualAlarmDate(
                        stored,
                        alarm.dayIndex,
                        alarm.wakeUpTimeMin,
                        previousStart,
                        trip.startDate,
                    ) ?: return@forEach
                val millis = target.atStartOfDay(clock.zone).toInstant().toEpochMilli()
                FirestorePaths
                    .alarms(firestore, tripId)
                    .document(alarm.id)
                    .update(FIELD_ALARM_DATE, Timestamp(Date(millis)))
                    .reportFailure("Báo thức ngày ${alarm.dayIndex}")
                scheduleOrCancel(alarm.copy(alarmDateMillis = millis), trip.title)
            }
    }

    /** @return true nếu hẹn chính xác; false nếu chỉ hẹn được kiểu có thể lệch vài phút (giao diện phải nói thật). */
    fun setAlarmEnabled(
        alarm: TripAlarm,
        enabled: Boolean,
        tripTitle: String,
    ): Boolean {
        FirestorePaths
            .alarms(db(), alarm.tripId)
            .document(alarm.id)
            .update(FIELD_IS_ENABLED, enabled)
            .reportFailure("Công tắc báo thức")
        return scheduleOrCancel(alarm.copy(isEnabled = enabled), tripTitle)
    }

    /** "Tùy chỉnh" giờ: lưu giờ mới và đặt isManual = true để đồng bộ tự động không ghi đè. */
    fun updateAlarmTimeManually(
        alarm: TripAlarm,
        wakeUpTimeMin: Int,
        tripTitle: String,
    ): Boolean {
        require(wakeUpTimeMin in 0 until MINUTES_PER_DAY) { "Giờ báo thức không hợp lệ" }
        FirestorePaths
            .alarms(db(), alarm.tripId)
            .document(alarm.id)
            .update(mapOf(FIELD_WAKE_UP_TIME_MIN to wakeUpTimeMin, FIELD_IS_MANUAL to true))
            .reportFailure("Giờ báo thức")
        return scheduleOrCancel(alarm.copy(wakeUpTimeMin = wakeUpTimeMin, isManual = true), tripTitle)
    }

    /** RescheduleAlarmsWorker: đọc cache Firestore (Source.CACHE) nên chạy được khi chưa có mạng; chưa đăng nhập thì bỏ qua. */
    suspend fun rescheduleAllFromCache() {
        val u = uid ?: return
        val firestore = db()
        val trips =
            FirestorePaths
                .trips(firestore)
                .whereArrayContains(FirestorePaths.FIELD_MEMBER_IDS, u)
                .get(Source.CACHE)
                .await()
                .documents
        for (trip in trips) {
            val title = trip.getString(FIELD_TITLE).orEmpty()
            val autoOn = cachedAutoAlarmEnabled(trip.id, u)
            FirestorePaths
                .alarms(firestore, trip.id)
                .whereEqualTo(FIELD_USER_ID, u)
                .get(Source.CACHE)
                .await()
                .documents
                .mapNotNull { it.toAlarm(trip.id) }
                .forEach { alarm ->
                    if (AutoAlarmPolicy.mayReschedule(alarm, autoOn)) {
                        scheduleOrCancel(alarm, title)
                    } else {
                        AlarmScheduler.cancel(appContext, trip.id, alarm.id)
                    }
                }
        }
    }

    /**
     * Công tắc "Nhắc tôi dậy" theo cache. Chưa có cấu hình thì mặc định bật (PrepConfig()); không đọc được cache thì
     * coi như bật để giữ hành vi cũ (thà kêu thừa còn hơn mất báo thức).
     */
    private suspend fun cachedAutoAlarmEnabled(
        tripId: String,
        u: String,
    ): Boolean =
        try {
            FirestorePaths
                .prepConfig(db(), tripId, u)
                .get(Source.CACHE)
                .await()
                .toPrepConfig()
                ?.autoAlarmEnabled ?: true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            true
        }

    /**
     * Đăng xuất: hủy mọi báo thức của tài khoản trên máy này (Mục 12.4 điểm 3). Đọc cache vì có thể đang mất mạng;
     * gọi TRƯỚC AuthRepository.signOut() (sau đó cache bị clearPersistence()).
     */
    suspend fun cancelAllAlarmsOfUser(u: String) {
        val firestore = db()
        val trips =
            FirestorePaths
                .trips(firestore)
                .whereArrayContains(FirestorePaths.FIELD_MEMBER_IDS, u)
                .get(Source.CACHE)
                .await()
                .documents
        for (trip in trips) {
            FirestorePaths
                .alarms(firestore, trip.id)
                .whereEqualTo(FIELD_USER_ID, u)
                .get(Source.CACHE)
                .await()
                .documents
                .forEach { AlarmScheduler.cancel(appContext, trip.id, it.id) }
        }
    }

    /** dayIndex = null: cả chuyến; khác null: chỉ một ngày. */
    private suspend fun syncDays(
        tripId: String,
        config: PrepConfig,
        dayIndex: Int?,
        source: Source = Source.DEFAULT,
    ): AlarmSyncPlanner.SyncResult? {
        val u = uid ?: return null
        val firestore = db()
        val trip =
            FirestorePaths
                .trip(firestore, tripId)
                .get(source)
                .await()
                .toTrip() ?: return null

        val activitiesQuery =
            FirestorePaths.activities(firestore, tripId).let { ref ->
                if (dayIndex == null) {
                    ref.orderBy(FirestorePaths.FIELD_DAY_INDEX).orderBy(FirestorePaths.FIELD_ORDER_INDEX)
                } else {
                    ref.whereEqualTo(FirestorePaths.FIELD_DAY_INDEX, dayIndex).orderBy(FirestorePaths.FIELD_ORDER_INDEX)
                }
            }
        val firstByDay: Map<Int, Activity> =
            activitiesQuery
                .get(source)
                .await()
                .documents
                .mapNotNull { it.toActivity(tripId) }
                .groupBy { it.dayIndex }
                .mapValues { (_, list) -> list.minBy { it.orderIndex } }

        val existing: List<TripAlarm> =
            if (dayIndex == null) {
                FirestorePaths
                    .alarms(firestore, tripId)
                    .whereEqualTo(FIELD_USER_ID, u)
                    .get(source)
                    .await()
                    .documents
                    .mapNotNull { it.toAlarm(tripId) }
            } else {
                // Đọc hỏng thì dừng, không đoán: đoán sai có thể ghi đè ngày isManual.
                listOfNotNull(readAlarmOrNull(FirestorePaths.alarm(firestore, tripId, u, dayIndex).get().await(), tripId))
            }

        val result =
            AlarmSyncPlanner.sync(
                existing = existing.map { it.toDayAlarm() },
                firstActivities =
                    firstByDay.values.map {
                        AlarmSyncPlanner.FirstActivity(it.dayIndex, it.startTimeMin, it.travelFromPrevMin)
                    },
                prep = config.toPrepSettings(),
                tripStart = trip.startDate,
                nowMillis = clock.millis(),
                lodgingLat = trip.lodgingLat,
                lodgingLng = trip.lodgingLng,
                zone = clock.zone,
                tripDays = tripDays(trip),
            )
        val existingByDay = existing.associateBy { it.dayIndex }
        for (day in result.upserts) {
            val first = firstByDay[day.dayIndex] ?: continue
            persist(trip, u, day, first.title)
        }
        // Giờ mới đã qua (dời chuyến sớm hơn): ghi ngày/giờ mới để mọi máy thấy đúng, và hủy hẹn cũ trên máy này.
        for (day in result.expired) {
            val first = firstByDay[day.dayIndex] ?: continue
            val current = existingByDay[day.dayIndex] ?: continue
            if (current.isManual) continue
            persist(trip, u, day, first.title)
        }
        for (day in result.cancelledDays) {
            val current = existingByDay[day] ?: continue
            if (current.isManual) continue
            delete(tripId, current)
        }
        return result
    }

    private fun tripDays(trip: Trip): Int = ChronoUnit.DAYS.between(trip.startDate, trip.endDate).toInt() + 1

    private fun delete(
        tripId: String,
        alarm: TripAlarm,
    ) {
        FirestorePaths
            .alarms(db(), tripId)
            .document(alarm.id)
            .delete()
            .reportFailure("Báo thức ngày ${alarm.dayIndex}")
        AlarmScheduler.cancel(appContext, tripId, alarm.id)
    }

    private fun readAlarmOrNull(
        snapshot: DocumentSnapshot,
        tripId: String,
    ): TripAlarm? = if (snapshot.exists()) snapshot.toAlarm(tripId) else null

    private fun persist(
        trip: Trip,
        u: String,
        day: AlarmSyncPlanner.DayAlarm,
        firstTitle: String,
    ) {
        val alarm =
            TripAlarm(
                id = FirestorePaths.alarmId(u, day.dayIndex),
                tripId = trip.id,
                userId = u,
                dayIndex = day.dayIndex,
                alarmDateMillis = alarmDateMillis(trip.startDate, day),
                wakeUpTimeMin = day.wakeUpMin,
                departTimeMin = day.departMin,
                firstActivityTitle = firstTitle,
                isManual = false,
                isEnabled = day.isEnabled,
            )
        FirestorePaths
            .alarms(db(), trip.id)
            .document(alarm.id)
            .set(alarm.toDto())
            .reportFailure("Báo thức ngày ${day.dayIndex}")
        scheduleOrCancel(alarm, trip.title)
    }

    private fun alarmDateMillis(
        tripStart: LocalDate,
        day: AlarmSyncPlanner.DayAlarm,
    ): Long = AlarmTime.alarmDateMillis(tripStart, day.dayIndex, day.isWakePrevDay, clock.zone)

    /** Không hẹn báo thức đã qua hoặc đang tắt: hủy đúng PendingIntent data URI (K-08). */
    private fun scheduleOrCancel(
        alarm: TripAlarm,
        tripTitle: String,
    ): Boolean {
        val trigger = AlarmTime.triggerAtMillis(alarm.alarmDateMillis, alarm.wakeUpTimeMin, clock.zone)
        return if (AlarmTime.shouldSchedule(alarm.isEnabled, trigger, clock.millis())) {
            AlarmScheduler.schedule(
                appContext,
                alarm.tripId,
                alarm.id,
                trigger,
                tripTitle,
                alarm.firstActivityTitle,
                AlarmTime.formatTime(alarm.wakeUpTimeMin),
            )
        } else {
            AlarmScheduler.cancel(appContext, alarm.tripId, alarm.id)
            true
        }
    }

    private fun TripAlarm.toDayAlarm() =
        AlarmSyncPlanner.DayAlarm(
            dayIndex = dayIndex,
            wakeUpMin = wakeUpTimeMin,
            departMin = departTimeMin,
            isManual = isManual,
            isEnabled = isEnabled,
        )

    private fun PrepConfig.toPrepSettings() = AlarmSyncPlanner.PrepSettings(hygieneMin, outfitMin, breakfastMin, bufferMin)

    companion object {
        private const val MINUTES_PER_DAY = 24 * 60
        private const val FIELD_USER_ID = "userId"
        private const val FIELD_TITLE = "title"
        private const val FIELD_IS_ENABLED = "isEnabled"
        private const val FIELD_IS_MANUAL = "isManual"
        private const val FIELD_WAKE_UP_TIME_MIN = "wakeUpTimeMin"
        private const val FIELD_ALARM_DATE = "alarmDate"

        /** Giữ để TripAlarmAdapter và MyPrepFragment (V6, Đợt D) còn biên dịch; dùng AlarmTime.formatTime. */
        fun formatTime(minuteOfDay: Int): String = AlarmTime.formatTime(minuteOfDay)
    }
}
