package vn.udn.ute.tripmate.ui.expense

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentExpenseStatsBinding
import vn.udn.ute.tripmate.model.ExpenseCategory
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.adapter.CategoryStatAdapter
import vn.udn.ute.tripmate.ui.adapter.CategoryStatRow
import vn.udn.ute.tripmate.ui.trip.openTripScreen
import vn.udn.ute.tripmate.utils.applySystemInsetsPadding
import vn.udn.ute.tripmate.utils.toCurrencyVn
import vn.udn.ute.tripmate.viewmodel.ExpenseOverview
import vn.udn.ute.tripmate.viewmodel.ExpenseViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

/** Frame 25 Thống kê chi tiêu (Hiền, H-03): Donut theo danh mục, chỉ tính khoản chi hợp lệ. */
class ExpenseStatsFragment : Fragment() {
    private var _binding: FragmentExpenseStatsBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: ExpenseViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentExpenseStatsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding.layoutStatsRoot.applySystemInsetsPadding(bottom = true)
        binding.header.tvHeaderTitle.setText(R.string.stats_title)
        binding.header.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.btnExportFromStats.setOnClickListener { openTripScreen(ExportReportFragment.newInstance()) }
        val adapter = CategoryStatAdapter()
        binding.rvCategoryStats.layoutManager = LinearLayoutManager(requireContext())
        binding.rvCategoryStats.adapter = adapter

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { session.currentTripId.collect(viewModel::bind) }
                launch { viewModel.overview.collect { render(it, adapter) } }
                launch { viewModel.events.collect(::showExpenseEvent) }
            }
        }
    }

    private fun render(
        state: UiState<ExpenseOverview>,
        adapter: CategoryStatAdapter,
    ) {
        val data = (state as? UiState.Success)?.data
        val totals = data?.let(::categoryTotals).orEmpty()
        val total = totals.values.sum()
        val entries = totals.entries.toList()
        val rows =
            entries.mapIndexed { index, (category, amount) ->
                CategoryStatRow(
                    categoryId = category.name,
                    label = getString(category.labelRes()),
                    amount = amount,
                    percent = percentOf(amount, total),
                    colorRes = category.colorRes(),
                    isFirst = index == 0,
                    isLast = index == entries.lastIndex,
                )
            }
        adapter.submitList(rows)
        binding.btnExportFromStats.isEnabled = data != null
        binding.donutChart.setSlices(
            totals.map { (category, amount) ->
                DonutChartView.Slice(amount, ContextCompat.getColor(requireContext(), category.colorRes()))
            },
        )
        binding.tvStatsTotal.text = total.toCurrencyVn()
        binding.tvStatsEmpty.isVisible = rows.isEmpty()
        binding.tvStatsEmpty.text =
            when (state) {
                is UiState.Error -> state.message
                UiState.Empty -> getString(R.string.state_empty_no_trip)
                UiState.Loading -> getString(R.string.state_loading)
                is UiState.Success -> getString(R.string.expense_list_empty)
            }
    }

    override fun onDestroyView() {
        binding.rvCategoryStats.adapter = null
        _binding = null
        super.onDestroyView()
    }

    companion object {
        fun newInstance() = ExpenseStatsFragment()

        /** Tổng theo danh mục (thứ tự enum), bỏ khoản chi lỗi dữ liệu; danh mục bằng 0 không hiện. */
        internal fun categoryTotals(data: ExpenseOverview): Map<ExpenseCategory, Long> {
            val invalid = data.invalidExpenseIds.toSet()
            val sums =
                data.expenses
                    .filter { it.id !in invalid }
                    .groupBy { ExpenseCategory.fromId(it.categoryId) }
                    .mapValues { (_, items) -> items.sumOf { it.amount } }
            return ExpenseCategory.entries.mapNotNull { c -> sums[c]?.takeIf { it > 0L }?.let { c to it } }.toMap()
        }

        /** Phần trăm làm tròn, không chia cho 0. */
        internal fun percentOf(
            amount: Long,
            total: Long,
        ): Int = if (total <= 0L) 0 else ((amount * 100.0) / total + 0.5).toInt()
    }
}
