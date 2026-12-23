package vn.udn.ute.tripmate.ui.expense

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** TC-18, TC-19 (DAC_TA_V7 Mục 12, H-08): khoản chi lỗi bị loại khi tính; trường hợp biên của chia đều và rút gọn nợ. */
class DebtEdgeCasesTest {
    // TC-18: một khoản hợp lệ 100.000 chia 2 người, một khoản 100.000 mà splits chỉ cộng 90.000.
    @Test fun tc18InvalidExpenseIsExcludedAndBalanced() {
        val valid = DebtSimplifier.ExpenseRecord("a", 100_000L, mapOf("a" to 50_000L, "b" to 50_000L))
        val broken = DebtSimplifier.ExpenseRecord("b", 100_000L, mapOf("a" to 45_000L, "b" to 45_000L))
        assertTrue(valid.isValid)
        assertFalse(broken.isValid)

        val net = DebtSimplifier.computeNetBalances(listOf("a", "b"), listOf(valid, broken), emptyList())
        assertEquals(mapOf("a" to 50_000L, "b" to -50_000L), net)
        assertEquals(0L, net.values.sum())
        assertTrue(DebtSimplifier.isBalanced(net))
        assertEquals(listOf(DebtSimplifier.DebtTx("b", "a", 50_000L)), DebtSimplifier.simplifyDebts(net))
    }

    // TC-19: chia đều cho một thành viên; rút gọn nợ khi mọi số dư bằng 0.
    @Test fun tc19SingleMemberAndAllZero() {
        assertEquals(mapOf("a" to 100_000L), DebtSimplifier.splitEqually(100_000L, listOf("a")))
        assertTrue(DebtSimplifier.simplifyDebts(mapOf("a" to 0L, "b" to 0L, "c" to 0L)).isEmpty())
        assertTrue(DebtSimplifier.simplifyDebts(emptyMap()).isEmpty())
    }
}
