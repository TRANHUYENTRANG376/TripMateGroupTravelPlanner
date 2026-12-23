package vn.udn.ute.tripmate.ui.member

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Đọc mã chuyến từ nội dung QR quét được (Hiền, H-05, frame 31). */
class QrCodesTest {
    @Test fun extractsTripCode() {
        assertEquals("TRIP-AB12", QrCodes.tripCodeFrom("TRIP-AB12"))
        assertEquals("TRIP-AB12", QrCodes.tripCodeFrom(" trip-ab12 "))
        assertEquals("TRIP-4821", QrCodes.tripCodeFrom("tripmate://join?code=TRIP-4821"))
    }

    @Test fun buildsInviteDeepLink() {
        assertEquals("tripmate://join?code=TRIP-4821", QrCodes.inviteContent("TRIP-4821"))
    }

    @Test fun rejectsOtherQr() {
        assertNull(QrCodes.tripCodeFrom(null))
        assertNull(QrCodes.tripCodeFrom("00020101021238570010A000000727"))
        assertNull(QrCodes.tripCodeFrom("TRIP-12"))
    }
}
