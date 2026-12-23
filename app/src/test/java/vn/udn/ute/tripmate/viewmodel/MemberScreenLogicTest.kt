package vn.udn.ute.tripmate.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.udn.ute.tripmate.data.remote.functions.LeaveTripBlockedException
import vn.udn.ute.tripmate.data.repository.PollWithVotes
import vn.udn.ute.tripmate.model.BudgetTier
import vn.udn.ute.tripmate.model.JoinStatus
import vn.udn.ute.tripmate.model.MemberRole
import vn.udn.ute.tripmate.model.PaceLevel
import vn.udn.ute.tripmate.model.Poll
import vn.udn.ute.tripmate.model.PollOption
import vn.udn.ute.tripmate.model.PollStatus
import vn.udn.ute.tripmate.model.PollVote
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.model.TripMember
import vn.udn.ute.tripmate.utils.TripStatus
import java.time.LocalDate

/** Hàm thuần của MemberViewModel (Hiền, H-05): tách đã duyệt/chờ duyệt, quyền Trưởng nhóm, thông báo lỗi. */
class MemberScreenLogicTest {
    private val trip =
        Trip(
            id = "t1",
            tripCode = "TRIP-AB12",
            title = "Đà Nẵng",
            destination = "Đà Nẵng",
            lodgingName = "",
            lodgingLat = 0.0,
            lodgingLng = 0.0,
            expectedMemberCount = 4,
            totalBudget = 0L,
            startDate = LocalDate.of(2026, 12, 20),
            endDate = LocalDate.of(2026, 12, 24),
            paceLevel = PaceLevel.BALANCED,
            budgetTier = BudgetTier.MODERATE,
            preferredTopics = emptyList(),
            coverImageUrl = null,
            storedStatus = TripStatus.PLANNING,
            createdBy = "leader",
            memberIds = listOf("leader"),
        )

    private fun member(
        uid: String,
        name: String,
        status: JoinStatus,
        active: Boolean,
        joinedAt: Long = 0L,
    ) = TripMember(
        uid = uid,
        nickname = name,
        role = if (uid == "leader") MemberRole.LEADER else MemberRole.MEMBER,
        subRole = null,
        joinStatus = status,
        isActive = active,
        joinedAtMillis = joinedAt,
        leftAtMillis = null,
        bankCode = null,
        bankAccountNo = null,
        bankAccountName = null,
        avatarUrl = null,
    )

    @Test fun splitSeparatesApprovedPendingAndDropsRejected() {
        val members =
            listOf(
                member("b", "Bình", JoinStatus.APPROVED, active = false),
                member("p2", "Phúc", JoinStatus.PENDING, active = false, joinedAt = 20),
                member("a", "An", JoinStatus.APPROVED, active = true),
                member("r", "Rạng", JoinStatus.REJECTED, active = false),
                member("leader", "Trang", JoinStatus.APPROVED, active = true),
                member("p1", "Quân", JoinStatus.PENDING, active = false, joinedAt = 10),
            )
        val screen = MemberViewModel.split(trip, members, "leader")
        // Đang hoạt động trước, Trưởng nhóm đứng đầu; người đã rời cuối danh sách.
        assertEquals(listOf("leader", "a", "b"), screen.approved.map { it.uid })
        assertEquals(listOf("p1", "p2"), screen.pending.map { it.uid })
        assertTrue(screen.isLeader)
        assertFalse(MemberViewModel.split(trip, members, "a").isLeader)
        assertFalse(MemberViewModel.split(null, members, "leader").isLeader)
    }

    @Test fun pollCardsUseNamesTallyAndDeadline() {
        val poll =
            Poll(
                id = "p1",
                tripId = "t1",
                question = "Đi đâu?",
                deadlineAtMillis = 2_000L,
                status = PollStatus.OPEN,
                createdBy = "a",
                options = listOf(PollOption("o1", "Bà Nà", null, "a")),
                createdAtMillis = 0L,
            )
        val members = listOf(member("a", "An", JoinStatus.APPROVED, active = true))
        val votes = listOf(PollVote("a", "o1", 1L), PollVote("b", "o1", 1L))
        val open = MemberViewModel.toCards(listOf(PollWithVotes(poll, votes)), members, "leader", "a", nowMillis = 1_000L).single()
        assertEquals("An", open.creatorName)
        assertEquals(2, open.totalVotes)
        assertEquals("o1", open.myOptionId)
        assertTrue(open.canClose)
        assertFalse(open.isClosed)
        val expired = MemberViewModel.toCards(listOf(PollWithVotes(poll, votes)), members, "leader", "b", nowMillis = 2_000L).single()
        assertTrue(expired.isClosed)
        assertFalse(expired.canClose)
    }

    @Test fun leaveBlockedMessageShowsBalance() {
        val text = MemberViewModel.errorMessage(LeaveTripBlockedException(-570_000L))
        assertTrue(text, text.contains("570.000"))
    }

    @Test fun unknownErrorsBecomeNetworkMessage() {
        assertEquals(MemberViewModel.NETWORK_ERROR, MemberViewModel.errorMessage(IllegalStateException("x")))
    }
}
