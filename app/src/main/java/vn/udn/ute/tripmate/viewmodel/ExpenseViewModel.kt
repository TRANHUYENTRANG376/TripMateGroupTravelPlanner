package vn.udn.ute.tripmate.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.data.repository.EditResult
import vn.udn.ute.tripmate.data.repository.ExpenseRepository
import vn.udn.ute.tripmate.data.repository.ScheduleRepository
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.Expense
import vn.udn.ute.tripmate.model.JoinStatus
import vn.udn.ute.tripmate.model.PaymentMethod
import vn.udn.ute.tripmate.model.Settlement
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.model.TripMember
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.expense.DebtSimplifier
import vn.udn.ute.tripmate.ui.expense.ExpenseBudgetCalculator
import vn.udn.ute.tripmate.ui.expense.ExpenseBudgetSummary
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.worker.ReceiptUploadQueue
import java.io.File

/** Ảnh chụp dữ liệu chi tiêu của một chuyến, đã tính sẵn ngân sách và dư nợ. */
data class ExpenseOverview(
    val budget: ExpenseBudgetSummary,
    val expenses: List<Expense>,
    val settlements: List<Settlement>,
    val members: List<TripMember>,
    val netBalances: Map<String, Long>,
    val suggestions: List<DebtSimplifier.DebtTx>,
    /** Khoản chi có tổng splits khác amount (hoặc amount <= 0): bị loại khỏi phép tính, UI cảnh báo để sửa. */
    val invalidExpenseIds: List<String>,
    val isBalanced: Boolean,
    /** Chuyến đang xem (tên, điểm đến cho báo cáo; createdBy là Trưởng nhóm theo Rules). */
    val trip: Trip? = null,
) {
    val leaderId: String? get() = trip?.createdBy

    fun memberName(uid: String): String = members.firstOrNull { it.uid == uid }?.nickname ?: uid
}

/**
 * Tab B Chi tiêu và các màn con (Hiền, H-01..H-04; DAC_TA_V7 Mục 7.2). tripId lấy từ SessionViewModel qua bind().
 * Kết hợp bốn luồng trip, expenses, settlements, members rồi tính dư nợ ngay trên máy; không lưu gợi ý.
 * Lỗi ghi Firestore do MainActivity hiện (WriteEvents); events ở đây chỉ là thông báo riêng của phân hệ,
 * phát qua Channel để không mất khi chuyển màn (mỗi thông báo hiện đúng một lần).
 */

/** Kết quả lưu ở màn Thêm/Sửa khoản chi. */
sealed interface SaveState {
    data object Idle : SaveState

    data object Saving : SaveState

    data class Saved(
        val expenseId: String,
    ) : SaveState

    /** updatedAt trên server khác bản đang sửa: báo và nạp lại (H-08). */
    data object Conflict : SaveState

    data class Failed(
        val message: String,
    ) : SaveState
}

@OptIn(ExperimentalCoroutinesApi::class)
class ExpenseViewModel(
    private val expenseRepository: ExpenseRepository,
    private val scheduleRepository: ScheduleRepository,
    private val receiptQueue: ReceiptUploadQueue,
) : ViewModel() {
    private val tripId = MutableStateFlow<String?>(null)
    private val retryTick = MutableStateFlow(0)
    private val _messages = Channel<UiEvent>(Channel.BUFFERED)
    val events: Flow<UiEvent> = _messages.receiveAsFlow()

    /** Bản sao khoản chi vừa xóa để HOÀN TÁC (quy tắc 10). */
    private var lastDeleted: Expense? = null

    val currentUid: String? get() = expenseRepository.currentUid

    fun bind(tripId: String?) {
        this.tripId.value = tripId
    }

    fun retry() {
        retryTick.value += 1
    }

    val overview: StateFlow<UiState<ExpenseOverview>> =
        combine(tripId, retryTick) { trip, _ -> trip }
            .flatMapLatest { trip ->
                if (trip == null) {
                    flowOf(UiState.Empty)
                } else {
                    combine(
                        expenseRepository.observeTrip(trip),
                        expenseRepository.observeExpenses(trip),
                        expenseRepository.observeSettlements(trip),
                        expenseRepository.observeMembers(trip),
                    ) { t, expenses, settlements, members ->
                        compute(t?.totalBudget ?: 0L, expenses, settlements, members).copy(trip = t)
                    }.map<ExpenseOverview, UiState<ExpenseOverview>> { UiState.Success(it) }
                        .catch { emit(UiState.Error(it.message ?: DEFAULT_ERROR)) }
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    /** Màn Dư nợ: tổng số dư ròng khác 0 thì UiState.Error thay vì crash (Mục 7.2). */
    val debts: StateFlow<UiState<ExpenseOverview>> =
        overview
            .map { state ->
                if (state is UiState.Success && !state.data.isBalanced) UiState.Error(UNBALANCED_ERROR) else state
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), UiState.Loading)

    /** Lịch trình cho báo cáo PDF (H-04): đọc qua ScheduleRepository của Khuyên, chỉ đọc. */
    val activities: StateFlow<List<Activity>> =
        tripId
            .flatMapLatest { trip ->
                if (trip == null) flowOf(emptyList()) else scheduleRepository.observeActivities(trip).catch { emit(emptyList()) }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(Constants.STATE_SUBSCRIBE_TIMEOUT_MS), emptyList())

    // --- Ghi (không await; lỗi ghi qua WriteEvents)

    fun newExpenseId(): String? = tripId.value?.let(expenseRepository::newExpenseId)

    private val _saveState = MutableStateFlow<SaveState>(SaveState.Idle)

    /** Trạng thái lưu của màn Thêm/Sửa (sửa phải chờ transaction, H-08). */
    val saveState: StateFlow<SaveState> = _saveState.asStateFlow()

    fun resetSave() {
        _saveState.value = SaveState.Idle
    }

    /**
     * Thêm: ghi ngay không await (chạy được khi mất mạng). Sửa: runTransaction so sánh updatedAt (cần mạng).
     * Ảnh mới chỉ xếp vào UploadReceiptWorker SAU khi khoản chi đã ghi; trong lúc chờ tác giả thấy ảnh tạm cục bộ.
     * @param baseUpdatedAtMillis updatedAt của bản đang sửa; null nghĩa là thêm mới.
     * @param localCopy tệp tạm của máy ảnh, xóa sau khi đã chép vào hàng chờ.
     * @param removeReceipt người dùng đã gỡ ảnh: hủy ảnh đang chờ tải (nếu có).
     * @return false nếu không gửi được (dữ liệu sai hoặc đang lưu); kết quả cuối nằm ở saveState.
     */
    fun saveExpense(
        expense: Expense,
        baseUpdatedAtMillis: Long?,
        receipt: Uri? = null,
        localCopy: File? = null,
        removeReceipt: Boolean = false,
    ): Boolean {
        if (_saveState.value == SaveState.Saving) return false
        if (baseUpdatedAtMillis == null) {
            if (!expenseRepository.createExpense(expense)) {
                _messages.trySend(UiEvent.Message(INVALID_EXPENSE))
                return false
            }
            queueReceipt(expense, receipt, localCopy)
            _saveState.value = SaveState.Saved(expense.id)
            return true
        }
        _saveState.value = SaveState.Saving
        viewModelScope.launch {
            _saveState.value =
                try {
                    when (expenseRepository.updateExpense(expense, baseUpdatedAtMillis)) {
                        EditResult.Saved -> {
                            if (removeReceipt && receipt == null) receiptQueue.cancel(expense.tripId, expense.id)
                            queueReceipt(expense, receipt, localCopy)
                            SaveState.Saved(expense.id)
                        }
                        EditResult.Conflict -> SaveState.Conflict
                        EditResult.NotFound -> SaveState.Failed(EXPENSE_GONE)
                        EditResult.Invalid -> SaveState.Failed(INVALID_EXPENSE)
                    }
                } catch (e: CancellationException) {
                    if (e is TimeoutCancellationException) SaveState.Failed(EDIT_NEEDS_NETWORK) else throw e
                } catch (e: Exception) {
                    SaveState.Failed(EDIT_NEEDS_NETWORK)
                }
        }
        return true
    }

    /** Chép ảnh vào hàng chờ trong appScope của ViewModel; lỗi chép (tệp hỏng, hết bộ nhớ) chỉ báo, không mất khoản chi. */
    private fun queueReceipt(
        expense: Expense,
        receipt: Uri?,
        localCopy: File?,
    ) {
        if (receipt == null) return
        viewModelScope.launch {
            try {
                receiptQueue.enqueue(expense.tripId, expense.id, receipt)
                localCopy?.delete()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.trySend(UiEvent.Message(RECEIPT_QUEUE_FAILED))
            }
        }
    }

    /** Ảnh tạm đang chờ tải lên (chỉ có trên máy tác giả) để hiện thay khi chưa có receiptUrl. */
    fun pendingReceipt(expense: Expense): File? =
        if (expense.receiptUrl == null) receiptQueue.pendingFile(expense.tripId, expense.id) else null

    fun deleteExpense(expense: Expense) {
        lastDeleted = expense
        receiptQueue.cancel(expense.tripId, expense.id)
        expenseRepository.deleteExpense(expense)
    }

    fun undoDelete() {
        lastDeleted?.let(expenseRepository::restoreExpense)
        lastDeleted = null
    }

    /** "Đã trả". @return ID settlement để HOÀN TÁC. */
    fun markPaid(
        tx: DebtSimplifier.DebtTx,
        method: PaymentMethod,
        qrPayload: String?,
    ): String? {
        val trip = tripId.value ?: return null
        return expenseRepository.addSettlement(trip, tx, method, qrPayload)
    }

    fun undoSettlement(settlementId: String) {
        val trip = tripId.value ?: return
        expenseRepository.deleteSettlement(trip, settlementId)
    }

    companion object {
        private const val DEFAULT_ERROR = "Không tải được dữ liệu chi tiêu"
        private const val UNBALANCED_ERROR = "Số dư không cân bằng, hãy kiểm tra các khoản chi bị lỗi"
        private const val INVALID_EXPENSE = "Khoản chi không hợp lệ: tổng phần chia phải bằng số tiền"
        private const val RECEIPT_QUEUE_FAILED = "Đã lưu khoản chi nhưng không đọc được ảnh hóa đơn, hãy thêm lại ảnh"
        private const val EXPENSE_GONE = "Khoản chi đã bị xóa"
        const val EDIT_NEEDS_NETWORK = "Cần kết nối mạng để sửa khoản chi"
        const val CONFLICT = "Khoản chi vừa được người khác sửa"

        /** Rules: chỉ người tạo hoặc Trưởng nhóm được sửa/xóa khoản chi. */
        fun canEditExpense(
            uid: String?,
            expense: Expense,
            leaderId: String?,
        ): Boolean = uid != null && (expense.createdBy == uid || leaderId == uid)

        /** Rules: chỉ bên trả, bên nhận hoặc Trưởng nhóm được tạo/xóa settlement. */
        fun canSettle(
            uid: String?,
            fromId: String,
            toId: String,
            leaderId: String?,
        ): Boolean = uid != null && (uid == fromId || uid == toId || uid == leaderId)

        /** Hàm thuần (test JVM): chỉ khoản hợp lệ được tính; dư nợ dùng toàn bộ thành viên APPROVED. */
        internal fun compute(
            totalBudget: Long,
            expenses: List<Expense>,
            settlements: List<Settlement>,
            members: List<TripMember>,
        ): ExpenseOverview {
            val records = expenses.associate { it.id to DebtSimplifier.ExpenseRecord(it.payerId, it.amount, it.splits) }
            val invalidIds = records.filterValues { !it.isValid }.keys.toList()
            val valid = records.values.filter { it.isValid }
            val approved = members.filter { it.joinStatus == JoinStatus.APPROVED }.map { it.uid }
            val net =
                DebtSimplifier.computeNetBalances(
                    approved,
                    valid,
                    settlements.map { DebtSimplifier.DebtTx(it.fromId, it.toId, it.amount) },
                )
            val balanced = DebtSimplifier.isBalanced(net)
            return ExpenseOverview(
                budget = ExpenseBudgetCalculator.calculate(totalBudget.coerceAtLeast(0L), valid.sumOf { it.amount }),
                expenses = expenses,
                settlements = settlements,
                members = members,
                netBalances = net,
                suggestions = if (balanced) DebtSimplifier.simplifyDebts(net) else emptyList(),
                invalidExpenseIds = invalidIds,
                isBalanced = balanced,
            )
        }
    }
}
