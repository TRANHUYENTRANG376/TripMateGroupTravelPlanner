package vn.udn.ute.tripmate.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** TC-10, TC-11, TC-13 (DAC_TA_V7 Mục 7): FormValidator thuần Kotlin, không ném lỗi. */
class FormValidatorTest {
    @Test
    fun tc10_validateEmail() {
        assertTrue(FormValidator.validateEmail("huyentrang123@gmail.com"))
        assertFalse(FormValidator.validateEmail("abc@invalid"))
    }

    @Test
    fun tc11_validatePhone_normalizesSpaces() {
        assertEquals("0905412889", FormValidator.normalizePhone("0905 412 889"))
        assertTrue(FormValidator.validatePhone("0905 412 889"))
        assertFalse(FormValidator.validatePhone("012345"))
    }

    @Test
    fun tc13_tripCodeAndPassword() {
        assertEquals("TRIP-4821", FormValidator.normalizeTripCode(" trip-4821 "))
        assertTrue(FormValidator.validateTripCode(" trip-4821 "))
        assertFalse(FormValidator.validateTripCode("TRIP-12"))
        assertFalse(FormValidator.validatePassword("12345"))
        assertTrue(FormValidator.validatePassword("123456"))
    }

    @Test
    fun parseAmount_acceptsThousandSeparators() {
        assertEquals(5_000_000L, FormValidator.parseAmount("5.000.000"))
        assertEquals(5_000_000L, FormValidator.parseAmount(" 5000000 "))
        assertEquals(0L, FormValidator.parseAmount(""))
        assertEquals(0L, FormValidator.parseAmount("abc"))
    }
}
