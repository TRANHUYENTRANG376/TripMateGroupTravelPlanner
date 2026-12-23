package vn.udn.ute.tripmate.ui.member

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointForward
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.DialogAddPollOptionBinding
import vn.udn.ute.tripmate.databinding.DialogCreatePollBinding
import vn.udn.ute.tripmate.databinding.FragmentGroupPollBinding
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.adapter.PollAdapter
import vn.udn.ute.tripmate.ui.adapter.PollRow
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.applySystemInsetsPadding
import vn.udn.ute.tripmate.viewmodel.MemberEvent
import vn.udn.ute.tripmate.viewmodel.MemberViewModel
import vn.udn.ute.tripmate.viewmodel.PollCard
import vn.udn.ute.tripmate.viewmodel.SessionViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Frame 32 Bình chọn nhóm (Hiền, H-06): tạo bình chọn (câu hỏi, hạn chót), thêm phương án bằng Dialog, bỏ/đổi phiếu
 * (votes/{uid}), kết quả realtime cập nhật bằng Payload, tự coi là đóng khi quá hạn hoặc khi người tạo/Trưởng nhóm đóng.
 * Mở từ Tab Thành viên. Ghi không await; lỗi ghi hiện qua WriteEvents ở MainActivity.
 */
class GroupPollFragment : Fragment() {
    private var _binding: FragmentGroupPollBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: MemberViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private val zone: ZoneId = ZoneId.of(Constants.TIME_ZONE_ID)
    private val format: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy")

    /** Dialog Tạo bình chọn đang mở và hạn chót đã chọn (mất khi xoay màn hình: người dùng mở lại). */
    private var createDialog: DialogCreatePollBinding? = null
    private var draftDeadline: Long? = null

    /** (pollId, câu hỏi) của các bình chọn còn nhận phương án. */
    private var addablePolls: List<Pair<String, String>> = emptyList()
    private var isEmptyList = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentGroupPollBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        // Bộ chọn ngày/giờ khôi phục sau xoay màn hình không còn listener: đóng đi để tránh chọn mà không có tác dụng.
        listOf(TAG_DATE, TAG_TIME).forEach { tag ->
            (childFragmentManager.findFragmentByTag(tag) as? DialogFragment)?.dismissAllowingStateLoss()
        }
        binding.layoutPollRoot.applySystemInsetsPadding(bottom = true)
        binding.header.tvHeaderTitle.setText(R.string.poll_title)
        binding.header.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.header.btnHeaderAction.contentDescription = getString(R.string.poll_create)
        binding.header.btnHeaderAction.setOnClickListener { showCreateDialog() }
        binding.stateError.btnRetry.setOnClickListener { viewModel.retry() }
        binding.btnProposeOption.setOnClickListener { proposeOption() }

        val adapter =
            PollAdapter(
                onVote = viewModel::vote,
                onClose = ::confirmClose,
            )
        binding.rvPolls.layoutManager = LinearLayoutManager(requireContext())
        binding.rvPolls.adapter = adapter

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { session.currentTripId.collect(viewModel::bind) }
                launch {
                    val memberCount =
                        viewModel.screen
                            .map { state -> (state as? UiState.Success)?.data?.approved?.count { it.isActive } ?: 0 }
                            .distinctUntilChanged()
                    combine(viewModel.polls, memberCount) { polls, count -> polls to count }
                        .collect { (polls, count) -> render(polls, count, adapter) }
                }
                launch {
                    viewModel.events.collect { event ->
                        if (event is MemberEvent.Message) Toast.makeText(requireContext(), event.text, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun render(
        state: UiState<List<PollCard>>,
        memberCount: Int,
        adapter: PollAdapter,
    ) {
        binding.stateSkeleton.root.isVisible = state is UiState.Loading
        binding.tvPollEmpty.isVisible = state is UiState.Empty
        binding.stateError.root.isVisible = state is UiState.Error
        binding.rvPolls.isVisible = state is UiState.Success
        binding.header.btnHeaderAction.isVisible = state is UiState.Success || state is UiState.Empty
        if (state is UiState.Error) binding.stateError.tvErrorMessage.text = state.message
        val cards = (state as? UiState.Success)?.data.orEmpty()
        addablePolls =
            cards
                .filter { !it.isClosed && it.options.size < PollLogic.MAX_OPTIONS }
                .map { it.poll.id to it.poll.question }
        isEmptyList = state is UiState.Empty
        binding.btnProposeOption.isVisible = isEmptyList || addablePolls.isNotEmpty()
        binding.btnProposeOption.setText(if (isEmptyList) R.string.poll_create else R.string.poll_propose)
        adapter.submitList(cards.flatMap { toRows(it, memberCount) })
    }

    private fun toRows(
        card: PollCard,
        memberCount: Int,
    ): List<PollRow> {
        val poll = card.poll
        val deadline = format.format(Instant.ofEpochMilli(poll.deadlineAtMillis).atZone(zone))
        val meta =
            buildList {
                if (card.creatorName.isNotEmpty()) add(getString(R.string.poll_by, card.creatorName))
                add(getString(if (card.isClosed) R.string.poll_deadline_closed else R.string.poll_deadline_open, deadline))
            }.joinToString(" · ")
        val status = getString(if (card.isClosed) R.string.poll_closed_badge else R.string.poll_open_badge)
        val badge =
            if (memberCount > 0) {
                getString(R.string.poll_badge_members, status, card.totalVotes, memberCount)
            } else {
                getString(R.string.poll_badge_votes, status, card.totalVotes)
            }
        val rows =
            mutableListOf<PollRow>(
                PollRow.Header(poll.id, poll.question, meta, badge, showClose = card.canClose && !card.isClosed),
            )
        val topVotes = card.options.maxOfOrNull { it.votes } ?: 0
        card.options.forEach { o ->
            val votes = getString(R.string.poll_total_votes, o.votes)
            rows +=
                PollRow.Option(
                    pollId = poll.id,
                    optionId = o.optionId,
                    title = o.title,
                    subtitle = listOfNotNull(votes, o.subtitle?.takeIf { it.isNotBlank() }).joinToString(" · "),
                    percentLabel = getString(R.string.poll_percent, o.percent),
                    percent = o.percent,
                    isMine = o.isMine,
                    isLeading = topVotes > 0 && o.votes == topVotes,
                    enabled = !card.isClosed,
                )
        }
        val hint =
            when {
                card.options.isEmpty() -> getString(R.string.poll_no_options)
                !card.isClosed && card.myOptionId == null -> getString(R.string.poll_tap_to_vote)
                else -> ""
            }
        if (hint.isNotEmpty()) rows += PollRow.Footer(poll.id, hint)
        return rows
    }

    /** Nút đáy: chưa có bình chọn thì tạo mới; nhiều bình chọn đang mở thì hỏi thêm vào bình chọn nào. */
    private fun proposeOption() {
        val polls = addablePolls
        when {
            isEmptyList -> showCreateDialog()
            polls.size == 1 -> showAddOptionDialog(polls.first().first)
            polls.size > 1 ->
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.poll_propose_pick)
                    .setItems(polls.map { it.second }.toTypedArray()) { _, i -> showAddOptionDialog(polls[i].first) }
                    .setNegativeButton(R.string.expense_cancel, null)
                    .show()
        }
    }

    // ---------- Tạo bình chọn

    private fun showCreateDialog() {
        if (createDialog != null) return
        val dialogBinding = DialogCreatePollBinding.inflate(layoutInflater)
        createDialog = dialogBinding
        draftDeadline = null
        dialogBinding.edtPollQuestion.doAfterTextChanged { dialogBinding.tilPollQuestion.error = null }
        dialogBinding.btnPickDeadline.setOnClickListener { pickDeadlineDate() }
        val dialog =
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.poll_create)
                .setView(dialogBinding.root)
                .setCancelable(false)
                .setNegativeButton(R.string.expense_cancel, null)
                .setPositiveButton(R.string.poll_create, null)
                .create()
        dialog.setOnDismissListener {
            createDialog = null
            draftDeadline = null
        }
        dialog.setOnShowListener {
            // Bấm Tạo khi dữ liệu sai thì giữ Dialog mở và báo lỗi tại chỗ.
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val question =
                    dialogBinding.edtPollQuestion.text
                        ?.toString()
                        .orEmpty()
                when (val invalid = viewModel.createPoll(question, draftDeadline)) {
                    null -> dialog.dismiss()
                    PollLogic.Invalid.DeadlineTooSoon -> dialogBinding.tvDeadlineError.isVisible = true
                    else -> dialogBinding.tilPollQuestion.error = errorText(invalid)
                }
            }
        }
        dialog.show()
    }

    private fun pickDeadlineDate() {
        if (childFragmentManager.findFragmentByTag(TAG_DATE) != null) return
        val today = LocalDate.now(zone)
        // MaterialDatePicker dùng mili giây 00:00 UTC của ngày được chọn.
        val todayUtc = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val picker =
            MaterialDatePicker.Builder
                .datePicker()
                .setTitleText(R.string.poll_deadline_pick)
                .setSelection(
                    today
                        .plusDays(1)
                        .atStartOfDay(ZoneOffset.UTC)
                        .toInstant()
                        .toEpochMilli(),
                ).setCalendarConstraints(
                    CalendarConstraints.Builder().setValidator(DateValidatorPointForward.from(todayUtc)).build(),
                ).build()
        picker.addOnPositiveButtonClickListener { selection ->
            pickDeadlineTime(Instant.ofEpochMilli(selection).atZone(ZoneOffset.UTC).toLocalDate())
        }
        picker.show(childFragmentManager, TAG_DATE)
    }

    private fun pickDeadlineTime(date: LocalDate) {
        val picker =
            MaterialTimePicker
                .Builder()
                .setTimeFormat(TimeFormat.CLOCK_24H)
                .setHour(DEFAULT_DEADLINE_HOUR)
                .setMinute(0)
                .setTitleText(R.string.poll_deadline_pick)
                .build()
        picker.addOnPositiveButtonClickListener {
            val deadline = date.atTime(LocalTime.of(picker.hour, picker.minute)).atZone(zone)
            draftDeadline = deadline.toInstant().toEpochMilli()
            createDialog?.let { d ->
                d.btnPickDeadline.text = getString(R.string.poll_deadline_value, format.format(deadline))
                d.tvDeadlineError.isVisible = false
            }
        }
        picker.show(childFragmentManager, TAG_TIME)
    }

    // ---------- Thêm phương án, đóng bình chọn

    private fun showAddOptionDialog(pollId: String) {
        val dialogBinding = DialogAddPollOptionBinding.inflate(layoutInflater)
        dialogBinding.edtOptionTitle.doAfterTextChanged { dialogBinding.tilOptionTitle.error = null }
        val dialog =
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.poll_add_option)
                .setView(dialogBinding.root)
                .setCancelable(false)
                .setNegativeButton(R.string.expense_cancel, null)
                .setPositiveButton(R.string.poll_save, null)
                .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val invalid =
                    viewModel.addOption(
                        pollId,
                        dialogBinding.edtOptionTitle.text
                            ?.toString()
                            .orEmpty(),
                        dialogBinding.edtOptionSubtitle.text?.toString(),
                    )
                if (invalid == null) dialog.dismiss() else dialogBinding.tilOptionTitle.error = errorText(invalid)
            }
        }
        dialog.show()
    }

    private fun confirmClose(pollId: String) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.poll_close_confirm_title)
            .setMessage(R.string.poll_close_confirm_message)
            .setCancelable(false)
            .setNegativeButton(R.string.expense_cancel, null)
            .setPositiveButton(R.string.poll_close) { _, _ -> viewModel.closePoll(pollId) }
            .show()
    }

    private fun errorText(invalid: PollLogic.Invalid): String =
        getString(
            when (invalid) {
                PollLogic.Invalid.EmptyQuestion -> R.string.poll_err_empty_question
                PollLogic.Invalid.QuestionTooLong -> R.string.poll_err_question_long
                PollLogic.Invalid.DeadlineTooSoon -> R.string.poll_err_deadline
                PollLogic.Invalid.EmptyOption -> R.string.poll_err_empty_option
                PollLogic.Invalid.OptionTooLong -> R.string.poll_err_option_long
                PollLogic.Invalid.DuplicateOption -> R.string.poll_err_duplicate_option
                PollLogic.Invalid.TooManyOptions -> R.string.poll_err_too_many
                PollLogic.Invalid.Closed -> R.string.poll_err_closed
            },
        )

    override fun onDestroyView() {
        binding.rvPolls.adapter = null
        createDialog = null
        draftDeadline = null
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val TAG_DATE = "poll_deadline_date"
        private const val TAG_TIME = "poll_deadline_time"
        private const val DEFAULT_DEADLINE_HOUR = 20

        fun newInstance() = GroupPollFragment()
    }
}
