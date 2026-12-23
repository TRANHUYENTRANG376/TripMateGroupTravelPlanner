package vn.udn.ute.tripmate.ui.member

import vn.udn.ute.tripmate.model.Poll
import vn.udn.ute.tripmate.model.PollStatus
import vn.udn.ute.tripmate.model.PollVote

/** Kết quả một phương án sau khi đếm phiếu. */
data class OptionTally(
    val optionId: String,
    val title: String,
    val subtitle: String?,
    val addedBy: String,
    val votes: Int,
    val percent: Int,
    val isMine: Boolean,
    val isLeading: Boolean,
)

/** Hàm thuần cho Bình chọn nhóm (Hiền, H-06), test được trên JVM. */
object PollLogic {
    const val MAX_QUESTION = 200
    const val MAX_OPTION_TITLE = 80
    const val MAX_OPTION_SUBTITLE = 120
    const val MAX_OPTIONS = 10

    /** Hạn chót phải cách hiện tại ít nhất chừng này để kịp bỏ phiếu. */
    const val MIN_DEADLINE_LEAD_MS = 5 * 60 * 1000L

    /** Tự coi là đóng khi Trưởng nhóm/người tạo đóng hoặc đã tới deadlineAt (Mục 3, H-06). */
    fun isClosed(
        poll: Poll,
        nowMillis: Long,
    ): Boolean = poll.status == PollStatus.CLOSED || nowMillis >= poll.deadlineAtMillis

    fun canClose(
        poll: Poll,
        uid: String?,
        leaderId: String?,
    ): Boolean = uid != null && (poll.createdBy == uid || leaderId == uid)

    /**
     * Đếm phiếu theo phương án còn trong options (phiếu trỏ tới phương án lạ bị bỏ qua).
     * Phần trăm làm tròn bằng phương pháp phần dư lớn nhất để tổng đúng 100 khi có phiếu.
     */
    fun tally(
        poll: Poll,
        votes: List<PollVote>,
        myUid: String?,
    ): List<OptionTally> {
        val ids = poll.options.map { it.id }.toSet()
        val counted = votes.filter { it.optionId in ids }
        val counts = counted.groupingBy { it.optionId }.eachCount()
        val total = counted.size
        val percents = largestRemainder(poll.options.map { counts[it.id] ?: 0 }, total)
        val best = counts.values.maxOrNull() ?: 0
        val mine = counted.firstOrNull { it.uid == myUid }?.optionId
        return poll.options.mapIndexed { i, o ->
            val n = counts[o.id] ?: 0
            OptionTally(o.id, o.title, o.subtitle, o.addedBy, n, percents[i], o.id == mine, best > 0 && n == best)
        }
    }

    fun myVote(
        poll: Poll,
        votes: List<PollVote>,
        myUid: String?,
    ): String? = votes.firstOrNull { it.uid == myUid && poll.options.any { o -> o.id == it.optionId } }?.optionId

    internal fun largestRemainder(
        counts: List<Int>,
        total: Int,
    ): List<Int> {
        if (total <= 0) return counts.map { 0 }
        val exact = counts.map { it * 100.0 / total }
        val floors = exact.map { it.toInt() }.toMutableList()
        var left = 100 - floors.sum()
        exact.indices.sortedByDescending { exact[it] - floors[it] }.forEach { i ->
            if (left > 0 && counts[i] > 0) {
                floors[i] += 1
                left--
            }
        }
        return floors
    }

    sealed interface Invalid {
        data object EmptyQuestion : Invalid

        data object QuestionTooLong : Invalid

        data object DeadlineTooSoon : Invalid

        data object EmptyOption : Invalid

        data object OptionTooLong : Invalid

        data object DuplicateOption : Invalid

        data object TooManyOptions : Invalid

        data object Closed : Invalid
    }

    fun validatePoll(
        question: String,
        deadlineMillis: Long?,
        nowMillis: Long,
    ): Invalid? =
        when {
            question.isBlank() -> Invalid.EmptyQuestion
            question.trim().length > MAX_QUESTION -> Invalid.QuestionTooLong
            deadlineMillis == null || deadlineMillis < nowMillis + MIN_DEADLINE_LEAD_MS -> Invalid.DeadlineTooSoon
            else -> null
        }

    fun validateOption(
        poll: Poll,
        title: String,
        subtitle: String?,
        nowMillis: Long,
    ): Invalid? {
        val t = normalize(title)
        return when {
            isClosed(poll, nowMillis) -> Invalid.Closed
            t.isEmpty() -> Invalid.EmptyOption
            t.length > MAX_OPTION_TITLE || (subtitle?.trim()?.length ?: 0) > MAX_OPTION_SUBTITLE -> Invalid.OptionTooLong
            poll.options.size >= MAX_OPTIONS -> Invalid.TooManyOptions
            poll.options.any { normalize(it.title).equals(t, ignoreCase = true) } -> Invalid.DuplicateOption
            else -> null
        }
    }

    /** Gộp khoảng trắng để "Bà  Nà" và "Bà Nà" coi là trùng. */
    fun normalize(text: String): String = text.trim().replace(WHITESPACE, " ")

    private val WHITESPACE = Regex("\\s+")
}
