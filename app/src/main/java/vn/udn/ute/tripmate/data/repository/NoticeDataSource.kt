package vn.udn.ute.tripmate.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import vn.udn.ute.tripmate.data.remote.firestore.FirestorePaths
import vn.udn.ute.tripmate.data.remote.firestore.toExpense
import vn.udn.ute.tripmate.data.remote.firestore.toPoll
import vn.udn.ute.tripmate.data.remote.firestore.toTripMember
import vn.udn.ute.tripmate.model.JoinStatus
import vn.udn.ute.tripmate.model.PollStatus
import vn.udn.ute.tripmate.ui.member.NoticeItem
import vn.udn.ute.tripmate.ui.member.NoticeKind

/**
 * CHẾ ĐỘ SPARK (S3, thay cho FCM của onExpenseCreated / onPollCreated / joinTripByCode): nguồn sự kiện để báo
 * trong app, đọc bằng snapshot listener của chuyến đang chọn.
 * Chỉ nhận dữ liệu đã xác nhận từ server (bỏ snapshot từ cache) để lần ghi mốc đầu tiên không bị thiếu rồi
 * báo lại hàng loạt; vì vậy ngoại tuyến thì không báo gì.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NoticeDataSource(
    private val auth: FirebaseAuth,
    private val db: () -> FirebaseFirestore,
    private val tripRepository: TripRepository,
) {
    val currentUid: String? get() = auth.currentUser?.uid

    /** Mọi sự kiện hiện có của chuyến; yêu cầu tham gia chỉ dành cho Trưởng nhóm. */
    fun observeItems(
        tripId: String,
        uid: String,
    ): Flow<List<NoticeItem>> {
        val expenses =
            FirestorePaths.expenses(db(), tripId).serverSnapshots().map { snap ->
                snap.documents
                    .mapNotNull { it.toExpense(tripId) }
                    .map {
                        NoticeItem(
                            "e:${it.id}",
                            NoticeKind.EXPENSE,
                            it.createdBy != uid && uid in it.splits,
                            it.title,
                            it.amount,
                            it.updatedAtMillis,
                        )
                    }
            }
        val polls =
            FirestorePaths.polls(db(), tripId).serverSnapshots().map { snap ->
                snap.documents
                    .mapNotNull { it.toPoll(tripId) }
                    .map {
                        NoticeItem(
                            "p:${it.id}",
                            NoticeKind.POLL,
                            it.createdBy != uid && it.status == PollStatus.OPEN,
                            it.question,
                            atMillis = it.createdAtMillis,
                        )
                    }
            }
        val requests =
            tripRepository
                .observeTrip(tripId)
                .map { it?.createdBy == uid }
                .flatMapLatest { isLeader ->
                    if (!isLeader) {
                        flowOf(emptyList())
                    } else {
                        FirestorePaths.members(db(), tripId).serverSnapshots().map { snap ->
                            snap.documents
                                .mapNotNull { it.toTripMember() }
                                .filter { it.joinStatus == JoinStatus.PENDING }
                                // joinedAt trong key: bị từ chối rồi xin lại thì báo lần nữa.
                                .map {
                                    NoticeItem(
                                        "m:${it.uid}:${it.joinedAtMillis}",
                                        NoticeKind.JOIN_REQUEST,
                                        true,
                                        it.nickname,
                                        atMillis = it.joinedAtMillis,
                                    )
                                }
                        }
                    }
                }
        return combine(expenses, polls, requests) { e, p, m -> e + p + m }
    }

    private fun Query.serverSnapshots(): Flow<QuerySnapshot> =
        callbackFlow {
            val registration =
                addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                    if (error != null) {
                        close(error)
                    } else if (snapshot != null && !snapshot.metadata.isFromCache) {
                        trySend(snapshot)
                    }
                }
            awaitClose { registration.remove() }
        }
}
