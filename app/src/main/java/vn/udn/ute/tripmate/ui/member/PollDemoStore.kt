package vn.udn.ute.tripmate.ui.member

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** H-06 demo model/store. One vote per member: Map<memberId, optionIndex>. */
data class GroupPollDemo(
    val id: Long,
    val question: String,
    val deadlineAt: Long,
    val options: List<String>,
    val votes: Map<Long, Int> = emptyMap(),
    val manuallyClosed: Boolean = false
)


object PollDemoStore {
    private const val PREFS = "tripmate_poll_demo"
    private const val KEY = "polls"

    fun all(context: Context): List<GroupPollDemo> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return emptyList()
        return runCatching {
            val data = JSONArray(raw)
            (0 until data.length()).map { index ->
                val o = data.getJSONObject(index)
                val optionsJson = o.getJSONArray("options")
                val options = (0 until optionsJson.length()).map(optionsJson::getString)
                val votesJson = o.optJSONObject("votes") ?: JSONObject()
                val votes = mutableMapOf<Long, Int>()
                val keys = votesJson.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    votes[k.toLong()] = votesJson.getInt(k)
                }
                GroupPollDemo(o.getLong("id"), o.getString("question"),
                    o.getLong("deadlineAt"), options, votes, o.optBoolean("manuallyClosed"))
            }
        }.getOrElse { emptyList() }
    }

    private fun persist(context: Context, list: List<GroupPollDemo>) {
        val array = JSONArray()
        list.forEach { poll ->
            array.put(JSONObject().apply {
                put("id", poll.id); put("question", poll.question)
                put("deadlineAt", poll.deadlineAt)
                put("options", JSONArray(poll.options))
                val votesJson = JSONObject()
                poll.votes.forEach { (memberId, choice) ->
                    votesJson.put(memberId.toString(), choice)
                }
                put("votes", votesJson)
                put("manuallyClosed", poll.manuallyClosed)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, array.toString()).apply()
    }

    fun create(context: Context, question: String, deadlineHours: Int) {
        require(question.isNotBlank() && deadlineHours > 0)
        val list = all(context)
        val now = System.currentTimeMillis()
        persist(context, list + GroupPollDemo(
            id = now,
            question = question.trim(),
            deadlineAt = now + deadlineHours.toLong() * 60L * 60L * 1000L,
            options = listOf("Đồng ý", "Không đồng ý")
        ))
    }

    fun addOption(context: Context, pollId: Long, text: String) {
        require(text.isNotBlank())
        persist(context, all(context).map { p ->
            if (p.id == pollId && !PollRules.isClosed(p.deadlineAt, p.manuallyClosed, System.currentTimeMillis()))
                p.copy(options = p.options + text.trim()) else p
        })
    }

    fun vote(context: Context, pollId: Long, memberId: Long, optionIndex: Int): Boolean {
        val poll = all(context).firstOrNull { it.id == pollId } ?: return false
        if (PollRules.isClosed(poll.deadlineAt, poll.manuallyClosed, System.currentTimeMillis()) ||
            optionIndex !in poll.options.indices) return false
        persist(context, all(context).map { p ->
            if (p.id == pollId) p.copy(votes = p.votes + (memberId to optionIndex)) else p
        })
        return true
    }

    fun close(context: Context, pollId: Long) {
        persist(context, all(context).map { if (it.id == pollId) it.copy(manuallyClosed = true) else it })
    }
}
