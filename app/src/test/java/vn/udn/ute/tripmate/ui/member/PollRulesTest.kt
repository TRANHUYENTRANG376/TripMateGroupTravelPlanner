package vn.udn.ute.tripmate.ui.member

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PollRulesTest {
    @Test fun deadlineClosesPoll() {
        assertFalse(PollRules.isClosed(1000L, false, 999L))
        assertTrue(PollRules.isClosed(1000L, false, 1000L))
        assertTrue(PollRules.isClosed(2000L, true, 1000L))
    }

    @Test fun oneVotePerMemberWhenChangingChoice() {
        val votes = mapOf(1L to 0, 2L to 1) + (1L to 1)
        assertEquals(2, votes.size)
        assertEquals(0, PollRules.countVotes(votes, 0))
        assertEquals(2, PollRules.countVotes(votes, 1))
    }
}
