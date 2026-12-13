package vn.udn.ute.tripmate.data.local.repository

import android.content.Context
import kotlinx.coroutines.flow.Flow
import vn.udn.ute.tripmate.data.local.dao.PrepConfigsDao
import vn.udn.ute.tripmate.data.local.dao.TripActivitiesDao
import vn.udn.ute.tripmate.data.local.dao.TripAlarmsDao
import vn.udn.ute.tripmate.data.local.dao.TripsDao
import vn.udn.ute.tripmate.data.local.entity.PrepConfigsEntity
import vn.udn.ute.tripmate.data.local.entity.TripActivitiesEntity
import vn.udn.ute.tripmate.data.local.entity.TripAlarmsEntity
import vn.udn.ute.tripmate.data.local.entity.TripsEntity
import vn.udn.ute.tripmate.utils.AlarmScheduler
import vn.udn.ute.tripmate.utils.AlarmSyncPlanner
import vn.udn.ute.tripmate.utils.AlarmTime
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

class PrepRepository(
    context: Context,
    private val prepConfigsDao: PrepConfigsDao,
    private val tripAlarmsDao: TripAlarmsDao,
    private val tripActivitiesDao: TripActivitiesDao,
    private val tripsDao: TripsDao,

    private val clock: Clock = Clock.system(AlarmTime.VN_ZONE)
) {
    private val appContext = context.applicationContext

    suspend fun getPrepConfig(
        tripId: Long,
        userId: Long
    ): PrepConfigsEntity? = prepConfigsDao.getConfig(tripId, userId)

    suspend fun getPrepConfigOrDefault(
        tripId: Long,
        userId: Long
    ): PrepConfigsEntity =
        prepConfigsDao.getConfig(tripId, userId)
            ?: PrepConfigsEntity(tripId = tripId, userId = userId, updatedAt = System.currentTimeMillis())

    suspend fun savePrepConfig(config: PrepConfigsEntity): PrepConfigsEntity {
        val now = System.currentTimeMillis()
        val existing = prepConfigsDao.getConfig(config.tripId, config.userId)
        return if (existing == null) {
            val toInsert = config.copy(prepConfigId = 0, updatedAt = now)
            toInsert.copy(prepConfigId = prepConfigsDao.insertConfig(toInsert))
        } else {
            val toUpdate = config.copy(prepConfigId = existing.prepConfigId, updatedAt = now)
            prepConfigsDao.updateConfig(toUpdate)
            toUpdate
        }
    }

    suspend fun saveAndApplyToTrip(config: PrepConfigsEntity): Int {
        val saved = savePrepConfig(config)
        return if (saved.autoAlarmEnabled) syncAlarmsForTrip(saved.tripId, saved.userId) else 0
    }

    suspend fun syncAlarmsForTrip(
        tripId: Long,
        userId: Long
    ): Int {
        val config = prepConfigsDao.getConfig(tripId, userId) ?: return 0
        val trip = tripsDao.getTripById(tripId) ?: return 0
        val existing = tripAlarmsDao.getAlarmsOnce(tripId, userId)
        val activityByDay = tripActivitiesDao.getFirstActivitiesByTrip(tripId).associateBy { it.dayIndex }
        return applySync(trip, userId, existing, activityByDay, config)
    }

    suspend fun syncAlarmForDay(
        tripId: Long,
        userId: Long,
        dayNumber: Int
    ): Boolean {
        val existing = tripAlarmsDao.getAlarm(tripId, userId, dayNumber)
        if (existing?.isManual == true) return false

        val config = prepConfigsDao.getConfig(tripId, userId) ?: return false
        if (!config.autoAlarmEnabled) return false

        val trip = tripsDao.getTripById(tripId) ?: return false

        val activity = tripActivitiesDao.getFirstActivityOfDay(tripId, dayNumber)
        val activityByDay = listOfNotNull(activity).associateBy { it.dayIndex }
        return applySync(trip, userId, listOfNotNull(existing), activityByDay, config) > 0
    }

    private suspend fun applySync(
        trip: TripsEntity,
        userId: Long,
        existing: List<TripAlarmsEntity>,
        activityByDay: Map<Int, TripActivitiesEntity>,
        config: PrepConfigsEntity
    ): Int {
        val result =
            AlarmSyncPlanner.sync(
                existing = existing.map { it.toDayAlarm() },
                firstActivities = activityByDay.values.map { it.toFirstActivity() },
                prep = config.toPrepSettings(),
                tripStart = trip.startLocalDate(),
                nowMillis = clock.millis(),
                lodgingLat = trip.lodgingLat,
                lodgingLng = trip.lodgingLng,
                zone = clock.zone
            )
        val existingByDay = existing.associateBy { it.dayIndex }
        var changedDays = 0
        for (day in result.upserts) {
            val activity = activityByDay[day.dayIndex] ?: continue
            persistPlanned(trip, userId, existingByDay[day.dayIndex], day, activity)
            changedDays++
        }
        for (dayIndex in result.cancelledDays) {
            val current = existingByDay[dayIndex] ?: continue
            if (current.isManual) continue
            tripAlarmsDao.deleteAlarm(current.alarmId)
            AlarmScheduler.cancel(appContext, current.tripId.toString(), current.alarmId.toString())
            changedDays++
        }
        return changedDays
    }

    fun observeAlarms(
        tripId: Long,
        userId: Long
    ): Flow<List<TripAlarmsEntity>> = tripAlarmsDao.getAlarmsByTripAndUser(tripId, userId)

    suspend fun setAlarmEnabled(
        alarm: TripAlarmsEntity,
        enabled: Boolean
    ): TripAlarmsEntity {
        tripAlarmsDao.setAlarmEnabled(alarm.alarmId, enabled)
        val updated = alarm.copy(isEnabled = enabled)
        scheduleOrCancel(updated, tripsDao.getTripById(alarm.tripId)?.title.orEmpty())
        return updated
    }

    suspend fun updateAlarmTimeManually(
        alarm: TripAlarmsEntity,
        wakeUpTimeMin: Int
    ): TripAlarmsEntity {
        require(wakeUpTimeMin in 0 until MINUTES_PER_DAY)
        val updated = alarm.copy(wakeUpTimeMin = wakeUpTimeMin, isManual = true)
        tripAlarmsDao.updateAlarm(updated)
        scheduleOrCancel(updated, tripsDao.getTripById(alarm.tripId)?.title.orEmpty())
        return updated
    }

    private suspend fun persistPlanned(
        trip: TripsEntity,
        userId: Long,
        current: TripAlarmsEntity?,
        planned: AlarmSyncPlanner.DayAlarm,
        activity: TripActivitiesEntity
    ): TripAlarmsEntity {
        val base =
            TripAlarmsEntity(
                alarmId = current?.alarmId ?: 0,
                tripId = trip.tripId,
                userId = userId,
                dayIndex = planned.dayIndex,
                alarmDate = AlarmTime.alarmDateMillis(trip.startLocalDate(), planned.dayIndex, planned.isWakePrevDay, clock.zone),
                wakeUpTimeMin = planned.wakeUpMin,
                departTimeMin = planned.departMin,
                firstActivityTitle = activity.title,
                isManual = false,
                isEnabled = planned.isEnabled
            )
        val saved =
            if (current == null) {
                base.copy(alarmId = tripAlarmsDao.insertAlarm(base))
            } else {
                tripAlarmsDao.updateAlarm(base)
                base
            }
        scheduleOrCancel(saved, trip.title)
        return saved
    }

    private fun scheduleOrCancel(
        alarm: TripAlarmsEntity,
        tripTitle: String
    ) {
        val triggerAtMillis = AlarmTime.triggerAtMillis(alarm.alarmDate, alarm.wakeUpTimeMin, clock.zone)
        if (AlarmTime.shouldSchedule(alarm.isEnabled, triggerAtMillis, clock.millis())) {
            AlarmScheduler.schedule(
                context = appContext,
                tripId = alarm.tripId.toString(),
                alarmId = alarm.alarmId.toString(),
                triggerAtMillis = triggerAtMillis,
                tripTitle = tripTitle,
                firstActivityTitle = alarm.firstActivityTitle,
                wakeUpTimeStr = AlarmTime.formatTime(alarm.wakeUpTimeMin)
            )
        } else {
            AlarmScheduler.cancel(appContext, alarm.tripId.toString(), alarm.alarmId.toString())
        }
    }

    private fun TripsEntity.startLocalDate(): LocalDate =
        Instant.ofEpochMilli(startDate).atZone(clock.zone).toLocalDate()

    private fun TripAlarmsEntity.toDayAlarm() =
        AlarmSyncPlanner.DayAlarm(
            dayIndex = dayIndex,
            wakeUpMin = wakeUpTimeMin,
            departMin = departTimeMin,
            isManual = isManual,
            isEnabled = isEnabled
        )

    private fun TripActivitiesEntity.toFirstActivity() =
        AlarmSyncPlanner.FirstActivity(
            dayIndex = dayIndex,
            startTimeMin = startTimeMin,
            travelFromLodgingMin = travelFromPrevMin
        )

    private fun PrepConfigsEntity.toPrepSettings() =
        AlarmSyncPlanner.PrepSettings(
            hygieneMin = hygieneMin,
            outfitMin = outfitMin,
            breakfastMin = breakfastMin,
            bufferMin = bufferMin
        )

    companion object {
        private const val MINUTES_PER_DAY = 24 * 60

        fun startOfDayMillis(millis: Long): Long =
            Instant.ofEpochMilli(millis).atZone(AlarmTime.VN_ZONE).toLocalDate()
                .atStartOfDay(AlarmTime.VN_ZONE).toInstant().toEpochMilli()

        fun triggerAtMillis(
            alarmDate: Long,
            wakeUpTimeMin: Int
        ): Long = AlarmTime.triggerAtMillis(alarmDate, wakeUpTimeMin)

        fun formatTime(minuteOfDay: Int): String = AlarmTime.formatTime(minuteOfDay)
    }
}
