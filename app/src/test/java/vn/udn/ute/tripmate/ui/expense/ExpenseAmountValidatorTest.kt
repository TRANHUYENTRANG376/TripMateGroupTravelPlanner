package vn.udn.ute.tripmate.ui.expense

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpenseAmountValidatorTest {
    @Test fun tc12ValidateAmount() {
        assertTrue(ExpenseAmountValidator.validateAmount("650000").isValid)
        assertEquals(650_000L, ExpenseAmountValidator.validateAmount("650000").amount)
        listOf("0", "-5000", "abc", "", "99999999999999999999999999").forEach {
            assertFalse(ExpenseAmountValidator.validateAmount(it).isValid)
        }
    }
}
