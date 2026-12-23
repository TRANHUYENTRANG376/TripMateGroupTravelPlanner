package vn.udn.ute.tripmate.ui.expense

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.udn.ute.tripmate.ui.expense.DebtSimplifier.DebtTx
import vn.udn.ute.tripmate.ui.expense.DebtSimplifier.ExpenseRecord

class DebtSimplifierTest {
    // TC-01..05 (DAC_TA_V7 Mục 7.4), ID là uid kiểu String.
    private val trang = "uid_trang"
    private val hien = "uid_hien"
    private val anHuy = "uid_anhuy"
    private val khuyen = "uid_khuyen"
    private val approved = listOf(trang, hien, anHuy, khuyen)
    private val splitAll = approved.associateWith { 1_050_000L }

    // Tổng chi 4.200.000 chia 4; mỗi khoản giữ splits khớp amount nên hợp lệ.
    private val expenses =
        listOf(
            ExpenseRecord(trang, 1_620_000L, mapOf(trang to 405_000L, hien to 405_000L, anHuy to 405_000L, khuyen to 405_000L)),
            ExpenseRecord(hien, 480_000L, mapOf(trang to 120_000L, hien to 120_000L, anHuy to 120_000L, khuyen to 120_000L)),
            ExpenseRecord(anHuy, 2_100_000L, mapOf(trang to 525_000L, hien to 525_000L, anHuy to 525_000L, khuyen to 525_000L)),
        )

    private fun net(completed: List<DebtTx> = emptyList()) = DebtSimplifier.computeNetBalances(approved, expenses, completed)

    @Test fun tc01ComputeNetBalances() {
        assertEquals(splitAll.values.sum(), expenses.sumOf { it.amount })
        assertEquals(
            mapOf(trang to 570_000L, hien to -570_000L, anHuy to 1_050_000L, khuyen to -1_050_000L),
            net(),
        )
        assertTrue(DebtSimplifier.isBalanced(net()))
    }

    @Test fun tc02SimplifyDebts() {
        assertEquals(
            listOf(DebtTx(khuyen, anHuy, 1_050_000L), DebtTx(hien, trang, 570_000L)),
            DebtSimplifier.simplifyDebts(net()),
        )
    }

    @Test fun tc03CompletedAndUndo() {
        val completed = DebtTx(khuyen, anHuy, 1_050_000L)
        assertEquals(listOf(DebtTx(hien, trang, 570_000L)), DebtSimplifier.simplifyDebts(net(listOf(completed))))
        assertEquals(2, DebtSimplifier.simplifyDebts(net()).size)
    }

    @Test fun tc04RemoveIntermediate() {
        assertEquals(
            listOf(DebtTx("a", "c", 100_000L)),
            DebtSimplifier.simplifyDebts(mapOf("a" to -100_000L, "b" to 0L, "c" to 100_000L)),
        )
    }

    @Test fun tc05SplitEqually() {
        val result = DebtSimplifier.splitEqually(100_000L, listOf("c", "a", "b"))
        assertEquals(mapOf("a" to 33_334L, "b" to 33_333L, "c" to 33_333L), result)
        assertEquals(100_000L, result.values.sum())
    }

    @Test fun approvedInactiveMemberIsRetained() {
        // Khuyên không trả khoản nào nhưng vẫn có mặt trong kết quả (APPROVED kể cả đã rời nhóm).
        assertTrue(net().containsKey(khuyen))
    }
}
