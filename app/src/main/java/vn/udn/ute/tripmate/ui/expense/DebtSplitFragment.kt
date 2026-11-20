package vn.udn.ute.tripmate.ui.expense

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.fragment.app.DialogFragment
import vn.udn.ute.tripmate.utils.toCurrencyVn

/**
 * Gợi ý nợ H-03 DEMO. Mark COMPLETED/Undo cục bộ bằng SharedPreferences;
 * bản thật phải cập nhật settlement_transactions trong Room @Transaction.
 */
class DebtSplitFragment : DialogFragment() {
    private var rootLayout: LinearLayout? = null
    private val prefName = "tripmate_debt_demo"

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val d = resources.displayMetrics.density
        val layout = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20*d).toInt(), (16*d).toInt(), (20*d).toInt(), (16*d).toInt())
        }
        rootLayout = layout
        return ScrollView(requireContext()).apply { addView(layout) }
    }

    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        render()
    }

    private fun render() {
        val ctx = requireContext()
        val container = rootLayout ?: return
        container.removeAllViews()
        container.addView(TextView(ctx).apply {
            text = "Chia nợ nhóm (demo)"
            textSize = 22f
        })
        val approved = ExpenseDraftStore.demoMembers()
            .filter { it.joinStatus == "APPROVED" }.map { it.id }
        val drafts = ExpenseDraftStore.all(ctx)
        val payments: List<Pair<Long, Long>>
        val splits: List<Pair<Long, Long>>
        if (drafts.isEmpty()) {
            payments = listOf(1L to 1_620_000L, 2L to 480_000L, 3L to 2_100_000L)
            splits = listOf(1L,2L,3L,4L).map { it to 1_050_000L }
        } else {
            payments = drafts.map { it.payerMemberId to it.amount }
            splits = drafts.flatMap { expense ->
                DebtSimplifier.splitEqually(expense.amount, expense.splitMemberIds).toList()
            }
        }
        val prefs = ctx.getSharedPreferences(prefName, 0)
        val completedKeys = prefs.getStringSet("done", emptySet())?.toSet().orEmpty()
        val completed = completedKeys.mapNotNull { key ->
            val parts = key.split(":")
            if (parts.size != 3) null else runCatching {
                DebtSimplifier.DebtTx(parts[0].toLong(), parts[1].toLong(), parts[2].toLong())
            }.getOrNull()
        }
        val balances = try {
            DebtSimplifier.computeNetBalances(approved, payments, splits, completed)
        } catch (e: Exception) {
            container.addView(TextView(ctx).apply { text = "Dữ liệu demo đã đổi, cần xóa trạng thái cũ: ${e.message}" })
            container.addView(Button(ctx).apply {
                text = "Đặt lại trạng thái demo"
                setOnClickListener { prefs.edit().remove("done").apply(); render() }
            })
            return
        }
        val proposed = DebtSimplifier.simplifyDebts(balances)
        val names = ExpenseDraftStore.demoMembers().associate { it.id to it.name }
        if (proposed.isEmpty()) container.addView(TextView(ctx).apply {
            text = "Không còn khoản nợ cần chuyển"
        })
        proposed.forEach { transaction ->
            val label = "${names[transaction.fromMemberId]} → ${names[transaction.toMemberId]}: ${transaction.amount.toCurrencyVn()}"
            container.addView(TextView(ctx).apply { text = label; textSize = 16f })
            container.addView(Button(ctx).apply {
                text = "Đánh dấu đã chuyển"
                setOnClickListener {
                    val key = "${transaction.fromMemberId}:${transaction.toMemberId}:${transaction.amount}"
                    prefs.edit().putStringSet("done", completedKeys + key).apply()
                    render()
                }
            })
        }
        if (completed.isNotEmpty()) {
            container.addView(TextView(ctx).apply { text = "Đã hoàn thành (nhấn để hoàn tác)"; textSize = 17f })
            completed.forEach { tx ->
                val key = "${tx.fromMemberId}:${tx.toMemberId}:${tx.amount}"
                container.addView(Button(ctx).apply {
                    text = "Hoàn tác ${names[tx.fromMemberId]} → ${names[tx.toMemberId]} (${tx.amount.toCurrencyVn()})"
                    setOnClickListener { prefs.edit().putStringSet("done", completedKeys - key).apply(); render() }
                })
            }
        }
        container.addView(TextView(ctx).apply {
            text = "VietQR chưa tích hợp; cần bank account và ZXing để tạo mã thanh toán thực."
            textSize = 12f
        })
    }

    override fun onDestroyView() {
        rootLayout = null
        super.onDestroyView()
    }
}
