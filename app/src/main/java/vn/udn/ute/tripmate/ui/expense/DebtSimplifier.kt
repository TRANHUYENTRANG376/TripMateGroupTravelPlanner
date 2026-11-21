package vn.udn.ute.tripmate.ui.expense

/** Quy tắc V6: tính net bằng toàn bộ APPROVED, kể cả thành viên đã rời nhóm. */
object DebtSimplifier {
    data class DebtTx(val fromMemberId: Long, val toMemberId: Long, val amount: Long)

    fun splitEqually(amount: Long, memberIds: List<Long>): Map<Long, Long> {
        require(amount > 0L && memberIds.isNotEmpty())
        val ids = memberIds.distinct().sorted()
        val base = amount / ids.size
        val remainder = (amount % ids.size).toInt()
        return ids.mapIndexed { index, id -> id to (base + if (index < remainder) 1L else 0L) }.toMap()
    }

    fun computeNetBalances(
        approvedMemberIds: List<Long>,
        expenses: List<Pair<Long, Long>>,
        splits: List<Pair<Long, Long>>,
        completedSettlements: List<DebtTx>
    ): Map<Long, Long> {
        require(approvedMemberIds.distinct().size == approvedMemberIds.size)
        val net = approvedMemberIds.associateWith { 0L }.toMutableMap()
        expenses.forEach { (payer, amount) ->
            require(amount > 0L && payer in net)
            net[payer] = Math.addExact(net.getValue(payer), amount)
        }
        splits.forEach { (member, amount) ->
            require(amount >= 0L && member in net)
            net[member] = Math.subtractExact(net.getValue(member), amount)
        }
        completedSettlements.forEach { tx ->
            require(tx.amount > 0L && tx.fromMemberId in net && tx.toMemberId in net)
            net[tx.fromMemberId] = Math.addExact(net.getValue(tx.fromMemberId), tx.amount)
            net[tx.toMemberId] = Math.subtractExact(net.getValue(tx.toMemberId), tx.amount)
        }
        check(net.values.fold(0L, Math::addExact) == 0L) {
            "Bất biến kế toán bị phá vỡ: tổng dư nợ khác 0"
        }
        return net
    }

    fun simplifyDebts(netBalances: Map<Long, Long>): List<DebtTx> {
        check(netBalances.values.fold(0L, Math::addExact) == 0L)
        val debtors = netBalances.filterValues { it < 0L }
            .map { it.key to -it.value }
            .sortedWith(compareByDescending<Pair<Long, Long>> { it.second }.thenBy { it.first })
            .toMutableList()
        val creditors = netBalances.filterValues { it > 0L }
            .map { it.key to it.value }
            .sortedWith(compareByDescending<Pair<Long, Long>> { it.second }.thenBy { it.first })
            .toMutableList()
        val transactions = mutableListOf<DebtTx>()
        var debtorIndex = 0
        var creditorIndex = 0
        while (debtorIndex < debtors.size && creditorIndex < creditors.size) {
            val (debtorId, debt) = debtors[debtorIndex]
            val (creditorId, credit) = creditors[creditorIndex]
            val amount = minOf(debt, credit)
            transactions.add(DebtTx(debtorId, creditorId, amount))
            debtors[debtorIndex] = debtorId to (debt - amount)
            creditors[creditorIndex] = creditorId to (credit - amount)
            if (debtors[debtorIndex].second == 0L) debtorIndex++
            if (creditors[creditorIndex].second == 0L) creditorIndex++
        }
        return transactions
    }
}
