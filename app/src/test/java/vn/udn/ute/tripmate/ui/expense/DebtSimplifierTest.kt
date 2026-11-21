package vn.udn.ute.tripmate.ui.expense

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DebtSimplifierTest {
    // Theo bộ TC-01..05 trong đặc tả V6. ID: Trang=1, Hiền=2, An Huy=3, Khuyên=4.
    private val approved = listOf(1L, 2L, 3L, 4L)
    private val payments = listOf(1L to 1_620_000L, 2L to 480_000L, 3L to 2_100_000L)
    private val splits = approved.map { it to 1_050_000L }
    private fun net(completed: List<DebtSimplifier.DebtTx> = emptyList()) =
        DebtSimplifier.computeNetBalances(approved, payments, splits, completed)

    @Test fun tc01ComputeNetBalances() {
        assertEquals(mapOf(1L to 570_000L, 2L to -570_000L,
            3L to 1_050_000L, 4L to -1_050_000L), net())
        assertEquals(0L, net().values.sum())
    }

    @Test fun tc02SimplifyDebts() {
        assertEquals(listOf(
            DebtSimplifier.DebtTx(4L, 3L, 1_050_000L),
            DebtSimplifier.DebtTx(2L, 1L, 570_000L)
        ), DebtSimplifier.simplifyDebts(net()))
    }

    @Test fun tc03CompletedAndUndo() {
        val completed = DebtSimplifier.DebtTx(4L, 3L, 1_050_000L)
        assertEquals(listOf(DebtSimplifier.DebtTx(2L, 1L, 570_000L)),
            DebtSimplifier.simplifyDebts(net(listOf(completed))))
        assertEquals(2, DebtSimplifier.simplifyDebts(net()).size)
    }

    @Test fun tc04RemoveIntermediate() {
        assertEquals(listOf(DebtSimplifier.DebtTx(10L, 12L, 100_000L)),
            DebtSimplifier.simplifyDebts(mapOf(10L to -100_000L, 11L to 0L, 12L to 100_000L)))
    }

    @Test fun tc05SplitEqually() {
        val result = DebtSimplifier.splitEqually(100_000L, listOf(3L, 1L, 2L))
        assertEquals(mapOf(1L to 33_334L, 2L to 33_333L, 3L to 33_333L), result)
        assertEquals(100_000L, result.values.sum())
    }

    @Test fun approvedInactiveMemberIsRetained() {
        assertTrue(net().containsKey(4L))
    }
}
