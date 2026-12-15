package vn.udn.ute.tripmate.utils

import vn.udn.ute.tripmate.model.TripAlarm

/**
 * Quy tắc của công tắc "Nhắc tôi dậy" (prepConfigs.autoAlarmEnabled, K-04/K-05). Hàm thuần để kiểm thử.
 * Công tắc chỉ điều khiển báo thức TỰ ĐỘNG; báo thức người dùng đã chỉnh tay (isManual = true) luôn được giữ,
 * người dùng tắt từng ngày ở màn Báo thức.
 */
object AutoAlarmPolicy {
    /** Tắt "Nhắc tôi dậy": những báo thức tự động phải bị xóa và hủy hẹn trên máy. */
    fun toCancelWhenAutoOff(alarms: List<TripAlarm>): List<TripAlarm> = alarms.filterNot { it.isManual }

    /** Hẹn lại (khởi động máy, đổi giờ...): báo thức tự động chỉ được hẹn khi công tắc còn bật. */
    fun mayReschedule(
        alarm: TripAlarm,
        autoAlarmEnabled: Boolean,
    ): Boolean = alarm.isManual || autoAlarmEnabled

    /** Báo thức đã biến khỏi Firestore (bị xóa, kể cả từ máy khác) thì phải hủy hẹn trên máy này. */
    fun removedIds(
        previous: Set<String>,
        current: Set<String>,
    ): Set<String> = previous - current
}
