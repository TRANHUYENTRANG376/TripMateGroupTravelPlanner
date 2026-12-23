package vn.udn.ute.tripmate.data.remote.firestore

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import vn.udn.ute.tripmate.data.remote.firestore.dto.ActivityDto
import vn.udn.ute.tripmate.data.remote.firestore.dto.AlarmDto
import vn.udn.ute.tripmate.data.remote.firestore.dto.ExpenseDto
import vn.udn.ute.tripmate.data.remote.firestore.dto.FavoriteDto
import vn.udn.ute.tripmate.data.remote.firestore.dto.MemberDto
import vn.udn.ute.tripmate.data.remote.firestore.dto.PlaceDto
import vn.udn.ute.tripmate.data.remote.firestore.dto.PollDto
import vn.udn.ute.tripmate.data.remote.firestore.dto.PrepConfigDto
import vn.udn.ute.tripmate.data.remote.firestore.dto.ReviewDto
import vn.udn.ute.tripmate.data.remote.firestore.dto.SettlementDto
import vn.udn.ute.tripmate.data.remote.firestore.dto.TripDto
import vn.udn.ute.tripmate.data.remote.firestore.dto.UserDto
import vn.udn.ute.tripmate.data.remote.firestore.dto.VoteDto
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.BudgetTier
import vn.udn.ute.tripmate.model.Expense
import vn.udn.ute.tripmate.model.FavoritePlace
import vn.udn.ute.tripmate.model.JoinStatus
import vn.udn.ute.tripmate.model.MemberRole
import vn.udn.ute.tripmate.model.PaceLevel
import vn.udn.ute.tripmate.model.PaymentMethod
import vn.udn.ute.tripmate.model.Place
import vn.udn.ute.tripmate.model.PlaceCategory
import vn.udn.ute.tripmate.model.PlaceReview
import vn.udn.ute.tripmate.model.Poll
import vn.udn.ute.tripmate.model.PollOption
import vn.udn.ute.tripmate.model.PollStatus
import vn.udn.ute.tripmate.model.PollVote
import vn.udn.ute.tripmate.model.PrepConfig
import vn.udn.ute.tripmate.model.Settlement
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.model.TripAlarm
import vn.udn.ute.tripmate.model.TripMember
import vn.udn.ute.tripmate.model.UserProfile
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.TripStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

/**
 * Ghi bằng FieldValue.serverTimestamp() thì ảnh chụp đầu tiên ở máy (trước khi server xác nhận) có trường giờ = null.
 * ESTIMATE dùng giờ máy ước tính thay cho null, nếu không toObject trả null vào trường Timestamp không-null và
 * toDate() ném NullPointerException (gặp khi gửi đánh giá: danh sách đánh giá báo lỗi).
 */
private val ESTIMATE = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE

// ---------------------------------------------------------------------------
// BAO_CAO_SUA_LOI_V7 Mục 4.4 (giữ nguyên): alarms, prepConfigs, activities
// ---------------------------------------------------------------------------

fun DocumentSnapshot.toAlarm(tripId: String): TripAlarm? {
    val dto = toObject(AlarmDto::class.java, ESTIMATE) ?: return null
    return TripAlarm(
        id = id,
        tripId = tripId,
        userId = dto.userId,
        dayIndex = dto.dayIndex,
        alarmDateMillis = dto.alarmDate.toDate().time,
        wakeUpTimeMin = dto.wakeUpTimeMin,
        departTimeMin = dto.departTimeMin,
        firstActivityTitle = dto.firstActivityTitle,
        isManual = dto.isManual,
        isEnabled = dto.isEnabled,
    )
}

fun TripAlarm.toDto() =
    AlarmDto(
        userId = userId,
        dayIndex = dayIndex,
        alarmDate = Timestamp(java.util.Date(alarmDateMillis)),
        wakeUpTimeMin = wakeUpTimeMin,
        departTimeMin = departTimeMin,
        firstActivityTitle = firstActivityTitle,
        isManual = isManual,
        isEnabled = isEnabled,
    )

fun DocumentSnapshot.toPrepConfig(): PrepConfig? =
    toObject(PrepConfigDto::class.java, ESTIMATE)?.let {
        PrepConfig(it.speedMode, it.hygieneMin, it.outfitMin, it.breakfastMin, it.bufferMin, it.autoAlarmEnabled)
    }

fun PrepConfig.toDto() =
    PrepConfigDto(
        speedMode,
        hygieneMin,
        outfitMin,
        breakfastMin,
        bufferMin,
        autoAlarmEnabled,
        Timestamp.now(),
    )

fun DocumentSnapshot.toActivity(tripId: String): Activity? {
    val d = toObject(ActivityDto::class.java, ESTIMATE) ?: return null
    return Activity(
        id = id,
        tripId = tripId,
        dayIndex = d.dayIndex,
        orderIndex = d.orderIndex,
        placeId = d.placeId,
        title = d.title,
        location = d.location,
        lat = d.lat,
        lng = d.lng,
        startTimeMin = d.startTimeMin,
        endTimeMin = d.endTimeMin,
        travelFromPrevMin = d.travelFromPrevMin,
        distanceFromPrevKm = d.distanceFromPrevKm,
        status = d.status,
        category = d.category,
        transportMode = d.transportMode,
        costEstimate = d.costEstimate,
        note = d.note,
    )
}

// ---------------------------------------------------------------------------
// Core (DAC_TA_V7 Mục 5.3, 12.3): ID lấy từ snapshot.id; enum đọc an toàn, giá trị lạ dùng mặc định.
// ---------------------------------------------------------------------------

private val VN_ZONE: ZoneId = ZoneId.of(Constants.TIME_ZONE_ID)

/** Đọc enum từ chuỗi Firestore; giá trị lạ hoặc rỗng không làm crash mà trả mặc định. */
inline fun <reified T : Enum<T>> String?.toEnumOrDefault(default: T): T = enumValues<T>().firstOrNull { it.name == this } ?: default

/** Timestamp -> ngày theo múi giờ Việt Nam (ngày chuyến lưu là 00:00 Asia/Ho_Chi_Minh). */
fun Timestamp.toLocalDateVn(): LocalDate = Instant.ofEpochSecond(seconds, nanoseconds.toLong()).atZone(VN_ZONE).toLocalDate()

/** Ngày -> Timestamp 00:00 Asia/Ho_Chi_Minh. */
fun LocalDate.toStartOfDayTimestampVn(): Timestamp = Timestamp(Date.from(atStartOfDay(VN_ZONE).toInstant()))

fun DocumentSnapshot.toUserProfile(): UserProfile? {
    val d = toObject(UserDto::class.java, ESTIMATE) ?: return null
    return UserProfile(
        uid = id,
        email = d.email,
        phoneNumber = d.phoneNumber,
        fullName = d.fullName,
        avatarUrl = d.avatarUrl,
        bankCode = d.bankCode,
        bankAccountNo = d.bankAccountNo,
        bankAccountName = d.bankAccountName,
        isDisabled = getBoolean("disabled") == true,
        isDeleted = getTimestamp("deletedAt") != null,
    )
}

/** Chuyến bị web admin xóa mềm (isDeleted = true, giữ 30 ngày) thì ẩn khỏi app như đã xóa. */
fun DocumentSnapshot.toTrip(): Trip? {
    if (getBoolean("isDeleted") == true) return null
    val d = toObject(TripDto::class.java, ESTIMATE) ?: return null
    return Trip(
        id = id,
        tripCode = d.tripCode,
        title = d.title,
        destination = d.destination,
        lodgingName = d.lodgingName,
        lodgingLat = d.lodgingLat,
        lodgingLng = d.lodgingLng,
        expectedMemberCount = d.expectedMemberCount,
        totalBudget = d.totalBudget,
        startDate = d.startDate.toLocalDateVn(),
        endDate = d.endDate.toLocalDateVn(),
        paceLevel = d.paceLevel.toEnumOrDefault(PaceLevel.BALANCED),
        budgetTier = d.budgetTier.toEnumOrDefault(BudgetTier.MODERATE),
        preferredTopics = d.preferredTopics,
        coverImageUrl = d.coverImageUrl,
        // Chỉ PLANNING hoặc CANCELLED được lưu; giá trị khác coi như PLANNING.
        storedStatus = if (d.status == TripStatus.CANCELLED.name) TripStatus.CANCELLED else TripStatus.PLANNING,
        createdBy = d.createdBy,
        memberIds = d.memberIds,
    )
}

/** Dùng khi tạo chuyến; createdAt/updatedAt do Repository gán. */
fun Trip.toDto(
    createdAt: Timestamp,
    updatedAt: Timestamp,
) = TripDto(
    tripCode = tripCode,
    title = title,
    destination = destination,
    lodgingName = lodgingName,
    lodgingLat = lodgingLat,
    lodgingLng = lodgingLng,
    expectedMemberCount = expectedMemberCount,
    totalBudget = totalBudget,
    startDate = startDate.toStartOfDayTimestampVn(),
    endDate = endDate.toStartOfDayTimestampVn(),
    paceLevel = paceLevel.name,
    budgetTier = budgetTier.name,
    preferredTopics = preferredTopics,
    coverImageUrl = coverImageUrl,
    status = if (storedStatus == TripStatus.CANCELLED) TripStatus.CANCELLED.name else TripStatus.PLANNING.name,
    createdBy = createdBy,
    memberIds = memberIds,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun DocumentSnapshot.toTripMember(): TripMember? {
    val d = toObject(MemberDto::class.java, ESTIMATE) ?: return null
    return TripMember(
        uid = id,
        nickname = d.nickname,
        role = d.role.toEnumOrDefault(MemberRole.MEMBER),
        subRole = d.subRole,
        joinStatus = d.joinStatus.toEnumOrDefault(JoinStatus.PENDING),
        isActive = d.isActive,
        joinedAtMillis = d.joinedAt.toDate().time,
        leftAtMillis = d.leftAt?.toDate()?.time,
        bankCode = d.bankCode,
        bankAccountNo = d.bankAccountNo,
        bankAccountName = d.bankAccountName,
        avatarUrl = d.avatarUrl,
    )
}

// ---------------------------------------------------------------------------
// Khuyên và Hiền (chỉ đọc): places, reviews, favorites, expenses, settlements, polls, votes
// ---------------------------------------------------------------------------

fun DocumentSnapshot.toPlace(): Place? {
    val d = toObject(PlaceDto::class.java, ESTIMATE) ?: return null
    return Place(
        id = id,
        name = d.name,
        searchKey = d.searchKey,
        address = d.address,
        category = d.category.toEnumOrDefault(PlaceCategory.SIGHTSEEING),
        latitude = d.latitude,
        longitude = d.longitude,
        openHours = d.openHours,
        suggestedDurationMin = d.suggestedDurationMin,
        ticketPrice = d.ticketPrice,
        ratingAvg = d.ratingAvg,
        reviewCount = d.reviewCount,
        highlightsNote = d.highlightsNote,
        imageUrls = d.imageUrls,
        destination = d.destination,
    )
}

fun DocumentSnapshot.toPlaceReview(placeId: String): PlaceReview? {
    val d = toObject(ReviewDto::class.java, ESTIMATE) ?: return null
    return PlaceReview(
        uid = id,
        placeId = placeId,
        rating = d.rating,
        highlightTags = d.highlightTags,
        comment = d.comment,
        authorName = d.authorName,
        authorAvatarUrl = d.authorAvatarUrl,
        createdAtMillis = d.createdAt.toDate().time,
        hidden = d.hidden,
        hiddenReason = d.hiddenReason,
        appeal = d.appeal,
    )
}

fun DocumentSnapshot.toFavoritePlace(): FavoritePlace? =
    toObject(FavoriteDto::class.java, ESTIMATE)?.let { FavoritePlace(placeId = id, savedAtMillis = it.savedAt.toDate().time) }

fun DocumentSnapshot.toExpense(tripId: String): Expense? {
    val d = toObject(ExpenseDto::class.java, ESTIMATE) ?: return null
    return Expense(
        id = id,
        tripId = tripId,
        payerId = d.payerId,
        categoryId = d.categoryId,
        title = d.title,
        amount = d.amount,
        receiptUrl = d.receiptUrl,
        expenseDateMillis = d.expenseDate.toDate().time,
        splitType = d.splitType,
        splits = d.splits,
        createdBy = d.createdBy,
        updatedAtMillis = d.updatedAt.toDate().time,
        thumbUrl = d.thumbUrl,
    )
}

/** Chiều ghi của khoản chi (Hiền, H1). createdAt/updatedAt do Repository truyền vào. */
fun Expense.toDto(
    createdAt: Timestamp,
    updatedAt: Timestamp,
) = ExpenseDto(
    payerId = payerId,
    categoryId = categoryId,
    title = title,
    amount = amount,
    receiptUrl = receiptUrl,
    thumbUrl = thumbUrl,
    expenseDate = Timestamp(Date(expenseDateMillis)),
    splitType = splitType,
    splits = splits,
    createdBy = createdBy,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun DocumentSnapshot.toSettlement(tripId: String): Settlement? {
    val d = toObject(SettlementDto::class.java, ESTIMATE) ?: return null
    return Settlement(
        id = id,
        tripId = tripId,
        fromId = d.fromId,
        toId = d.toId,
        amount = d.amount,
        paymentMethod = d.paymentMethod.toEnumOrDefault(PaymentMethod.VIETQR),
        qrPayload = d.qrPayload,
        settledAtMillis = d.settledAt.toDate().time,
    )
}

fun DocumentSnapshot.toPoll(tripId: String): Poll? {
    val d = toObject(PollDto::class.java, ESTIMATE) ?: return null
    return Poll(
        id = id,
        tripId = tripId,
        question = d.question,
        deadlineAtMillis = d.deadlineAt.toDate().time,
        status = d.status.toEnumOrDefault(PollStatus.OPEN),
        createdBy = d.createdBy,
        options = d.options.map { PollOption(it.id, it.title, it.subtitle, it.addedBy) },
        createdAtMillis = d.createdAt.toDate().time,
    )
}

fun DocumentSnapshot.toPollVote(): PollVote? =
    toObject(VoteDto::class.java, ESTIMATE)?.let { PollVote(uid = id, optionId = it.optionId, votedAtMillis = it.votedAt.toDate().time) }
