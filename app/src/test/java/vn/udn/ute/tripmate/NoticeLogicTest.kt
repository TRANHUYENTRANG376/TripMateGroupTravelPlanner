package vn.udn.ute.tripmate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import vn.udn.ute.tripmate.ui.member.NoticeItem
import vn.udn.ute.tripmate.ui.member.NoticeKind
import vn.udn.ute.tripmate.ui.member.NoticeLogic

/** CHẾ ĐỘ SPARK (S3): quyết định báo gì dựa trên mốc đã xem. */
class NoticeLogicTest {
    private fun expense(
        id: String,
        notify: Boolean = true,
    ) = NoticeItem("e:$id", NoticeKind.EXPENSE, notify)

    @Test
    fun lanDauChiGhiMoc() {
        val result = NoticeLogic.diff(null, listOf(expense("1"), expense("2")))
        assertNull(result.message)
        assertEquals(setOf("e:1", "e:2"), result.seen)
    }

    @Test
    fun gopCacSuKienMoiThanhMotCau() {
        val items =
            listOf(
                expense("1"),
                expense("2"),
                expense("3"),
                NoticeItem("p:1", NoticeKind.POLL, true),
                NoticeItem("m:u:1", NoticeKind.JOIN_REQUEST, true),
            )
        val result = NoticeLogic.diff(setOf("e:1"), items)
        assertEquals("2 khoản chi mới, 1 bình chọn mới, 1 yêu cầu tham gia", result.message)
    }

    @Test
    fun cuaChinhMinhThiKhongBao() {
        val result = NoticeLogic.diff(emptySet(), listOf(expense("1", notify = false)))
        assertNull(result.message)
        assertEquals(setOf("e:1"), result.seen)
    }

    @Test
    fun xoaRoiHoanTacKhongBaoLai() {
        val afterDelete = NoticeLogic.diff(setOf("e:1"), emptyList())
        assertNull(NoticeLogic.diff(afterDelete.seen, listOf(expense("1"))).message)
    }
}
