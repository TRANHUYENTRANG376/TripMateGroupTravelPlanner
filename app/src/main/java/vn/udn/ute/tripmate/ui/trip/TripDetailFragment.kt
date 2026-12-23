package vn.udn.ute.tripmate.ui.trip

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import coil.load
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vn.udn.ute.tripmate.MainActivity
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.data.remote.sql.SqlReport
import vn.udn.ute.tripmate.databinding.FragmentTripDetailBinding
import vn.udn.ute.tripmate.model.Activity
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.expense.ExportReportFragment
import vn.udn.ute.tripmate.ui.member.InviteQrFragment
import vn.udn.ute.tripmate.utils.AlarmTime
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.SqlReportCsv
import vn.udn.ute.tripmate.utils.WakeTimes
import vn.udn.ute.tripmate.utils.applyVisibility
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.utils.toCurrencyVn
import vn.udn.ute.tripmate.utils.toShortCurrencyVn
import vn.udn.ute.tripmate.viewmodel.ExpenseOverview
import vn.udn.ute.tripmate.viewmodel.ExpenseViewModel
import vn.udn.ute.tripmate.viewmodel.PrepViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel
import vn.udn.ute.tripmate.viewmodel.SqlStatsViewModel
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * Frame 13 Chi tiết chuyến đi (DAC_TA_V7 Mục 6, Figma 406:6636): trips theo thời gian thực.
 * "Đã chi" và "Còn lại" lấy từ ExpenseViewModel (Hiền), số địa điểm từ lịch trình (ScheduleRepository qua
 * ExpenseViewModel.activities), số thành viên từ Trip.memberIds. Lối tắt chỉ mở màn có sẵn.
 * Chỉ Trưởng nhóm thấy nút Sửa (Rules chỉ cho Trưởng nhóm sửa trips).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TripDetailFragment : Fragment() {
    private var _binding: FragmentTripDetailBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: TripViewModel by viewModels { factory }
    private val expenseViewModel: ExpenseViewModel by viewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }
    private val prepViewModel: PrepViewModel by viewModels { factory }
    private val sqlViewModel: SqlStatsViewModel by viewModels { factory }

    private val tripId: String get() = requireArguments().getString(BUNDLE_TRIP_ID).orEmpty()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentTripDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        viewModel.bind(tripId)
        expenseViewModel.bind(tripId)
        binding.layoutEmpty.tvEmptyMessage.setText(R.string.state_empty_default)
        binding.layoutEmpty.layoutEmptyHeader.isVisible = true
        binding.layoutEmpty.btnEmptyBack.isVisible = true
        binding.layoutEmpty.btnEmptyBack.setOnClickListener { goBack() }
        binding.layoutError.btnRetry.setOnClickListener { viewModel.retryTrip() }
        binding.btnBack.setOnClickListener { goBack() }
        binding.btnEditTrip.setOnClickListener { openTripScreen(EditTripFragment.newInstance(tripId)) }
        binding.btnOpenSchedule.setOnClickListener { openHub(null) }
        binding.rowSchedule.setOnClickListener { openHub(null) }
        binding.rowExpense.setOnClickListener { openHub(TripHubPagerAdapter.TAB_EXPENSE) }
        binding.rowPrep.setOnClickListener {
            session.selectTrip(tripId)
            (requireActivity() as? MainActivity)?.openTab(R.id.nav_prep)
        }
        // Hai màn dưới đọc chuyến đang chọn từ SessionViewModel nên chọn chuyến trước khi mở.
        binding.rowExport.setOnClickListener {
            session.selectTrip(tripId)
            openTripScreen(ExportReportFragment.newInstance())
        }
        binding.btnInviteFriends.setOnClickListener {
            session.selectTrip(tripId)
            openTripScreen(InviteQrFragment.newInstance())
        }
        binding.tvRowExportSub.setText(R.string.trip_detail_export_sub)
        binding.btnSqlReport.setOnClickListener { sqlViewModel.requestReport(tripId) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.tripState.collect(::render) }
                launch {
                    viewModel.tripState
                        .map { (it as? UiState.Success)?.data?.trip }
                        .distinctUntilChanged()
                        .flatMapLatest { trip ->
                            val today = LocalDate.now(ZoneId.of(Constants.TIME_ZONE_ID))
                            prepViewModel.wakeTimes(listOfNotNull(trip), today)
                        }.collect { renderWake(it[tripId]) }
                }
                launch { expenseViewModel.overview.collect(::renderExpense) }
                launch { expenseViewModel.activities.collect(::renderActivities) }
                sqlViewModel.checkAvailable()
                launch { sqlViewModel.available.collect { binding.btnSqlReport.isVisible = it } }
                launch { sqlViewModel.exporting.collect { binding.btnSqlReport.isEnabled = !it } }
                launch { sqlViewModel.reports.collect(::shareSqlReport) }
            }
        }
    }

    /** Chưa có hoạt động hoặc chưa lưu cấu hình chuẩn bị thì ẩn dòng phụ. */
    private fun renderWake(times: WakeTimes?) {
        binding.tvRowPrepSub.isVisible = times != null
        binding.tvRowPrepSub.text =
            times?.let {
                getString(R.string.trip_wake_line, AlarmTime.formatTime(it.wakeMin), AlarmTime.formatTime(it.departMin))
            }
    }

    private fun goBack() = requireActivity().onBackPressedDispatcher.onBackPressed()

    /** Mở tab Lịch trình (TripHub); tab con khác thì gửi Fragment Result trước để TripHub chọn sẵn. */
    private fun openHub(tab: Int?) {
        session.selectTrip(tripId)
        tab?.let {
            requireActivity().supportFragmentManager.setFragmentResult(
                REQ_KEY_HUB_TAB,
                Bundle().apply { putInt(BUNDLE_HUB_TAB, it) },
            )
        }
        openTripHubTab()
    }

    private fun render(state: UiState<TripListItem>) {
        state.applyVisibility(
            content = binding.layoutTripContent,
            skeleton = binding.layoutSkeleton.root,
            empty = binding.layoutEmpty.root,
            error = binding.layoutError.root,
        )
        when (state) {
            is UiState.Error -> binding.layoutError.tvErrorMessage.text = state.message
            is UiState.Success -> bindTrip(state.data)
            else -> Unit
        }
    }

    private fun bindTrip(item: TripListItem) {
        val trip = item.trip
        val days = item.dayCount()
        binding.chipTripStatus.text = item.countdownText(requireContext(), LocalDate.now(ZoneId.of(Constants.TIME_ZONE_ID)))
        binding.tvTripTitle.text = getString(R.string.trip_detail_title_days, trip.title, days, (days - 1).coerceAtLeast(0))
        binding.tvTripDates.text =
            getString(
                R.string.trip_detail_dates_members,
                getString(R.string.trip_dates_range, trip.startDate.toDisplayDate(), trip.endDate.toDisplayDate()),
                trip.memberIds.size,
            )
        binding.ivTripCover.load(trip.coverImageUrl) { crossfade(true) }
        binding.tvStatMembers.text = trip.memberIds.size.toString()
        binding.tvTripDestination.text = getString(R.string.trip_detail_destination, trip.destination)
        binding.tvTripLodging.text = getString(R.string.trip_detail_lodging, trip.lodgingName)
        binding.tvTripPaceBudget.text =
            getString(
                R.string.trip_detail_pace_budget,
                getString(trip.paceLevel.labelRes()),
                getString(trip.budgetTier.labelRes()),
            )
        binding.tvTripCode.text = getString(R.string.trip_item_code, trip.tripCode)
        binding.btnEditTrip.isVisible = trip.createdBy == viewModel.currentUid
    }

    /** Số liệu chi tiêu do ExpenseViewModel tính (chỉ khoản hợp lệ); lỗi hoặc đang tải thì để dấu gạch. */
    private fun renderExpense(state: UiState<ExpenseOverview>) {
        val budget = (state as? UiState.Success)?.data?.budget
        binding.tvStatSpent.text = budget?.totalSpent?.toShortCurrencyVn() ?: getString(R.string.trip_detail_stat_unknown)
        binding.tvRowExpenseSub.text =
            when {
                budget == null -> ""
                budget.isOverBudget ->
                    getString(
                        R.string.trip_detail_expense_over,
                        budget.totalBudget.toCurrencyVn(),
                        (-budget.remaining).toCurrencyVn(),
                    )
                else -> getString(R.string.trip_detail_expense_sub, budget.totalBudget.toCurrencyVn(), budget.remaining.toCurrencyVn())
            }
    }

    private fun renderActivities(activities: List<Activity>) {
        binding.tvStatPlaces.text = activities.size.toString()
        val first = activities.filter { it.dayIndex == 1 }.minByOrNull { it.orderIndex }
        binding.tvRowScheduleSub.text =
            if (first == null) {
                getString(R.string.trip_detail_schedule_empty)
            } else {
                getString(R.string.trip_detail_schedule_first, AlarmTime.formatTime(first.startTimeMin), first.title)
            }
    }

    /** Ghi CSV vào cache/exports rồi mở trình chia sẻ của hệ thống. */
    private suspend fun shareSqlReport(report: SqlReport?) {
        val context = requireContext().applicationContext
        val headers =
            SqlReportCsv.Headers(
                trip = getString(R.string.sql_csv_trip_header),
                members = getString(R.string.sql_csv_members_header),
                activities = getString(R.string.sql_csv_activities_header),
                expenses = getString(R.string.sql_csv_expenses_header),
            )
        val file =
            report?.let {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                        val code = it.trip.code.filter(Char::isLetterOrDigit).ifEmpty { "chuyen_di" }
                        val target = File(dir, "TripMate_SQL_$code.csv")
                        target.writeText(SqlReportCsv.build(it, headers))
                        target
                    }.getOrNull()
                }
            }
        val view = _binding?.root ?: return
        if (file == null) {
            view.showSnackbar(getString(R.string.sql_report_failed))
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send =
            Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        try {
            startActivity(Intent.createChooser(send, getString(R.string.sql_report_chooser)))
        } catch (_: ActivityNotFoundException) {
            view.showSnackbar(getString(R.string.sql_report_failed))
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val BUNDLE_TRIP_ID = "BUNDLE_TRIP_ID"

        fun newInstance(tripId: String) =
            TripDetailFragment().apply {
                arguments = Bundle().apply { putString(BUNDLE_TRIP_ID, tripId) }
            }
    }
}
