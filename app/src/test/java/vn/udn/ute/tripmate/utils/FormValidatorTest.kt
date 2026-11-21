package vn.udn.ute.tripmate.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormValidatorTest {

    @Test
    fun validateEmailHopLe() {
        assertTrue(
            FormValidator.validateEmail("huyentrang123@gmail.com")
        )
    }

    @Test
    fun validateEmailKhongHopLe() {
        assertFalse(
            FormValidator.validateEmail("abc@invalid")
        )
    }

    @Test
    fun validatePhoneTuDongChuanHoa() {
        assertTrue(
            FormValidator.validatePhone("0905 412 889")
        )

        assertEquals(
            "0905412889",
            FormValidator.normalizePhone("0905 412 889")
        )
    }

    @Test
    fun validatePhoneKhongHopLe() {
        assertFalse(
            FormValidator.validatePhone("012345")
        )
    }

    @Test
    fun validateTripCodeHopLe() {
        assertTrue(
            FormValidator.validateTripCode(" trip-4821 ")
        )
    }

    @Test
    fun validateTripCodeKhongHopLe() {
        assertFalse(
            FormValidator.validateTripCode("TRIP-12")
        )
    }

    @Test
    fun validatePasswordToiThieuSauKyTu() {
        assertFalse(
            FormValidator.validatePassword("12345")
        )

        assertTrue(
            FormValidator.validatePassword("123456")
        )
    }

    @Test
    fun validateConfirmPassword() {
        assertTrue(
            FormValidator.validateConfirmPassword(
                "123456",
                "123456"
            )
        )

        assertFalse(
            FormValidator.validateConfirmPassword(
                "123456",
                "123457"
            )
        )
    }
}
