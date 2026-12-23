package vn.udn.ute.tripmate.data.repository

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import vn.udn.ute.tripmate.data.remote.firestore.FirestorePaths
import vn.udn.ute.tripmate.data.remote.firestore.WriteEvents.reportFailure
import vn.udn.ute.tripmate.data.remote.firestore.dto.PollDto
import vn.udn.ute.tripmate.data.remote.firestore.dto.VoteDto
import vn.udn.ute.tripmate.data.remote.firestore.snapshotFlow
import vn.udn.ute.tripmate.data.remote.firestore.toPoll
import vn.udn.ute.tripmate.data.remote.firestore.toPollVote
import vn.udn.ute.tripmate.model.Poll
import vn.udn.ute.tripmate.model.PollOption
import vn.udn.ute.tripmate.model.PollStatus
import vn.udn.ute.tripmate.model.PollVote
import java.util.Date

/** Một bình chọn kèm toàn bộ phiếu (realtime). */
data class PollWithVotes(
    val poll: Poll,
    val votes: List<PollVote>,
)

/**
 * Bình chọn nhóm (H-06; DAC_TA_V7 Mục 5.3, 5.7): trips/{tripId}/polls/{pid} (kèm mảng options) và
 * polls/{pid}/votes/{uid} (ID = uid nên mỗi người một phiếu, đổi phiếu là ghi đè). Đọc bằng snapshot listener;
 * ghi KHÔNG await, lỗi (ví dụ Rules từ chối phiếu quá hạn khi đồng bộ lại) phát qua WriteEvents.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PollRepository(
    private val auth: FirebaseAuth,
    private val db: () -> FirebaseFirestore,
) {
    val currentUid: String? get() = auth.currentUser?.uid

    /** Mới nhất trước. Mỗi bình chọn một listener votes; chỉ dựng lại khi danh sách ID đổi. */
    fun observePolls(tripId: String): Flow<List<PollWithVotes>> {
        val polls =
            FirestorePaths
                .polls(db(), tripId)
                .orderBy(FIELD_CREATED_AT, Query.Direction.DESCENDING)
                .snapshotFlow()
                .map { snap -> snap.documents.mapNotNull { it.toPoll(tripId) } }
        return polls
            .map { list -> list.map { it.id } }
            .distinctUntilChanged()
            .flatMapLatest { ids ->
                if (ids.isEmpty()) {
                    flowOf(emptyMap())
                } else {
                    combine(ids.map { id -> observeVotes(tripId, id).map { id to it } }) { it.toMap() }
                }
            }.combine(polls) { votesById, list -> list.map { PollWithVotes(it, votesById[it.id].orEmpty()) } }
    }

    private fun observeVotes(
        tripId: String,
        pollId: String,
    ): Flow<List<PollVote>> =
        FirestorePaths
            .votes(db(), tripId, pollId)
            .snapshotFlow()
            .map { snap -> snap.documents.mapNotNull { it.toPollVote() } }

    /** Tạo bình chọn OPEN do uid hiện tại tạo (Rules kiểm tra). @return ID mới, null nếu chưa đăng nhập. */
    fun createPoll(
        tripId: String,
        question: String,
        deadlineAtMillis: Long,
    ): String? {
        val uid = currentUid ?: return null
        val ref = FirestorePaths.polls(db(), tripId).document()
        ref
            .set(
                PollDto(
                    question = question,
                    deadlineAt = Timestamp(Date(deadlineAtMillis)),
                    status = PollStatus.OPEN.name,
                    createdBy = uid,
                    options = emptyList(),
                    createdAt = Timestamp.now(),
                ),
            ).reportFailure("Tạo bình chọn")
        return ref.id
    }

    /**
     * Thêm phương án bằng arrayUnion: chỉ đổi trường options nên thành viên thường cũng ghi được khi còn mở (R-15).
     * ID phương án sinh ở client. @return false nếu chưa đăng nhập.
     */
    fun addOption(
        tripId: String,
        pollId: String,
        title: String,
        subtitle: String?,
    ): Boolean {
        val uid = currentUid ?: return false
        val pollRef = FirestorePaths.polls(db(), tripId).document(pollId)
        val option = PollOption(id = pollRef.collection(FirestorePaths.VOTES).document().id, title, subtitle, uid)
        pollRef
            .update(
                FIELD_OPTIONS,
                FieldValue.arrayUnion(
                    mapOf("id" to option.id, "title" to option.title, "subtitle" to option.subtitle, "addedBy" to option.addedBy),
                ),
            ).reportFailure("Thêm phương án")
        return true
    }

    /** Bỏ hoặc đổi phiếu: ghi đè votes/{uid} (Rules: chỉ uid của mình, khi OPEN và trước deadlineAt). */
    fun vote(
        tripId: String,
        pollId: String,
        optionId: String,
    ): Boolean {
        val uid = currentUid ?: return false
        FirestorePaths
            .votes(db(), tripId, pollId)
            .document(uid)
            .set(VoteDto(optionId = optionId, votedAt = Timestamp.now()))
            .reportFailure("Bỏ phiếu")
        return true
    }

    /** Đóng bình chọn (chỉ người tạo hoặc Trưởng nhóm, Rules kiểm tra). */
    fun closePoll(
        tripId: String,
        pollId: String,
    ) {
        FirestorePaths
            .polls(db(), tripId)
            .document(pollId)
            .update(FirestorePaths.FIELD_STATUS, PollStatus.CLOSED.name)
            .reportFailure("Đóng bình chọn")
    }

    private companion object {
        const val FIELD_CREATED_AT = "createdAt"
        const val FIELD_OPTIONS = "options"
    }
}
