package vn.udn.ute.tripmate.ui.expense

import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class VietQrPayloadTest {
    @Test fun generatesVietnamTransferPayload() {
        val payload = VietQrPayload.transfer("970422", "0123456789", 150000L)
        assertTrue(payload.startsWith("00020101021238"))
        assertTrue(payload.contains("A000000727"))
        assertTrue(payload.contains("QRIBFTTA"))
        assertTrue(payload.contains("530370454061500005802VN"))
        assertTrue(Regex("6304[0-9A-F]{4}$").containsMatchIn(payload))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonBinBankCode() {
        VietQrPayload.transfer("VCB", "0123456789", 10000)
    }
}
