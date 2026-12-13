package vn.udn.ute.tripmate.ui.expense

import org.junit.Assert.assertEquals
import org.junit.Test

class VietQrCrcTest {

    @Test fun crc16CuaChuoiKiemChuan() = assertEquals(0x29B1, VietQrPayload.crc16("123456789"))

    @Test fun crcCuoiPayloadKhopVoiTinhLai() {
        val payload = VietQrPayload.transfer("970422", "0123456789", 150000L)
        val body = payload.dropLast(4)
        val expected = String.format("%04X", VietQrPayload.crc16(body))
        assertEquals(expected, payload.takeLast(4))
    }
}
