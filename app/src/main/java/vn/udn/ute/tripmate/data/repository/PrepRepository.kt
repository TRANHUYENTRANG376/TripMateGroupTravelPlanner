package vn.udn.ute.tripmate.data.repository

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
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

class PrepRepository(
    context: Context,
    private val auth: FirebaseAuth,
    private val db: () -> FirebaseFirestore,
    private val clock: Clock
) {
    private val appContext = context.applicationContext
    private val uid: String? get() = auth.currentUser?.uid

    fun observePrepConfig(tripId: String): Flow<PrepConfig> {
        val u = uid ?: return emptyFlow()
        return FirestorePaths.prepConfig(db(), tripId, u).snapshotFlow().map { it.toPrepConfig() ?: PrepConfig() }
    }

    fun observeAlarms(tripId: String, tripTitle: () -> String = { "" }): Flow<List<TripAlarm>> {
        val u = uid ?: return emptyFlow()
        return FirestorePaths.alarms(db(), tripId).whereEqualTo(FIELD_USER_ID, u).snapshotFlow()
            .map { snap -> snap.documents.mapNotNull { it.toAlarm(tripId) }.sortedBy { it.dayIndex } }
            .onEach { alarms -> alarms.forEach { scheduleOrCancel(it, tripTitle()) } }
    }

    fun savePrepConfig(tripId: String, config: PrepConfig) {
        val u = uid ?: return
        FirestorePaths.prepConfig(db(), tripId, u).set(config.toDto()).reportFailure("Cấu hình chuẩn bị")
    }

    suspend fun applyToTrip(tripId: String, config: PrepConfig): AlarmSyncPlanner.SyncResult? {
        savePrepConfig(tripId, config)
        if (!config.autoAlarmEnabled) return null
        return syncDays(tripId, config, dayIndex = null)
    }

    suspend fun syncAlarmForDay(tripId: String, dayIndex: Int): AlarmSyncPlanner.SyncResult? {
        val u = uid ?: return null
        val config = FirestorePaths.prepConfig(db(), tripId, u).get().await().toPrepConfig() ?: return null
        if (!config.autoAlarmEnabled) return null
        return syncDays(tripId, config, dayIndex)
    }

    fun setAlarmEnabled(alarm: TripAlarm, enabled: Boolean, tripTitle: String): Boolean {
        FirestorePaths.alarms(db(), alarm.tripId).document(alarm.id)
            .update(FIELD_IS_ENABLED, enabled).reportFailure("Công tắc báo thức")
        return scheduleOrCancel(alarm.copy(isEnabled = enabled), tripTitle)
    }

    fun updateAlarmTimeManually(alarm: TripAlarm, wakeUpTimeMin: Int, tripTitle: String): Boolean {
        require(wakeUpTimeMin in 0 until MINUTES_PER_DAY) { "Giờ báo thức không hợp lệ" }
        FirestorePaths.alarms(db(), alarm.tripId).document(alarm.id)
            .update(mapOf(FIELD_WAKE_UP_TIME_MIN to wakeUpTimeMin, FIELD_IS_MANUAL to true))
            .reportFailure("Giờ báo thức")
        return scheduleOrCancel(alarm.copy(wakeUpTimeMin = wakeUpTimeMin, isManual = true), tripTitle)
    }

    suspend fun rescheduleAllFromCache() {
        val u = uid ?: return
        val firestore = db()
        val trips = FirestorePaths.trips(firestore).whereArrayContains(FirestorePaths.FIELD_MEMBER_IDS, u)
            .get(Source.CACHE).await().documents
        for (trip in trips) {
            val title = trip.getString(FIELD_TITLE).orEmpty()
            FirestorePaths.alarms(firestore, trip.id).whereEqualTo(FIELD_USER_ID, u).get(Source.CACHE).await()
                .documents.mapNotNull { it.toAlarm(trip.id) }
                .forEach { scheduleOrCancel(it, title) }
        }
    }

    suspend fun cancelAllAlarmsOfUser(u: String) {
        val firestore = db()
        val trips = FirestorePaths.trips(firestore).whereArrayContains(FirestorePaths.FIELD_MEMBER_IDS, u)
            .get(Source.CACHE).await().documents
        for (trip in trips) {
            FirestorePaths.alarms(firestore, trip.id).whereEqualTo(FIELD_USER_ID, u).get(Source.CACHE).await()
                .documents.forEach { AlarmScheduler.cancel(appContext, trip.id, it.id) }
        }
    }

    private suspend fun syncDays(tripId: String, config: PrepConfig, dayIndex: Int?): AlarmSyncPlanner.SyncResult? {
        val u = uid ?: return null
        val firestore = db()
        val trip = FirestorePaths.trip(firestore, tripId).get().await().toTrip() ?: return null

        val activitiesQuery = FirestorePaths.activities(firestore, tripId).let { ref ->
            if (dayIndex == null) {
                ref.orderBy(FirestorePaths.FIELD_DAY_INDEX).orderBy(FirestorePaths.FIELD_ORDER_INDEX)
            } else {
                ref.whereEqualTo(FirestorePaths.FIELD_DAY_INDEX, dayIndex).orderBy(FirestorePaths.FIELD_ORDER_INDEX)
            }
        }
        val firstByDay: Map<Int, Activity> = activitiesQuery.get().await().documents
            .mapNotNull { it.toActivity(tripId) }
            .groupBy { it.dayIndex }
            .mapValues { (_, list) -> list.minBy { it.orderIndex } }

        val existing: List<TripAlarm> = if (dayIndex == null) {
            FirestorePaths.alarms(firestore, tripId).whereEqualTo(FIELD_USER_ID, u).get().await()
                .documents.mapNotNull { it.toAlarm(tripId) }
        } else {
            listOfNotNull(readAlarmOrNull(FirestorePaths.alarm(firestore, tripId, u, dayIndex).get().await(), tripId))
        }

        val result = AlarmSyncPlanner.sync(
            existing = existing.map { it.toDayAlarm() },
            firstActivities = firstByDay.values.map {
                AlarmSyncPlanner.FirstActivity(it.dayIndex, it.startTimeMin, it.travelFromPrevMin)
            },
            prep = config.toPrepSettings(),
            tripStart = trip.startDate,
            nowMillis = clock.millis(),
            lodgingLat = trip.lodgingLat,
            lodgingLng = trip.lodgingLng,
            zone = clock.zone
        )
        val existingByDay = existing.associateBy { it.dayIndex }
        for (day in result.upserts) {
            val first = firstByDay[day.dayIndex] ?: continue
            persist(trip, u, day, first.title)
        }
        for (day in result.cancelledDays) {
            val current = existingByDay[day] ?: continue
            if (current.isManual) continue
            FirestorePaths.alarms(firestore, tripId).document(current.id).delete().reportFailure("Báo thức ngày $day")
            AlarmScheduler.cancel(appContext, tripId, current.id)
        }
        return result
    }

    private fun readAlarmOrNull(snapshot: DocumentSnapshot, tripId: String): TripAlarm? =
        if (snapshot.exists()) snapshot.toAlarm(tripId) else null

    private fun persist(trip: Trip, u: String, day: AlarmSyncPlanner.DayAlarm, firstTitle: String) {
        val alarm = TripAlarm(
            id = FirestorePaths.alarmId(u, day.dayIndex), tripId = trip.id, userId = u, dayIndex = day.dayIndex,
            alarmDateMillis = alarmDateMillis(trip.startDate, day),
            wakeUpTimeMin = day.wakeUpMin, departTimeMin = day.departMin,
            firstActivityTitle = firstTitle, isManual = false, isEnabled = day.isEnabled
        )
        FirestorePaths.alarms(db(), trip.id).document(alarm.id).set(alarm.toDto())
            .reportFailure("Báo thức ngày ${day.dayIndex}")
        scheduleOrCancel(alarm, trip.title)
    }

    private fun alarmDateMillis(tripStart: LocalDate, day: AlarmSyncPlanner.DayAlarm): Long =
        AlarmTime.alarmDateMillis(tripStart, day.dayIndex, day.isWakePrevDay, clock.zone)

    private fun scheduleOrCancel(alarm: TripAlarm, tripTitle: String): Boolean {
        val trigger = AlarmTime.triggerAtMillis(alarm.alarmDateMillis, alarm.wakeUpTimeMin, clock.zone)
        return if (AlarmTime.shouldSchedule(alarm.isEnabled, trigger, clock.millis())) {
            AlarmScheduler.schedule(
                appContext, alarm.tripId, alarm.id, trigger, tripTitle,
                alarm.firstActivityTitle, AlarmTime.formatTime(alarm.wakeUpTimeMin)
            )
        } else {
            AlarmScheduler.cancel(appContext, alarm.tripId, alarm.id)
            true
        }
    }

    private fun TripAlarm.toDayAlarm() = AlarmSyncPlanner.DayAlarm(
        dayIndex = dayIndex, wakeUpMin = wakeUpTimeMin, departMin = departTimeMin,
        isManual = isManual, isEnabled = isEnabled
    )

    private fun PrepConfig.toPrepSettings() =
        AlarmSyncPlanner.PrepSettings(hygieneMin, outfitMin, breakfastMin, bufferMin)

    companion object {
        private const val MINUTES_PER_DAY = 24 * 60
        private const val FIELD_USER_ID = "userId"
        private const val FIELD_TITLE = "title"
        private const val FIELD_IS_ENABLED = "isEnabled"
        private const val FIELD_IS_MANUAL = "isManual"
        private const val FIELD_WAKE_UP_TIME_MIN = "wakeUpTimeMin"

        fun formatTime(minuteOfDay: Int): String = AlarmTime.formatTime(minuteOfDay)
    }
}
