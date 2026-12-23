package vn.udn.ute.tripmate.ui.expense

/**
 * Dư nợ V7 (DAC_TA_V7 Mục 7.2), ID thành viên là uid kiểu String. Hàm thuần, không ném lỗi khi dữ liệu lệch:
 * - Khoản chi không hợp lệ (amount <= 0, split âm, tổng splits khác amount) bị loại khỏi phép tính.
 * - approvedMemberIds: toàn bộ APPROVED, kể cả người đã rời nhóm, để tổng số dư ròng bằng 0.
 * - Tổng khác 0 thì isBalanced = false; ViewModel phát UiState.Error thay vì làm app crash.
 */
object DebtSimplifier {
    data class DebtTx(
        val fromId: String,
        val toId: String,
        val amount: Long,
    )

    data class ExpenseRecord(
        val payerId: String,
        val amount: Long,
        val splits: Map<String, Long>,
    ) {
        val isValid: Boolean
            get() = amount > 0L && splits.isNotEmpty() && splits.values.all { it >= 0L } && splits.values.sum() == amount
    }

    /** Phần dư rơi vào các ID đứng đầu theo thứ tự sắp xếp nên kết quả luôn xác định. */
    fun splitEqually(
        amount: Long,
        memberIds: List<String>,
    ): Map<String, Long> {
        require(amount > 0L && memberIds.isNotEmpty())
        val sortedIds = memberIds.distinct().sorted()
        val base = amount / sortedIds.size
        val rem = (amount % sortedIds.size).toInt()
        return sortedIds.mapIndexed { i, id -> id to (base + if (i < rem) 1L else 0L) }.toMap()
    }

    fun computeNetBalances(
        approvedMemberIds: List<String>,
        expenses: List<ExpenseRecord>,
        completedSettlements: List<DebtTx>,
    ): Map<String, Long> {
        val net = approvedMemberIds.associateWith { 0L }.toMutableMap()
        expenses.filter { it.isValid }.forEach { e ->
            net[e.payerId] = (net[e.payerId] ?: 0L) + e.amount
            e.splits.forEach { (member, share) -> net[member] = (net[member] ?: 0L) - share }
        }
        completedSettlements.filter { it.amount > 0L }.forEach { tx ->
            net[tx.fromId] = (net[tx.fromId] ?: 0L) + tx.amount
            net[tx.toId] = (net[tx.toId] ?: 0L) - tx.amount
        }
        return net
    }

    fun isBalanced(net: Map<String, Long>): Boolean = net.values.sum() == 0L

    /** Gợi ý trả nợ tối thiểu số giao dịch: ghép người nợ nhiều nhất với người được nhận nhiều nhất. */
    fun simplifyDebts(netBalances: Map<String, Long>): List<DebtTx> {
        val order = compareByDescending<Pair<String, Long>> { it.second }.thenBy { it.first }
        val debtors =
            netBalances
                .filter { it.value < 0L }
                .map { it.key to -it.value }
                .sortedWith(order)
                .toMutableList()
        val creditors =
            netBalances
                .filter { it.value > 0L }
                .map { it.key to it.value }
                .sortedWith(order)
                .toMutableList()
        val result = mutableListOf<DebtTx>()
        var d = 0
        var c = 0
        while (d < debtors.size && c < creditors.size) {
            val (debtorId, debt) = debtors[d]
            val (creditorId, credit) = creditors[c]
            val transfer = minOf(debt, credit)
            result.add(DebtTx(debtorId, creditorId, transfer))
            debtors[d] = debtorId to (debt - transfer)
            creditors[c] = creditorId to (credit - transfer)
            if (debtors[d].second == 0L) d++
            if (creditors[c].second == 0L) c++
        }
        return result
    }
}
