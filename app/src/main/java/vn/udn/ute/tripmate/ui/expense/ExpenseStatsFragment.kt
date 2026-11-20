package vn.udn.ute.tripmate.ui.expense

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.fragment.app.DialogFragment
import vn.udn.ute.tripmate.utils.toCurrencyVn

/** Biểu đồ demo lấy dữ liệu đã lưu; tương lai thay bằng StateFlow/Room. */
class ExpenseStatsFragment : DialogFragment() {
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(20))
        }
        val drafts = ExpenseDraftStore.all(ctx)
        val grouped = drafts.groupBy { it.category }
            .mapValues { (_, items) -> items.sumOf { it.amount } }
        val heading = TextView(ctx).apply {
            text = "Thống kê chi tiêu (bản cục bộ)"
            textSize = 21f
            setTextColor(android.graphics.Color.rgb(15,122,99))
        }
        layout.addView(heading)
        if (drafts.isEmpty()) {
            layout.addView(TextView(ctx).apply {
                text = "Chưa có khoản chi nào. Hãy thêm khoản chi trước."
                textSize = 15f
            })
        }
        val chart = DonutChartView(ctx).apply { setValues(grouped.values.toList()) }
        layout.addView(chart, LinearLayout.LayoutParams(dp(230), dp(230)).apply { gravity = android.view.Gravity.CENTER_HORIZONTAL })
        val total = grouped.values.sum()
        layout.addView(TextView(ctx).apply { text = "Tổng chi: ${total.toCurrencyVn()}"; textSize = 18f })
        grouped.forEach { (category, amount) ->
            layout.addView(TextView(ctx).apply {
                text = "$category: ${amount.toCurrencyVn()}"
                textSize = 16f
                setPadding(0,dp(8),0,dp(8))
            })
        }
        return ScrollView(ctx).apply { addView(layout) }
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
}
