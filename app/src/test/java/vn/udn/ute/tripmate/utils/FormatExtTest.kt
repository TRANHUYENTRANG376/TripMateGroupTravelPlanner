
package vn.udn.ute.tripmate.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatExtTest {
    @Test
    fun tc14_testCurrencyFormatting() {
        // Định dạng tiền VNĐ
        assertEquals(
            "5.000.000đ",
            5_000_000L.toCurrencyVn(),
        )

        // Tiền triệu rút gọn
        assertEquals(
            "4,2 tr",
            4_200_000L.toShortCurrencyVn(),
        )

        // Tiền nghìn rút gọn
        assertEquals(
            "1.050k",
            1_050_000L.toShortCurrencyVn(),
        )

        // Chi phí dự kiến mỗi người
        assertEquals(
            "~320k/ng",
            320_000L.toApproxPerPersonVn(),
        )

        // Số tiền có dấu cộng
        assertEquals(
            "+570.000đ",
            570_000L.toSignedCurrencyVn(),
        )
    }
}
