package vn.udn.ute.tripmate.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.udn.ute.tripmate.model.Expense
import vn.udn.ute.tripmate.model.JoinStatus
import vn.udn.ute.tripmate.model.MemberRole
import vn.udn.ute.tripmate.model.PaymentMethod
import vn.udn.ute.tripmate.model.Settlement
import vn.udn.ute.tripmate.model.TripMember
import vn.udn.ute.tripmate.ui.expense.DebtSimplifier
import vn.udn.ute.tripmate.ui.expense.DebtSimplifier.DebtTx

class ExpenseOverviewComputeTest {
    private fun member(
        uid: String,
        status: JoinStatus = JoinStatus.APPROVED,
        active: Boolean = true,
    ) = TripMember(
        uid = uid,
        nickname = uid,
        role = MemberRole.MEMBER,
        subRole = null,
        joinStatus = status,
        isActive = active,
        joinedAtMillis = 0L,
        leftAtMillis = null,
        bankCode = null,
        bankAccountNo = null,
        bankAccountName = null,
        avatarUrl = null,
    )

    private fun expense(
        id: String,
        payer: String,
        amount: Long,
        splits: Map<String, Long>,
    ) = Expense(
        id = id,
        tripId = "t1",
        payerId = payer,
        categoryId = "FOOD",
        title = id,
        amount = amount,
        receiptUrl = null,
        expenseDateMillis = 0L,
        splitType = "EQUAL",
        splits = splits,
        createdBy = payer,
        updatedAtMillis = 0L,
    )

    private val members = listOf(member("a"), member("b"), member("left", active = false), member("p", JoinStatus.PENDING))

    @Test fun invalidExpenseExcluded_budgetCountsValidOnly() {
        val ok = expense("e1", "a", 100_000L, mapOf("a" to 50_000L, "b" to 50_000L))
        val broken = expense("e2", "b", 100_000L, mapOf("a" to 45_000L, "b" to 45_000L))
        val result = ExpenseViewModel.compute(1_000_000L, listOf(ok, broken), emptyList(), members)

        assertEquals(listOf("e2"), result.invalidExpenseIds)
        assertEquals(100_000L, result.budget.totalSpent)
        assertEquals(900_000L, result.budget.remaining)
        assertTrue(result.isBalanced)
        assertEquals(listOf(DebtTx("b", "a", 50_000L)), result.suggestions)
    }

    @Test fun approvedLeftMemberKept_pendingIgnored() {
        val result = ExpenseViewModel.compute(0L, emptyList(), emptyList(), members)
        assertTrue(result.netBalances.containsKey("left"))
        assertFalse(result.netBalances.containsKey("p"))
    }

    @Test fun settlementClearsDebt() {
        val ok = expense("e1", "a", 100_000L, mapOf("a" to 50_000L, "b" to 50_000L))
        val paid = Settlement("s1", "t1", "b", "a", 50_000L, PaymentMethod.CASH, null, 0L)
        val result = ExpenseViewModel.compute(0L, listOf(ok), listOf(paid), members)
        assertTrue(result.suggestions.isEmpty())
        assertTrue(result.netBalances.values.all { it == 0L })
    }

    @Test fun nonPositiveSettlementIgnored_skewDetectedWithoutCrash() {
        val bad = Settlement("s1", "t1", "b", "a", -1L, PaymentMethod.CASH, null, 0L)
        val result = ExpenseViewModel.compute(0L, emptyList(), listOf(bad), members)
        assertTrue(result.isBalanced)
        assertFalse(DebtSimplifier.isBalanced(mapOf("a" to 10L, "b" to 0L)))
    }
}
