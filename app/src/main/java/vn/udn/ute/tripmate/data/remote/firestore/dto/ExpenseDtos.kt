package vn.udn.ute.tripmate.data.remote.firestore.dto

import com.google.firebase.Timestamp

/** trips/{id}/expenses/{eid}: splits là map uid -> số tiền (Long), tổng bằng amount (DAC_TA_V7 Mục 5.3). */
data class ExpenseDto(
    val payerId: String = "",
    val categoryId: String = "OTHER",
    val title: String = "",
    val amount: Long = 0L,
    val receiptUrl: String? = null,
    val thumbUrl: String? = null,
    val expenseDate: Timestamp = Timestamp(0, 0),
    val splitType: String = "EQUAL",
    val splits: Map<String, Long> = emptyMap(),
    val createdBy: String = "",
    val createdAt: Timestamp = Timestamp(0, 0),
    val updatedAt: Timestamp = Timestamp(0, 0),
)

/** trips/{id}/settlements/{sid}: chỉ lưu giao dịch đã trả; hoàn tác là xóa tài liệu. */
data class SettlementDto(
    val fromId: String = "",
    val toId: String = "",
    val amount: Long = 0L,
    val paymentMethod: String = "VIETQR",
    val qrPayload: String? = null,
    val settledAt: Timestamp = Timestamp(0, 0),
)
