package vn.udn.ute.tripmate.utils

import java.time.LocalDate

enum class TripStatus { PLANNING, ONGOING, COMPLETED, CANCELLED }

// Firestore chỉ lưu PLANNING hoặc CANCELLED; ONGOING và COMPLETED suy ra từ ngày.
fun effectiveStatus(
    stored: TripStatus,
    startDate: LocalDate,
    endDate: LocalDate,
    today: LocalDate,
): TripStatus =
    when {
        stored == TripStatus.CANCELLED -> TripStatus.CANCELLED
        today.isBefore(startDate) -> TripStatus.PLANNING
        today.isAfter(endDate) -> TripStatus.COMPLETED
        else -> TripStatus.ONGOING
    }
