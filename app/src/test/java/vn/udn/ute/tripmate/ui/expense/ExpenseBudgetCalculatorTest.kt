
package vn.udn.ute.tripmate.ui.expense

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpenseBudgetCalculatorTest {
    @Test
    fun testBudgetRemaining() {
        val result =
            ExpenseBudgetCalculator.calculate(
                totalBudget = 5_000_000L,
                totalSpent = 4_200_000L,
            )

        assertEquals(800_000L, result.remaining)
        assertEquals(84, result.usedPercent)
        assertFalse(result.isOverBudget)
    }

    @Test
    fun testBudgetNotSpent() {
        val result =
            ExpenseBudgetCalculator.calculate(
                totalBudget = 5_000_000L,
                totalSpent = 0L,
            )

        assertEquals(5_000_000L, result.remaining)
        assertEquals(0, result.usedPercent)
        assertFalse(result.isOverBudget)
    }

    @Test
    fun testBudgetFullySpent() {
        val result =
            ExpenseBudgetCalculator.calculate(
                totalBudget = 5_000_000L,
                totalSpent = 5_000_000L,
            )

        assertEquals(0L, result.remaining)
        assertEquals(100, result.usedPercent)
        assertFalse(result.isOverBudget)
    }

    @Test
    fun testOverBudget() {
        val result =
            ExpenseBudgetCalculator.calculate(
                totalBudget = 5_000_000L,
                totalSpent = 6_000_000L,
            )

        assertEquals(-1_000_000L, result.remaining)
        assertEquals(100, result.usedPercent)
        assertTrue(result.isOverBudget)
    }

    @Test
    fun testZeroBudget() {
        val result =
            ExpenseBudgetCalculator.calculate(
                totalBudget = 0L,
                totalSpent = 0L,
            )

        assertEquals(0L, result.remaining)
        assertEquals(0, result.usedPercent)
        assertFalse(result.isOverBudget)
    }
}
