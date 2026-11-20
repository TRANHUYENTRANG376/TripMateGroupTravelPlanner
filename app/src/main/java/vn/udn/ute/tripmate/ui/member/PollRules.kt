package vn.udn.ute.tripmate.ui.member

object PollRules {
    fun isClosed(deadlineAt: Long, manuallyClosed: Boolean, now: Long): Boolean =
        manuallyClosed || now >= deadlineAt

    fun countVotes(votes: Map<Long, Int>, optionIndex: Int): Int =
        votes.values.count { it == optionIndex }
}

