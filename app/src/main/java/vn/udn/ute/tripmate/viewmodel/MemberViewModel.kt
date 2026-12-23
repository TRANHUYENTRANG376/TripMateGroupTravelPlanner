package vn.udn.ute.tripmate.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.remote.functions.LeaveTripBlockedException
import vn.udn.ute.tripmate.data.repository.MemberActionException
import vn.udn.ute.tripmate.data.repository.PollRepository
import vn.udn.ute.tripmate.data.repository.PollWithVotes
import vn.udn.ute.tripmate.data.repository.TripMemberDataSource
import vn.udn.ute.tripmate.model.JoinStatus
import vn.udn.ute.tripmate.model.Poll
import vn.udn.ute.tripmate.model.PollStatus
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.model.TripMember
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.member.OptionTally
import vn.udn.ute.tripmate.ui.member.PollLogic
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.FormValidator
import vn.udn.ute.tripmate.utils.toCurrencyVn
import java.time.Clock
import java.time.ZoneId

/** Dữ liệu màn Thành viên (frame 28): đã duyệt và chờ duyệt tách riêng (Multi-ViewType). */
data class MemberScreen(
    val trip: Trip?,
    val approved: List<TripMember>,
    val pending: List<TripMember>,
    val myUid: String?,
) {
    val isLeader: Boolean get() = myUid != null && trip?.createdBy == myUid
    val leaderId: String? get() = trip?.createdBy
}

/** Thẻ một bình chọn (frame 32). */
data class PollCard(
    val poll: Poll,
    val creatorName: String,
    val isClosed: Boolean,
    val canClose: Boolean,
    val totalVotes: Int,
    val options: List<OptionTally>,
    val myOptionId: String?,
)

/** Trạng thái màn Nhập mã (frame 30). */
sealed interface JoinState {
    data object Idle : JoinState

    data object Loading : JoinState

    data class Sent(
        val tripId: String,
        val joinStatus: String,
        val tripName: String = "",
    ) : JoinState

    data class Failed(
        val message: String,
    ) : JoinState
}

sealed interface MemberEvent {
    data class Message(
        val text: String,
    ) : MemberEvent

    /** Rời nhóm thành công: màn gọi về Trang chủ. */
    data object Left : MemberEvent
}

/**
 * Thành viên, mời QR, tham gia bằng mã, quét QR (H-05; frame 28–31) và Bình chọn nhóm (H-06, frame 32).
 * Thao tác cần mạng (Cloud Functions) nên có trạng thái đang chạy và báo lỗi rõ ràng, không ghi Firestore trực tiếp.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MemberViewModel(
    private val dataSource: TripMemberDataSource,
    private val pollRepository: PollRepository,
    private val clock: Clock = Clock.system(ZoneId.of(Constants.TIME_ZONE_ID)),
) : ViewModel() {
    private val tripId = MutableStateFlow<String?>(null)
    private val retryTick = MutableStateFlow(0)
    private val _events = Channel<MemberEvent>(Channel.BUFFERED)
    val events: Flow<MemberEvent> = _events.receiveAsFlow()

    /** uid đang được duyệt/từ chối, để khóa nút tránh bấm hai lần. */
    private val _busyUids = MutableStateFlow<Set<String>>(emptySet())
    val busyUids: StateFlow<Set<String>> = _busyUids.asStateFlow()

    private val _leaving = MutableStateFlow(false)
    val leaving: StateFlow<Boolean> = _leaving.asStateFlow()

    private val _joinState = MutableStateFlow<JoinState>(JoinState.Idle)
    val joinState: StateFlow<JoinState> = _joinState.asStateFlow()

    fun bind(tripId: String?) {
        this.tripId.value = tripId
    }

    fun retry() {
        retryTick.value += 1
    }

    val screen: StateFlow<UiState<MemberScreen>> =
        combine(tripId, retryTick) { trip, _ -> trip }
            .flatMapLatest { trip ->
                if (trip == null) {
                    flowOf(UiState.Empty)
                } else {
                    combine(dataSource.observeTrip(trip), dataSource.observeMembers(trip)) { t, members ->
                        split(t, members, dataSource.currentUid)
                    }.map<MemberScreen, UiState<MemberScreen>> { UiState.Success(it) }
                        .catch { emit(UiState.Error(it.message ?: LOAD_ERROR)) }
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    fun review(
        target: TripMember,
        approve: Boolean,
    ) {
        val trip = tripId.value ?: return
        if (target.uid in _busyUids.value) return
        _busyUids.update { it + target.uid }
        viewModelScope.launch {
            try {
                dataSource.review(trip, target.uid, approve)
                _events.trySend(MemberEvent.Message(if (approve) "Đã duyệt ${target.nickname}" else "Đã từ chối ${target.nickname}"))
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) _events.trySend(MemberEvent.Message(NETWORK_ERROR)) else throw e
            } catch (e: Exception) {
                _events.trySend(MemberEvent.Message(errorMessage(e)))
            } finally {
                _busyUids.update { it - target.uid }
            }
        }
    }

    fun leave() {
        val trip = tripId.value ?: return
        if (_leaving.value) return
        _leaving.value = true
        viewModelScope.launch {
            try {
                dataSource.leave(trip)
                _events.trySend(MemberEvent.Left)
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) _events.trySend(MemberEvent.Message(NETWORK_ERROR)) else throw e
            } catch (e: Exception) {
                _events.trySend(MemberEvent.Message(errorMessage(e)))
            } finally {
                _leaving.value = false
            }
        }
    }

    /** Kiểm tra mẫu TRIP-XXXX ở máy trước (FormValidator, TC-13) rồi mới tra tripCodes. */
    fun join(rawCode: String) {
        if (_joinState.value == JoinState.Loading) return
        val code = FormValidator.normalizeTripCode(rawCode)
        if (!FormValidator.validateTripCode(code)) {
            _joinState.value = JoinState.Failed(INVALID_CODE)
            return
        }
        _joinState.value = JoinState.Loading
        viewModelScope.launch {
            _joinState.value =
                try {
                    val result = dataSource.joinByCode(code)
                    JoinState.Sent(result.tripId, result.joinStatus, result.tripName)
                } catch (e: CancellationException) {
                    if (e is TimeoutCancellationException) JoinState.Failed(NETWORK_ERROR) else throw e
                } catch (e: Exception) {
                    JoinState.Failed(errorMessage(e))
                }
        }
    }

    fun resetJoin() {
        _joinState.value = JoinState.Idle
    }

    // ---------- Bình chọn nhóm (H-06, frame 32)

    /** Nhịp 30 giây để bình chọn tự chuyển sang "đã đóng" khi tới deadlineAt mà không cần snapshot mới. */
    private val ticker: Flow<Long> =
        flow {
            while (true) {
                emit(clock.millis())
                delay(POLL_TICK_MS)
            }
        }

    val polls: StateFlow<UiState<List<PollCard>>> =
        combine(tripId, retryTick) { trip, _ -> trip }
            .flatMapLatest { trip ->
                if (trip == null) {
                    flowOf(UiState.Empty)
                } else {
                    combine(
                        pollRepository.observePolls(trip),
                        dataSource.observeMembers(trip),
                        dataSource.observeTrip(trip),
                        ticker,
                    ) { list, members, t, now -> toCards(list, members, t?.createdBy, pollRepository.currentUid, now) }
                        .map<List<PollCard>, UiState<List<PollCard>>> { if (it.isEmpty()) UiState.Empty else UiState.Success(it) }
                        .catch { emit(UiState.Error(it.message ?: POLL_LOAD_ERROR)) }
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    private fun card(pollId: String): PollCard? = (polls.value as? UiState.Success)?.data?.firstOrNull { it.poll.id == pollId }

    /** @return lỗi kiểm tra để hiện ở ô nhập; null nghĩa là đã gửi lệnh ghi (không await). */
    fun createPoll(
        question: String,
        deadlineAtMillis: Long?,
    ): PollLogic.Invalid? {
        val trip = tripId.value ?: return null
        PollLogic.validatePoll(question, deadlineAtMillis, clock.millis())?.let { return it }
        val deadline = deadlineAtMillis ?: return PollLogic.Invalid.DeadlineTooSoon
        if (pollRepository.createPoll(trip, PollLogic.normalize(question), deadline) == null) {
            _events.trySend(MemberEvent.Message(NOT_SIGNED_IN))
        }
        return null
    }

    fun addOption(
        pollId: String,
        title: String,
        subtitle: String?,
    ): PollLogic.Invalid? {
        val trip = tripId.value ?: return null
        val poll = card(pollId)?.poll ?: return PollLogic.Invalid.Closed
        PollLogic.validateOption(poll, title, subtitle, clock.millis())?.let { return it }
        val sub = subtitle?.let(PollLogic::normalize)?.takeIf { it.isNotEmpty() }
        if (!pollRepository.addOption(trip, pollId, PollLogic.normalize(title), sub)) {
            _events.trySend(MemberEvent.Message(NOT_SIGNED_IN))
        }
        return null
    }

    /** Bỏ hoặc đổi phiếu; bấm lại đúng phương án đang chọn thì bỏ qua (Rules không cho xóa phiếu). */
    fun vote(
        pollId: String,
        optionId: String,
    ) {
        val trip = tripId.value ?: return
        val c = card(pollId) ?: return
        if (PollLogic.isClosed(c.poll, clock.millis())) {
            _events.trySend(MemberEvent.Message(POLL_CLOSED))
            return
        }
        if (c.myOptionId == optionId) return
        if (!pollRepository.vote(trip, pollId, optionId)) _events.trySend(MemberEvent.Message(NOT_SIGNED_IN))
    }

    fun closePoll(pollId: String) {
        val trip = tripId.value ?: return
        val c = card(pollId) ?: return
        if (!c.canClose || c.poll.status == PollStatus.CLOSED) return
        pollRepository.closePoll(trip, pollId)
    }

    companion object {
        private const val LOAD_ERROR = "Không tải được danh sách thành viên"
        const val NETWORK_ERROR = "Cần kết nối mạng để thực hiện thao tác này"
        const val INVALID_CODE = "Mã chuyến phải có dạng TRIP-XXXX"
        const val POLL_CLOSED = "Bình chọn đã đóng, không bỏ phiếu được nữa"
        private const val POLL_LOAD_ERROR = "Không tải được bình chọn"
        private const val NOT_SIGNED_IN = "Phiên đăng nhập đã hết, hãy đăng nhập lại"
        private const val POLL_TICK_MS = 30_000L

        /** Hàm thuần (test JVM): ghép bình chọn, phiếu và tên thành viên thành thẻ hiển thị. */
        internal fun toCards(
            list: List<PollWithVotes>,
            members: List<TripMember>,
            leaderId: String?,
            myUid: String?,
            nowMillis: Long,
        ): List<PollCard> {
            val names = members.associate { it.uid to it.nickname }
            return list.map { (poll, votes) ->
                val options = PollLogic.tally(poll, votes, myUid)
                PollCard(
                    poll = poll,
                    creatorName = names[poll.createdBy].orEmpty(),
                    isClosed = PollLogic.isClosed(poll, nowMillis),
                    canClose = PollLogic.canClose(poll, myUid, leaderId),
                    totalVotes = options.sumOf { it.votes },
                    options = options,
                    myOptionId = PollLogic.myVote(poll, votes, myUid),
                )
            }
        }

        /** Hàm thuần (test JVM): đã duyệt (đang hoạt động trước, rồi người đã rời) và chờ duyệt; bỏ REJECTED. */
        internal fun split(
            trip: Trip?,
            members: List<TripMember>,
            myUid: String?,
        ): MemberScreen {
            val leader = trip?.createdBy
            val approved =
                members
                    .filter { it.joinStatus == JoinStatus.APPROVED }
                    .sortedWith(
                        compareByDescending<TripMember> { it.isActive }
                            .thenByDescending { it.uid == leader }
                            .thenBy { it.nickname.lowercase() },
                    )
            val pending = members.filter { it.joinStatus == JoinStatus.PENDING }.sortedBy { it.joinedAtMillis }
            return MemberScreen(trip, approved, pending, myUid)
        }

        /** MemberActionException và HttpsError đã có câu tiếng Việt; lỗi khác (mạng) đổi thành câu chung. */
        internal fun errorMessage(e: Throwable): String =
            when {
                e is MemberActionException -> e.message ?: NETWORK_ERROR
                e is LeaveTripBlockedException ->
                    "Bạn còn số dư ${e.balance.toCurrencyVn()} chưa tất toán, hãy thanh toán xong rồi mới rời nhóm"
                e is FirebaseFunctionsException && e.code in SERVER_MESSAGE_CODES -> e.message ?: NETWORK_ERROR
                else -> NETWORK_ERROR
            }

        // lazy: enum Code chỉ khởi tạo khi thật sự gặp lỗi Functions (trên JVM test nó cần lớp Android).
        private val SERVER_MESSAGE_CODES by lazy {
            setOf(
                FirebaseFunctionsException.Code.NOT_FOUND,
                FirebaseFunctionsException.Code.ALREADY_EXISTS,
                FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED,
                FirebaseFunctionsException.Code.FAILED_PRECONDITION,
                FirebaseFunctionsException.Code.PERMISSION_DENIED,
                FirebaseFunctionsException.Code.INVALID_ARGUMENT,
                FirebaseFunctionsException.Code.UNAUTHENTICATED,
            )
        }
    }
}
