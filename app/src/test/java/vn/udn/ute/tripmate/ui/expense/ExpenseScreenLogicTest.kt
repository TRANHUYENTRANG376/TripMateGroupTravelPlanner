package vn.udn.ute.tripmate.ui.expense

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.udn.ute.tripmate.model.Expense
import vn.udn.ute.tripmate.model.ExpenseCategory
import vn.udn.ute.tripmate.viewmodel.ExpenseViewModel
import java.time.LocalDate

/** Hàm thuần của các màn Chi tiêu Đợt H2: thống kê theo danh mục, quyền theo Rules, ngày theo giờ Việt Nam. */
class ExpenseScreenLogicTest {
    private fun expense(
        id: String,
        category: String,
        amount: Long,
        createdBy: String = "a",
    ) = Expense(
        id = id,
        tripId = "t1",
        payerId = "a",
        categoryId = category,
        title = id,
        amount = amount,
        receiptUrl = null,
        expenseDateMillis = 0L,
        splitType = "EQUAL",
        splits = mapOf("a" to amount),
        createdBy = createdBy,
        updatedAtMillis = 0L,
    )

    @Test fun categoryTotals_skipsInvalid_unknownGoesToOther_keepsEnumOrder() {
        val data =
            ExpenseViewModel.compute(
                0L,
                listOf(
                    expense("e1", "FOOD", 300_000L),
                    expense("e2", "LODGING", 700_000L),
                    expense("e3", "LA", 50_000L),
                    expense("bad", "FOOD", 100_000L).copy(splits = mapOf("a" to 1L)),
                ),
                emptyList(),
                emptyList(),
            )
        val totals = ExpenseStatsFragment.categoryTotals(data)
        assertEquals(listOf(ExpenseCategory.LODGING, ExpenseCategory.FOOD, ExpenseCategory.OTHER), totals.keys.toList())
        assertEquals(300_000L, totals[ExpenseCategory.FOOD])
        assertEquals(50_000L, totals[ExpenseCategory.OTHER])
    }

    @Test fun percentOf_roundsAndNeverDividesByZero() {
        assertEquals(33, ExpenseStatsFragment.percentOf(1L, 3L))
        assertEquals(67, ExpenseStatsFragment.percentOf(2L, 3L))
        assertEquals(0, ExpenseStatsFragment.percentOf(5L, 0L))
    }

    @Test fun editPermission_creatorOrLeaderOnly() {
        val e = expense("e1", "FOOD", 1L, createdBy = "hien")
        assertTrue(ExpenseViewModel.canEditExpense("hien", e, "trang"))
        assertTrue(ExpenseViewModel.canEditExpense("trang", e, "trang"))
        assertFalse(ExpenseViewModel.canEditExpense("khuyen", e, "trang"))
        assertFalse(ExpenseViewModel.canEditExpense(null, e, "trang"))
    }

    @Test fun settlePermission_payerReceiverOrLeader() {
        assertTrue(ExpenseViewModel.canSettle("b", "b", "a", "x"))
        assertTrue(ExpenseViewModel.canSettle("a", "b", "a", "x"))
        assertTrue(ExpenseViewModel.canSettle("x", "b", "a", "x"))
        assertFalse(ExpenseViewModel.canSettle("c", "b", "a", "x"))
    }

    @Test fun expenseDate_noonVietnam_roundTrips() {
        val day = LocalDate.of(2026, 11, 21)
        val millis = ExpenseDates.noonMillis(day)
        assertEquals(day, ExpenseDates.toLocalDate(millis))
        assertEquals("21/11/2026", ExpenseDates.format(millis))
        assertEquals(day, ExpenseDates.fromPickerUtc(ExpenseDates.toPickerUtc(day)))
    }
}
