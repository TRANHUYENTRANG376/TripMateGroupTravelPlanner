package vn.udn.ute.tripmate.model

data class TripAlarm(
    val id: String, // "{uid}_{dayIndex}"
    val tripId: String,
    val userId: String,
    val dayIndex: Int,
    val alarmDateMillis: Long, // 00:00 của ngày báo thức, múi giờ Asia/Ho_Chi_Minh
    val wakeUpTimeMin: Int,
    val departTimeMin: Int,
    val firstActivityTitle: String,
    val isManual: Boolean,
    val isEnabled: Boolean,
)

data class PrepConfig(
    val speedMode: String = "NORMAL",
    val hygieneMin: Int = 25,
    val outfitMin: Int = 20,
    val breakfastMin: Int = 30,
    val bufferMin: Int = 15,
    val autoAlarmEnabled: Boolean = true,
)

data class Activity(
    val id: String,
    val tripId: String,
    val dayIndex: Int,
    val orderIndex: Int,
    val placeId: String?,
    val title: String,
    val location: String,
    val lat: Double,
    val lng: Double,
    val startTimeMin: Int,
    val endTimeMin: Int,
    val travelFromPrevMin: Int,
    val distanceFromPrevKm: Double,
    val status: String,
    val category: String = "",
    val transportMode: String = "",
    val costEstimate: Long = 0L,
    val note: String? = null,
)
