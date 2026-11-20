package vn.udn.ute.tripmate.ui.expense

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Kho dữ liệu DEMO, hoạt động offline khi Room của nhóm chưa tích hợp.
 * Không dùng song song với Room như nguồn dữ liệu chính ở bản nộp cuối.
 */
data class ExpenseDraft(
    val id: Long,
    val title: String,
    val amount: Long,
    val payerMemberId: Long,
    val splitMemberIds: List<Long>,
    val category: String,
    val expenseDate: Long,
    val receiptImagePath: String?,
    val note: String = ""
)

data class ExpenseMemberChoice(
    val id: Long,
    val name: String,
    val joinStatus: String,
    val isActive: Boolean
)

object ExpenseDraftStore {
    private const val PREFS = "tripmate_expense_draft_demo"
    private const val KEY = "expenses"

    // Chỉ để chạy demo; thay bằng trip_members DAO trước khi nghiệm thu.
    fun demoMembers(): List<ExpenseMemberChoice> = listOf(
        ExpenseMemberChoice(1L, "Trần Huyền Trang", "APPROVED", true),
        ExpenseMemberChoice(2L, "Đoàn Thị Mai Hiền", "APPROVED", true),
        ExpenseMemberChoice(3L, "Hà An Huy", "APPROVED", true),
        ExpenseMemberChoice(4L, "Ka Khuyên", "APPROVED", true),
        ExpenseMemberChoice(5L, "Thành viên chờ duyệt", "PENDING", true),
        ExpenseMemberChoice(6L, "Thành viên đã rời", "APPROVED", false)
    )

    fun eligibleForNewExpense(members: List<ExpenseMemberChoice>): List<ExpenseMemberChoice> =
        members.filter { it.joinStatus == "APPROVED" && it.isActive }

    fun all(context: Context): List<ExpenseDraft> {
        val jsonText = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "[]") ?: "[]"
        val result = mutableListOf<ExpenseDraft>()
        val array = try { JSONArray(jsonText) } catch (_: Exception) { JSONArray() }
        for (i in 0 until array.length()) {
            val objectValue = array.optJSONObject(i) ?: continue
            val splitArray = objectValue.optJSONArray("splitMemberIds") ?: JSONArray()
            val memberIds = (0 until splitArray.length()).map { splitArray.optLong(it) }
            result.add(ExpenseDraft(
                id = objectValue.optLong("id"),
                title = objectValue.optString("title"),
                amount = objectValue.optLong("amount"),
                payerMemberId = objectValue.optLong("payerMemberId"),
                splitMemberIds = memberIds,
                category = objectValue.optString("category"),
                expenseDate = objectValue.optLong("expenseDate"),
                receiptImagePath = objectValue.optString("receiptImagePath")
                    .takeUnless { it.isBlank() },
                note = objectValue.optString("note")
            ))
        }
        return result.sortedWith(compareByDescending<ExpenseDraft> { it.expenseDate }.thenByDescending { it.id })
    }

    fun find(context: Context, id: Long): ExpenseDraft? = all(context).firstOrNull { it.id == id }

    fun save(context: Context, draft: ExpenseDraft): Long {
        val current = all(context).toMutableList()
        val id = if (draft.id > 0L) draft.id else (current.maxOfOrNull { it.id } ?: 0L) + 1L
        current.removeAll { it.id == id }
        current.add(draft.copy(id = id))
        persist(context, current)
        return id
    }

    fun delete(context: Context, id: Long): ExpenseDraft? {
        val expense = find(context, id) ?: return null
        persist(context, all(context).filterNot { it.id == id })
        return expense
    }

    private fun persist(context: Context, drafts: List<ExpenseDraft>) {
        val array = JSONArray()
        drafts.forEach { draft ->
            array.put(JSONObject().apply {
                put("id", draft.id)
                put("title", draft.title)
                put("amount", draft.amount)
                put("payerMemberId", draft.payerMemberId)
                put("splitMemberIds", JSONArray(draft.splitMemberIds))
                put("category", draft.category)
                put("expenseDate", draft.expenseDate)
                put("receiptImagePath", draft.receiptImagePath ?: "")
                put("note", draft.note)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, array.toString()).apply()
    }
}
