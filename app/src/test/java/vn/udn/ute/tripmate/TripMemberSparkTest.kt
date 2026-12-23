package vn.udn.ute.tripmate

import org.junit.Assert.assertEquals
import org.junit.Test
import vn.udn.ute.tripmate.data.remote.firestore.dto.MemberDto
import vn.udn.ute.tripmate.data.repository.TripMemberDataSource
import vn.udn.ute.tripmate.data.repository.TripMemberDataSource.JoinDecision
import vn.udn.ute.tripmate.ui.expense.DebtSimplifier

/** CHẾ ĐỘ SPARK (S1): phần quyết định thuần của tham gia / rời nhóm trong app. */
class TripMemberSparkTest {
    @Test
    fun decideJoinTheoTaiLieuHienCo() {
        val decide = TripMemberDataSource::decideJoin
        assertEquals(JoinDecision.Request(null), decide(null))
        assertEquals(JoinDecision.Existing("PENDING"), decide(MemberDto(joinStatus = "PENDING")))
        assertEquals(JoinDecision.Existing("APPROVED"), decide(MemberDto(joinStatus = "APPROVED", isActive = true)))
        assertEquals(JoinDecision.Request("Thủ quỹ"), decide(MemberDto(joinStatus = "REJECTED", subRole = "Thủ quỹ")))
        assertEquals(JoinDecision.Request(null), decide(MemberDto(joinStatus = "APPROVED", isActive = false)))
    }

    @Test
    fun tenKhiXinThamGia() {
        assertEquals("Ka Khuyên", TripMemberDataSource.nicknameOf("  Ka Khuyên ", "a@b.vn"))
        assertEquals("abc", TripMemberDataSource.nicknameOf("", "abc@b.vn"))
        assertEquals("Thành viên", TripMemberDataSource.nicknameOf(null, null))
        assertEquals(50, TripMemberDataSource.nicknameOf("a".repeat(80), null).length)
    }

    @Test
    fun soDuKhiRoiNhom() {
        val expense = DebtSimplifier.ExpenseRecord("a", 200_000, mapOf("a" to 100_000, "b" to 100_000))
        assertEquals(-100_000L, TripMemberDataSource.balanceOf("b", listOf(expense), emptyList()))
        val paid = DebtSimplifier.DebtTx("b", "a", 100_000)
        assertEquals(0L, TripMemberDataSource.balanceOf("b", listOf(expense), listOf(paid)))
        assertEquals(0L, TripMemberDataSource.balanceOf("c", listOf(expense), emptyList()))
    }
}
