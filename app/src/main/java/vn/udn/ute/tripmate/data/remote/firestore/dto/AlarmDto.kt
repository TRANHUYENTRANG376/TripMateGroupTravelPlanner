package vn.udn.ute.tripmate.data.remote.firestore.dto

import com.google.firebase.Timestamp
import com.google.firebase.firestore.PropertyName

data class AlarmDto(
    val userId: String = "",
    val dayIndex: Int = 0,
    val alarmDate: Timestamp = Timestamp(0, 0),
    val wakeUpTimeMin: Int = 0,
    val departTimeMin: Int = 0,
    val firstActivityTitle: String = "",
    @get:PropertyName("isManual") @set:PropertyName("isManual") var isManual: Boolean = false,
    @get:PropertyName("isEnabled") @set:PropertyName("isEnabled") var isEnabled: Boolean = true,
)

data class PrepConfigDto(
    val speedMode: String = "NORMAL",
    val hygieneMin: Int = 25,
    val outfitMin: Int = 20,
    val breakfastMin: Int = 30,
    val bufferMin: Int = 15,
    val autoAlarmEnabled: Boolean = true,
    val updatedAt: Timestamp = Timestamp(0, 0),
)

data class ActivityDto(
    val dayIndex: Int = 1,
    val orderIndex: Int = 1,
    val placeId: String? = null,
    val title: String = "",
    val category: String = "",
    val location: String = "",
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val startTimeMin: Int = 0,
    val endTimeMin: Int = 0,
    val transportMode: String = "",
    val travelFromPrevMin: Int = 0,
    val distanceFromPrevKm: Double = 0.0,
    val costEstimate: Long = 0L,
    val note: String? = null,
    val status: String = "PENDING",
    val updatedAt: Timestamp = Timestamp(0, 0),
)
