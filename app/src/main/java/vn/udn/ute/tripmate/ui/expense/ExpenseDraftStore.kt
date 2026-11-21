package vn.udn.ute.tripmate.ui.expense

/** UI model; expenses/splits are persisted in Room (not SharedPreferences). */
data class ExpenseDraft(
    val id: Long,
    val title: String,
    val amount: Long,
    val payerMemberId: Long,
    val splitMemberIds: List<Long>,
    val category: String,
    val expenseDate: Long,
    val receiptImagePath: String?,
    val note: String = "",
    val categoryId: Long = 0L,
    val splitAmounts: Map<Long, Long> = emptyMap()
)

data class ExpenseMemberChoice(
    val id: Long,
    val name: String,
    val joinStatus: String,
    val isActive: Boolean
)
