package vn.udn.ute.tripmate.utils

import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.TripAlarm

/**
 * Số liệu thẻ "Dậy" ở màn Chuẩn bị của tôi (frame 01). Hàm thuần để kiểm thử, không đụng Android.
 * Giờ xuất phát = giờ hoạt động đầu ngày − di chuyển; giờ dậy = giờ xuất phát − chuẩn bị − đệm
 * (cùng công thức với báo thức qua AlarmSyncPlanner.planDay). Báo thức đã chỉnh tay thì hiện đúng giờ tay.
 * Chưa có hoạt động đầu ngày và không có giờ tay thì wakeMin = null để giao diện hiện "--:--" và lời nhắc.
 */
object WakeHero {
    data class Hero(
        val wakeMin: Int?,
        val departMin: Int?,
        val isWakePrevDay: Boolean,
        val prepTotalMin: Int,
        val bufferMin: Int,
        val travelMin: Int,
        val hasActivity: Boolean,
    )

    fun compute(
        firstActivity: Activity?,
        manualAlarm: TripAlarm?,
        hygieneMin: Int,
        outfitMin: Int,
        breakfastMin: Int,
        bufferMin: Int,
        lodgingKnown: Boolean,
    ): Hero {
        // Di chuyển chỉ tính khi biết nơi ở, giống hệt cách đồng bộ báo thức để thẻ và báo thức không lệch nhau.
        val travel = if (lodgingKnown) firstActivity?.travelFromPrevMin ?: 0 else 0
        val planned =
            firstActivity?.let {
                AlarmSyncPlanner.planDay(
                    existing = null,
                    firstActivity = AlarmSyncPlanner.FirstActivity(it.dayIndex, it.startTimeMin, travel),
                    prep = AlarmSyncPlanner.PrepSettings(hygieneMin, outfitMin, breakfastMin, bufferMin),
                )
            }
        val manual = manualAlarm?.takeIf { it.isManual }
        return Hero(
            wakeMin = manual?.wakeUpTimeMin ?: planned?.wakeUpMin,
            departMin = manual?.departTimeMin ?: planned?.departMin,
            isWakePrevDay = manual == null && planned?.isWakePrevDay == true,
            prepTotalMin = hygieneMin + outfitMin + breakfastMin,
            bufferMin = bufferMin,
            travelMin = travel,
            hasActivity = firstActivity != null,
        )
    }
}
