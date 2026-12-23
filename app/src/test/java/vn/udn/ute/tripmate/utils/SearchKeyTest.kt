package vn.udn.ute.tripmate.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchKeyTest {
    @Test fun boDauVaVietThuong() = assertEquals("son tra", "Sơn Trà".toSearchKey())

    @Test fun chuDCoGachVaKhoangTrangKep() = assertEquals("da nang", "Đà  Nẵng".toSearchKey())

    @Test fun chuHoaLanThuong() = assertEquals("ba na hills", "BÀ NÀ Hills".toSearchKey())
}
