package vn.udn.ute.tripmate.ui.member

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.udn.ute.tripmate.model.Poll
import vn.udn.ute.tripmate.model.PollOption
import vn.udn.ute.tripmate.model.PollStatus
import vn.udn.ute.tripmate.model.PollVote

/** Bình chọn nhóm (Hiền, H-06): đóng theo hạn, đếm phiếu, đổi phiếu, kiểm tra dữ liệu nhập. */
class PollLogicTest {
    private val now = 1_765_000_000_000L
    private val poll =
        Poll(
            id = "p1",
            tripId = "t1",
            question = "Tối nay ăn gì?",
            deadlineAtMillis = now + 3_600_000L,
            status = PollStatus.OPEN,
            createdBy = "uid_hien",
            options =
                listOf(
                    PollOption("o1", "Hải sản Bé Mặn", null, "uid_hien"),
                    PollOption("o2", "Mì Quảng", "Gần khách sạn", "uid_trang"),
                    PollOption("o3", "Bánh xèo Bà Dưỡng", null, "uid_anhuy"),
                ),
            createdAtMillis = now - 1_000L,
        )

    private fun vote(
        uid: String,
        option: String,
    ) = PollVote(uid, option, now)

    @Test fun closedByStatusOrDeadline() {
        assertFalse(PollLogic.isClosed(poll, now))
        assertTrue(PollLogic.isClosed(poll, poll.deadlineAtMillis))
        assertTrue(PollLogic.isClosed(poll.copy(status = PollStatus.CLOSED), now))
    }

    @Test fun onlyCreatorOrLeaderCanClose() {
        assertTrue(PollLogic.canClose(poll, "uid_hien", "uid_trang"))
        assertTrue(PollLogic.canClose(poll, "uid_trang", "uid_trang"))
        assertFalse(PollLogic.canClose(poll, "uid_khuyen", "uid_trang"))
        assertFalse(PollLogic.canClose(poll, null, "uid_trang"))
    }

    @Test fun tallyCountsPercentMineAndLeader() {
        val votes = listOf(vote("uid_hien", "o1"), vote("uid_trang", "o1"), vote("uid_anhuy", "o2"), vote("x", "gone"))
        val result = PollLogic.tally(poll, votes, myUid = "uid_anhuy")
        assertEquals(listOf(2, 1, 0), result.map { it.votes })
        assertEquals(listOf(67, 33, 0), result.map { it.percent })
        assertEquals(listOf(false, true, false), result.map { it.isMine })
        assertEquals(listOf(true, false, false), result.map { it.isLeading })
        assertEquals("o2", PollLogic.myVote(poll, votes, "uid_anhuy"))
        assertNull(PollLogic.myVote(poll, votes, "x"))
    }

    @Test fun noVotesMeansZeroPercentAndNoLeader() {
        val result = PollLogic.tally(poll, emptyList(), "uid_hien")
        assertTrue(result.all { it.percent == 0 && !it.isLeading && !it.isMine })
    }

    @Test fun percentsAlwaysSumTo100() {
        assertEquals(listOf(34, 33, 33), PollLogic.largestRemainder(listOf(1, 1, 1), 3))
        assertEquals(100, PollLogic.largestRemainder(listOf(3, 2, 2), 7).sum())
        assertEquals(listOf(100, 0), PollLogic.largestRemainder(listOf(4, 0), 4))
    }

    @Test fun validatePollQuestionAndDeadline() {
        assertEquals(PollLogic.Invalid.EmptyQuestion, PollLogic.validatePoll("  ", now + 3_600_000L, now))
        assertEquals(PollLogic.Invalid.QuestionTooLong, PollLogic.validatePoll("a".repeat(201), now + 3_600_000L, now))
        assertEquals(PollLogic.Invalid.DeadlineTooSoon, PollLogic.validatePoll("Đi đâu?", null, now))
        assertEquals(PollLogic.Invalid.DeadlineTooSoon, PollLogic.validatePoll("Đi đâu?", now + 60_000L, now))
        assertNull(PollLogic.validatePoll("Đi đâu?", now + PollLogic.MIN_DEADLINE_LEAD_MS, now))
    }

    @Test fun validateOptionDuplicateLimitAndClosed() {
        assertEquals(PollLogic.Invalid.EmptyOption, PollLogic.validateOption(poll, " ", null, now))
        assertEquals(PollLogic.Invalid.DuplicateOption, PollLogic.validateOption(poll, "  mì   quảng ", null, now))
        assertEquals(PollLogic.Invalid.OptionTooLong, PollLogic.validateOption(poll, "a".repeat(81), null, now))
        assertEquals(PollLogic.Invalid.Closed, PollLogic.validateOption(poll, "Bún chả cá", null, poll.deadlineAtMillis))
        val full = poll.copy(options = (1..PollLogic.MAX_OPTIONS).map { PollOption("o$it", "P$it", null, "u") })
        assertEquals(PollLogic.Invalid.TooManyOptions, PollLogic.validateOption(full, "Mới", null, now))
        assertNull(PollLogic.validateOption(poll, "Bún chả cá", "Chợ Cồn", now))
    }
}
