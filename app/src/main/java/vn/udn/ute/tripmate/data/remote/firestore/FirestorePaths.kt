package vn.udn.ute.tripmate.data.remote.firestore

import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Đường dẫn Firestore duy nhất của app (DAC_TA_V7 Mục 5.2, 5.3).
 * Tên collection lowerCamelCase số nhiều (Mục 4.1). Không ghép chuỗi đường dẫn ở nơi khác.
 */
object FirestorePaths {
    const val USERS = "users"
    const val FAVORITES = "favorites"
    const val PHONE_INDEX = "phoneIndex"
    const val TRIP_CODES = "tripCodes"
    const val PLACES = "places"
    const val REVIEWS = "reviews"
    const val TRIPS = "trips"
    const val MEMBERS = "members"
    const val ACTIVITIES = "activities"
    const val PREP_CONFIGS = "prepConfigs"
    const val ALARMS = "alarms"
    const val EXPENSES = "expenses"
    const val SETTLEMENTS = "settlements"
    const val POLLS = "polls"
    const val VOTES = "votes"

    // Tên trường dùng trong truy vấn và ghi một phần.
    const val FIELD_MEMBER_IDS = "memberIds"
    const val FIELD_START_DATE = "startDate"
    const val FIELD_STATUS = "status"
    const val FIELD_UPDATED_AT = "updatedAt"
    const val FIELD_FCM_TOKENS = "fcmTokens"
    const val FIELD_SEARCH_KEY = "searchKey"
    const val FIELD_DESTINATION = "destination"
    const val FIELD_DAY_INDEX = "dayIndex"
    const val FIELD_ORDER_INDEX = "orderIndex"

    /** ID tài liệu báo thức: "{uid}_{dayIndex}" (Mục 5.3; Rules bắt buộc đúng dạng). */
    fun alarmId(
        uid: String,
        dayIndex: Int,
    ): String = "${uid}_$dayIndex"

    // --- users
    fun users(db: FirebaseFirestore): CollectionReference = db.collection(USERS)

    fun user(
        db: FirebaseFirestore,
        uid: String,
    ): DocumentReference = users(db).document(uid)

    fun favorites(
        db: FirebaseFirestore,
        uid: String,
    ): CollectionReference = user(db, uid).collection(FAVORITES)

    fun favorite(
        db: FirebaseFirestore,
        uid: String,
        placeId: String,
    ): DocumentReference = favorites(db, uid).document(placeId)

    fun phoneIndex(
        db: FirebaseFirestore,
        phone: String,
    ): DocumentReference = db.collection(PHONE_INDEX).document(phone)

    // --- tripCodes, places
    fun tripCode(
        db: FirebaseFirestore,
        code: String,
    ): DocumentReference = db.collection(TRIP_CODES).document(code)

    fun places(db: FirebaseFirestore): CollectionReference = db.collection(PLACES)

    fun place(
        db: FirebaseFirestore,
        placeId: String,
    ): DocumentReference = places(db).document(placeId)

    fun reviews(
        db: FirebaseFirestore,
        placeId: String,
    ): CollectionReference = place(db, placeId).collection(REVIEWS)

    fun review(
        db: FirebaseFirestore,
        placeId: String,
        uid: String,
    ): DocumentReference = reviews(db, placeId).document(uid)

    // --- trips và subcollection
    fun trips(db: FirebaseFirestore): CollectionReference = db.collection(TRIPS)

    fun trip(
        db: FirebaseFirestore,
        tripId: String,
    ): DocumentReference = trips(db).document(tripId)

    fun members(
        db: FirebaseFirestore,
        tripId: String,
    ): CollectionReference = trip(db, tripId).collection(MEMBERS)

    fun member(
        db: FirebaseFirestore,
        tripId: String,
        uid: String,
    ): DocumentReference = members(db, tripId).document(uid)

    fun activities(
        db: FirebaseFirestore,
        tripId: String,
    ): CollectionReference = trip(db, tripId).collection(ACTIVITIES)

    fun prepConfig(
        db: FirebaseFirestore,
        tripId: String,
        uid: String,
    ): DocumentReference = trip(db, tripId).collection(PREP_CONFIGS).document(uid)

    fun alarms(
        db: FirebaseFirestore,
        tripId: String,
    ): CollectionReference = trip(db, tripId).collection(ALARMS)

    fun alarm(
        db: FirebaseFirestore,
        tripId: String,
        uid: String,
        dayIndex: Int,
    ): DocumentReference = alarms(db, tripId).document(alarmId(uid, dayIndex))

    fun expenses(
        db: FirebaseFirestore,
        tripId: String,
    ): CollectionReference = trip(db, tripId).collection(EXPENSES)

    fun settlements(
        db: FirebaseFirestore,
        tripId: String,
    ): CollectionReference = trip(db, tripId).collection(SETTLEMENTS)

    fun polls(
        db: FirebaseFirestore,
        tripId: String,
    ): CollectionReference = trip(db, tripId).collection(POLLS)

    fun votes(
        db: FirebaseFirestore,
        tripId: String,
        pollId: String,
    ): CollectionReference = polls(db, tripId).document(pollId).collection(VOTES)

    // --- Storage (DAC_TA_V7 Mục 8.2 storage.rules)
    fun avatarStoragePath(
        uid: String,
        fileName: String,
    ): String = "avatars/$uid/$fileName"

    fun tripStoragePath(
        tripId: String,
        fileName: String,
    ): String = "trips/$tripId/$fileName"

    // --- Khoản chi
    const val FIELD_EXPENSE_DATE = "expenseDate"

    /** Ảnh hóa đơn, chưa có đuôi: StorageUploader thêm ".jpg" và "_thumb.jpg". */
    fun receiptStoragePath(
        tripId: String,
        expenseId: String,
    ): String = tripStoragePath(tripId, "receipts/$expenseId")
}
