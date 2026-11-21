package vn.udn.ute.tripmate.data.repository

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
import java.util.Calendar
import java.util.Locale

class PrepRepository(
    context: Context,
    private val prepConfigsDao: PrepConfigsDao,
    private val tripAlarmsDao: TripAlarmsDao,
    private val tripActivitiesDao: TripActivitiesDao,
    private val tripsDao: TripsDao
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

        val planned =
            AlarmSyncPlanner.plan(
                existing = existing.map { it.toDayAlarm() },
                firstActivities = activityByDay.values.map { it.toFirstActivity() },
                prep = config.toPrepSettings()
            )

        val existingByDay = existing.associateBy { it.dayIndex }
        var updatedDays = 0
        for (day in planned) {
            val activity = activityByDay[day.dayIndex] ?: continue
            val current = existingByDay[day.dayIndex]
            if (day.isManual || current?.isManual == true) continue
            persistPlanned(trip, userId, current, day, activity)
            updatedDays++
        }
        return updatedDays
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
        val activity = tripActivitiesDao.getFirstActivityOfDay(tripId, dayNumber) ?: return false

        val planned =
            AlarmSyncPlanner.planDay(
                existing = existing?.toDayAlarm(),
                firstActivity = activity.toFirstActivity(),
                prep = config.toPrepSettings()
            ) ?: return false

        persistPlanned(trip, userId, existing, planned, activity)
        return true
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
                alarmDate = alarmDateFor(trip.startDate, planned.dayIndex, planned.isWakePrevDay),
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
        val triggerAtMillis = triggerAtMillis(alarm.alarmDate, alarm.wakeUpTimeMin)
        if (alarm.isEnabled && triggerAtMillis > System.currentTimeMillis()) {
            AlarmScheduler.schedule(
                context = appContext,
                alarmId = alarm.alarmId,
                triggerAtMillis = triggerAtMillis,
                tripTitle = tripTitle,
                firstActivityTitle = alarm.firstActivityTitle,
                wakeUpTimeStr = formatTime(alarm.wakeUpTimeMin)
            )
        } else {
            AlarmScheduler.cancel(appContext, alarm.alarmId)
        }
    }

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
            Calendar.getInstance().apply {
                timeInMillis = millis
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

        fun triggerAtMillis(
            alarmDate: Long,
            wakeUpTimeMin: Int
        ): Long =
            Calendar.getInstance().apply {
                timeInMillis = alarmDate
                set(Calendar.HOUR_OF_DAY, wakeUpTimeMin / 60)
                set(Calendar.MINUTE, wakeUpTimeMin % 60)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

        fun formatTime(minuteOfDay: Int): String =
            String.format(Locale.ROOT, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60)

        private fun alarmDateFor(
            tripStartDate: Long,
            dayIndex: Int,
            isWakePrevDay: Boolean
        ): Long =
            Calendar.getInstance().apply {
                timeInMillis = startOfDayMillis(tripStartDate)
                add(Calendar.DAY_OF_YEAR, dayIndex - 1 - if (isWakePrevDay) 1 else 0)
            }.timeInMillis
    }
}
