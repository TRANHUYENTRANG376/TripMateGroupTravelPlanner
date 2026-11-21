package vn.udn.ute.tripmate.ui.expense

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.utils.toCurrencyVn

class ExpenseStatsFragment : DialogFragment() {
    companion object {
        fun newInstance(tripId: Long) = ExpenseStatsFragment().apply { arguments = FinanceTripArgs.of(tripId) }
    }

    override fun onCreateView(inflater: LayoutInflater, parent: ViewGroup?, state: Bundle?): View {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(20))
        }
        layout.addView(TextView(ctx).apply { text = "Thống kê chi tiêu từ Room"; textSize = 21f })
        val id = FinanceTripArgs.get(this)
        if (id == null) {
            layout.addView(TextView(ctx).apply { text = "Thiếu tripId của chuyến đi" })
        } else {
            viewLifecycleOwnerSafeLoad(layout, id, ::dp)
        }
        return ScrollView(ctx).apply { addView(layout) }
    }

    /** Called after view creation, because viewLifecycleOwner is unavailable in onCreateView. */
    private fun viewLifecycleOwnerSafeLoad(layout: LinearLayout, tripId: Long, dp: (Int) -> Int) {
        pendingLoad = Triple(layout, tripId, dp)
    }

    private var pendingLoad: Triple<LinearLayout, Long, (Int) -> Int>? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val (layout, id, dp) = pendingLoad ?: return
        pendingLoad = null
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { ExpenseRoomRepository(requireContext()).expenses(id) }.onSuccess { expenses ->
                val grouped = expenses.groupBy { it.category }.mapValues { it.value.sumOf { item -> item.amount } }
                if (expenses.isEmpty()) layout.addView(TextView(requireContext()).apply {
                    text = "Chưa có khoản chi nào trong chuyến đi"
                })
                val chart = DonutChartView(requireContext()).apply { setValues(grouped.values.toList()) }
                layout.addView(chart, LinearLayout.LayoutParams(dp(230), dp(230)).apply {
                    gravity = android.view.Gravity.CENTER_HORIZONTAL
                })
                layout.addView(TextView(requireContext()).apply {
                    text = "Tổng chi: ${expenses.sumOf { it.amount }.toCurrencyVn()}"; textSize = 18f
                })
                grouped.forEach { (category, amount) ->
                    layout.addView(TextView(requireContext()).apply {
                        text = "$category: ${amount.toCurrencyVn()}"; textSize = 16f
                        setPadding(0, dp(8), 0, dp(8))
                    })
                }
            }.onFailure {
                layout.addView(TextView(requireContext()).apply { text = "Lỗi Room: ${it.message}" })
            }
        }
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
}
