package vn.udn.ute.tripmate.ui.expense

import org.junit.Assert.assertEquals
import org.junit.Test

class VietQrCrcTest {
    // TC-22: vector kiểm chuẩn của CRC-16/CCITT-FALSE
    @Test fun crc16CuaChuoiKiemChuan() = assertEquals(0x29B1, VietQrPayload.crc16("123456789"))

    // TC-22 theo đúng kết quả kỳ vọng của đặc tả: chuỗi hex 4 ký tự in hoa "29B1".
    @Test fun crc16DangChuoiHex() = assertEquals("29B1", String.format("%04X", VietQrPayload.crc16("123456789")))

    @Test fun crcCuoiPayloadKhopVoiTinhLai() {
        val payload = VietQrPayload.transfer("970422", "0123456789", 150000L)
        val body = payload.dropLast(4)
        val expected = String.format("%04X", VietQrPayload.crc16(body))
        assertEquals(expected, payload.takeLast(4))
    }
}
