package vn.udn.ute.tripmate.data.repository

import android.net.Uri
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import vn.udn.ute.tripmate.data.remote.firestore.FirestorePaths
import vn.udn.ute.tripmate.data.remote.firestore.WriteEvents.reportFailure
import vn.udn.ute.tripmate.data.remote.firestore.dto.SettlementDto
import vn.udn.ute.tripmate.data.remote.firestore.snapshotFlow
import vn.udn.ute.tripmate.data.remote.firestore.toDto
import vn.udn.ute.tripmate.data.remote.firestore.toExpense
import vn.udn.ute.tripmate.data.remote.firestore.toSettlement
import vn.udn.ute.tripmate.data.remote.storage.StorageUploader
import vn.udn.ute.tripmate.data.remote.storage.UploadedImage
import vn.udn.ute.tripmate.model.Expense
import vn.udn.ute.tripmate.model.PaymentMethod
import vn.udn.ute.tripmate.model.Settlement
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.model.TripMember
import vn.udn.ute.tripmate.ui.expense.DebtSimplifier
import vn.udn.ute.tripmate.utils.Constants
import java.util.Date

/**
 * Chi tiêu và tất toán (H-01, H-03; DAC_TA_V7 Mục 5.3, 7.2, 12.2).
 * trips/{tripId}/expenses (splits là map uid -> Long nằm trong tài liệu) và trips/{tripId}/settlements.
 * Đọc bằng snapshot listener (callbackFlow + awaitClose trong snapshotFlow). Ghi KHÔNG await: UI cập nhật từ
 * snapshot cục bộ, lỗi phát qua WriteEvents. Thành viên và chuyến chỉ đọc lại từ TripRepository (dùng chung listener).
 */
class ExpenseRepository(
    private val auth: FirebaseAuth,
    private val db: () -> FirebaseFirestore,
    private val tripRepository: TripRepository,
    private val storageUploader: StorageUploader,
) {
    private val uid: String? get() = auth.currentUser?.uid

    val currentUid: String? get() = uid

    /**
     * Ảnh hóa đơn (H-02): nén rồi tải lên trips/{tripId}/receipts/{expenseId}(.jpg, _thumb.jpg) bằng StorageUploader.
     * Cần mạng (có withTimeout bên trong); khoản chi đã được ghi trước nên mất mạng vẫn không mất dữ liệu chi tiêu.
     */
    suspend fun uploadReceipt(
        tripId: String,
        expenseId: String,
        source: Uri,
    ): UploadedImage = storageUploader.uploadImage(source, FirestorePaths.receiptStoragePath(tripId, expenseId))

    /** Gắn URL ảnh đã tải lên vào khoản chi (không await). */
    fun setReceipt(
        tripId: String,
        expenseId: String,
        image: UploadedImage,
    ) {
        FirestorePaths
            .expenses(db(), tripId)
            .document(expenseId)
            .update(
                mapOf(
                    "receiptUrl" to image.url,
                    "thumbUrl" to image.thumbUrl,
                    FirestorePaths.FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                ),
            ).reportFailure("Ảnh hóa đơn")
    }

    /** Mới nhất trước; chỉ mục đơn trường expenseDate (Mục 5.5). */
    fun observeExpenses(tripId: String): Flow<List<Expense>> =
        FirestorePaths
            .expenses(db(), tripId)
            .orderBy(FirestorePaths.FIELD_EXPENSE_DATE, Query.Direction.DESCENDING)
            .snapshotFlow()
            .map { snap -> snap.documents.mapNotNull { it.toExpense(tripId) } }

    fun observeSettlements(tripId: String): Flow<List<Settlement>> =
        FirestorePaths
            .settlements(db(), tripId)
            .snapshotFlow()
            .map { snap -> snap.documents.mapNotNull { it.toSettlement(tripId) } }

    fun observeMembers(tripId: String): Flow<List<TripMember>> = tripRepository.observeMembers(tripId)

    fun observeTrip(tripId: String): Flow<Trip?> = tripRepository.observeTrip(tripId)

    /** ID tạo ở client để dùng ngay cho đường dẫn ảnh hóa đơn (H2) trước khi ghi xong. */
    fun newExpenseId(tripId: String): String = FirestorePaths.expenses(db(), tripId).document().id

    /**
     * Tạo khoản chi mới (không await, chạy được khi mất mạng). Kiểm tra trước khi ghi (Mục 7.2): amount > 0,
     * splits không âm, tổng splits bằng amount. createdBy luôn là uid hiện tại (Rules kiểm tra).
     * @return false nếu chưa đăng nhập hoặc dữ liệu không hợp lệ (không ghi gì).
     */
    fun createExpense(expense: Expense): Boolean {
        val u = uid ?: return false
        if (!DebtSimplifier.ExpenseRecord(expense.payerId, expense.amount, expense.splits).isValid) return false
        val now = Timestamp.now()
        FirestorePaths
            .expenses(db(), expense.tripId)
            .document(expense.id)
            .set(expense.copy(createdBy = u).toDto(createdAt = now, updatedAt = now))
            .reportFailure("Khoản chi")
        return true
    }

    /**
     * Sửa khoản chi bằng runTransaction so sánh updatedAt với bản đang sửa (H-08; Mục 12 bảng ngoại tuyến:
     * "Sửa khoản chi: Không" chạy khi mất mạng). Đây là ngoại lệ "chờ kết quả ghi" theo đặc tả: lệch phiên bản thì
     * không ghi đè mà trả Conflict để màn hình báo "Khoản chi vừa được người khác sửa" và nạp lại.
     * Có withTimeout 15 giây; mất mạng thì transaction ném lỗi, ViewModel báo cần kết nối.
     */
    suspend fun updateExpense(
        expense: Expense,
        baseUpdatedAtMillis: Long,
    ): EditResult {
        if (uid == null) return EditResult.Invalid
        if (!DebtSimplifier.ExpenseRecord(expense.payerId, expense.amount, expense.splits).isValid) return EditResult.Invalid
        val ref = FirestorePaths.expenses(db(), expense.tripId).document(expense.id)
        return withTimeout(Constants.NETWORK_TIMEOUT_MS) {
            db()
                .runTransaction { tx ->
                    val snap = tx.get(ref)
                    val decision =
                        decideEdit(
                            exists = snap.exists(),
                            currentUpdatedAtMillis = snap.getTimestamp(FirestorePaths.FIELD_UPDATED_AT)?.toDate()?.time,
                            baseUpdatedAtMillis = baseUpdatedAtMillis,
                        )
                    if (decision == EditResult.Saved) {
                        tx.update(
                            ref,
                            mapOf(
                                "payerId" to expense.payerId,
                                "categoryId" to expense.categoryId,
                                "title" to expense.title,
                                "amount" to expense.amount,
                                "receiptUrl" to expense.receiptUrl,
                                "thumbUrl" to expense.thumbUrl,
                                FirestorePaths.FIELD_EXPENSE_DATE to Timestamp(Date(expense.expenseDateMillis)),
                                "splitType" to expense.splitType,
                                "splits" to expense.splits,
                                FirestorePaths.FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                    decision
                }.await()
        }
    }

    /** Xóa bằng một thao tác; ViewModel giữ bản sao để HOÀN TÁC (quy tắc 10). */
    fun deleteExpense(expense: Expense) {
        FirestorePaths
            .expenses(db(), expense.tripId)
            .document(expense.id)
            .delete()
            .reportFailure("Xóa khoản chi")
    }

    /**
     * HOÀN TÁC xóa: ghi lại đúng ID và dữ liệu đã giữ, giữ nguyên createdBy. Model chưa có createdAt
     * nên createdAt ghi lại bằng thời điểm khôi phục.
     */
    fun restoreExpense(expense: Expense) {
        val now = Timestamp.now()
        FirestorePaths
            .expenses(db(), expense.tripId)
            .document(expense.id)
            .set(expense.toDto(createdAt = now, updatedAt = now))
            .reportFailure("Hoàn tác khoản chi")
    }

    /** "Đã trả": tạo một tài liệu settlements. @return ID để HOÀN TÁC, null nếu dữ liệu không hợp lệ. */
    fun addSettlement(
        tripId: String,
        tx: DebtSimplifier.DebtTx,
        method: PaymentMethod = PaymentMethod.VIETQR,
        qrPayload: String? = null,
    ): String? {
        if (uid == null || tx.amount <= 0L || tx.fromId == tx.toId) return null
        val ref = FirestorePaths.settlements(db(), tripId).document()
        ref
            .set(
                SettlementDto(
                    fromId = tx.fromId,
                    toId = tx.toId,
                    amount = tx.amount,
                    paymentMethod = method.name,
                    qrPayload = qrPayload,
                    settledAt = Timestamp.now(),
                ),
            ).reportFailure("Tất toán")
        return ref.id
    }

    /** "Hoàn tác" tất toán: xóa tài liệu (Rules không cho update settlements). */
    fun deleteSettlement(
        tripId: String,
        settlementId: String,
    ) {
        FirestorePaths
            .settlements(db(), tripId)
            .document(settlementId)
            .delete()
            .reportFailure("Hoàn tác tất toán")
    }
}

/** Kết quả sửa khoản chi bằng transaction (H-08). */
enum class EditResult { Saved, Conflict, NotFound, Invalid }

/**
 * Hàm thuần (test JVM): chỉ ghi khi tài liệu còn và updatedAt trên server đúng bằng bản người dùng mở ra sửa.
 * updatedAt chưa có (null) coi như khác phiên bản để không ghi đè mù.
 */
internal fun decideEdit(
    exists: Boolean,
    currentUpdatedAtMillis: Long?,
    baseUpdatedAtMillis: Long,
): EditResult =
    when {
        !exists -> EditResult.NotFound
        currentUpdatedAtMillis == null || currentUpdatedAtMillis != baseUpdatedAtMillis -> EditResult.Conflict
        else -> EditResult.Saved
    }
