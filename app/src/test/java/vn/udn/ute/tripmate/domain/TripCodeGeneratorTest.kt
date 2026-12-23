package vn.udn.ute.tripmate.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.udn.ute.tripmate.domain.util.TripCodeGenerator

/** Mã mời theo DAC_TA_V7 Mục 1.2: TRIP-XXXX (4 ký tự chữ hoa hoặc số), không theo "8 ký tự" của Figma. */
class TripCodeGeneratorTest {
    @Test
    fun maMoiDungDinhDangTripXxxx() {
        val regex = Regex("^TRIP-[0-9A-Z]{4}$")
        repeat(200) { assertTrue(regex.matches(TripCodeGenerator.taoMaChuyenDi())) }
    }

    @Test
    fun maMoiCoDoDaiCoDinh() {
        assertEquals(9, TripCodeGenerator.taoMaChuyenDi().length)
    }
}
