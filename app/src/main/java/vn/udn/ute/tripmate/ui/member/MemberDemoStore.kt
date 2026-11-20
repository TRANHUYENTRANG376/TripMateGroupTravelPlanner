package vn.udn.ute.tripmate.ui.member

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** H-05 demo repository. Replace with MemberRepository/Room before final submission. */
data class MemberDemo(
    val id: Long,
    val name: String,
    val joinStatus: String,
    val isActive: Boolean,
    val netBalance: Long = 0L
)

object MemberDemoStore {
    const val TRIP_CODE = "TRIP-4821" // Example code; use real trip_code from Room later.
    const val CURRENT_MEMBER_ID = 2L
    private const val PREFS = "tripmate_member_demo"
    private const val KEY = "members"

    private fun seed(): List<MemberDemo> = listOf(
        MemberDemo(1, "Trần Huyền Trang", "APPROVED", true, 570_000L),
        MemberDemo(2, "Đoàn Thị Mai Hiền", "APPROVED", true, -570_000L),
        MemberDemo(3, "Hà An Huy", "APPROVED", true, 1_050_000L),
        MemberDemo(4, "Ka Khuyên", "APPROVED", true, -1_050_000L),
        MemberDemo(5, "Thành viên chờ duyệt", "PENDING", true)
    )

    fun all(context: Context): List<MemberDemo> {
        val text = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return seed()
        return runCatching {
            val array = JSONArray(text)
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                MemberDemo(o.getLong("id"), o.getString("name"), o.getString("joinStatus"),
                    o.getBoolean("isActive"), o.optLong("netBalance", 0L))
            }
        }.getOrElse { seed() }
    }

    private fun store(context: Context, members: List<MemberDemo>) {
        val array = JSONArray()
        members.forEach { m ->
            array.put(JSONObject().apply {
                put("id", m.id); put("name", m.name); put("joinStatus", m.joinStatus)
                put("isActive", m.isActive); put("netBalance", m.netBalance)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, array.toString()).apply()
    }

    fun review(context: Context, id: Long, approve: Boolean) {
        store(context, all(context).map { m ->
            if (m.id == id && m.joinStatus == "PENDING")
                m.copy(joinStatus = if (approve) "APPROVED" else "REJECTED")
            else m
        })
    }

    /** Demo only. Real leave flow must check Room net balance & server/leader permissions. */
    fun leave(context: Context, id: Long): Boolean {
        val member = all(context).firstOrNull { it.id == id } ?: return false
        if (member.netBalance != 0L || member.joinStatus != "APPROVED") return false
        store(context, all(context).map { if (it.id == id) it.copy(isActive = false) else it })
        return true
    }

    fun joinPending(context: Context, name: String, tripCode: String): Boolean {
        if (tripCode != TRIP_CODE) return false
        val list = all(context)
        val id = (list.maxOfOrNull { it.id } ?: 0L) + 1L
        store(context, list + MemberDemo(id, name.ifBlank { "Thành viên mới" }, "PENDING", true))
        return true
    }
}
