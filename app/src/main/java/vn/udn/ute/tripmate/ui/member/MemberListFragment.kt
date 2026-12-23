package vn.udn.ute.tripmate.ui.member

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.ui.trip.HubAddAction
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentMemberListBinding
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.adapter.MemberAdapter
import vn.udn.ute.tripmate.ui.adapter.MemberRow
import vn.udn.ute.tripmate.ui.trip.backToHome
import vn.udn.ute.tripmate.ui.trip.openTripScreen
import vn.udn.ute.tripmate.viewmodel.MemberEvent
import vn.udn.ute.tripmate.viewmodel.MemberScreen
import vn.udn.ute.tripmate.viewmodel.MemberViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

/**
 * Tab C Thành viên trong TripHub (Hiền, frame 28, H-05). Realtime từ members; Trưởng nhóm duyệt/từ chối qua
 * reviewJoinRequest; thành viên rời nhóm qua leaveTrip (server chặn khi số dư khác 0). tripId lấy từ SessionViewModel.
 */
class MemberListFragment :
    Fragment(),
    HubAddAction {
    private var _binding: FragmentMemberListBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: MemberViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private var latest: MemberScreen? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentMemberListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        val adapter = MemberAdapter(onReview = viewModel::review)
        binding.rvMembers.layoutManager = LinearLayoutManager(requireContext())
        binding.rvMembers.adapter = adapter
        binding.btnInviteQr.setOnClickListener { openTripScreen(InviteQrFragment.newInstance()) }
        binding.btnLeaveTrip.setOnClickListener { confirmLeave() }
        binding.btnGroupPoll.setOnClickListener { openTripScreen(GroupPollFragment.newInstance()) }
        binding.stateError.btnRetry.setOnClickListener { viewModel.retry() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { session.currentTripId.collect(viewModel::bind) }
                launch {
                    combine(viewModel.screen, viewModel.busyUids) { s, busy -> s to busy }
                        .collect { (state, busy) -> render(state, busy, adapter) }
                }
                launch {
                    viewModel.leaving.collect {
                        binding.progressMember.isVisible = it
                        updateLeaveButton()
                    }
                }
                launch { viewModel.events.collect(::onEvent) }
            }
        }
    }

    private fun render(
        state: UiState<MemberScreen>,
        busy: Set<String>,
        adapter: MemberAdapter,
    ) {
        latest = (state as? UiState.Success)?.data
        val data = latest
        adapter.submitList(data?.let { toRows(it, busy) }.orEmpty())
        binding.rvMembers.isVisible = data != null
        binding.layoutMemberActions.isVisible = data != null
        // Figma: lối vào Bình chọn nhóm nằm ở đáy tab Lịch trình; tab Thành viên không có nút này.
        binding.btnGroupPoll.isVisible = false
        binding.stateError.root.isVisible = state is UiState.Error || state is UiState.Empty
        binding.stateError.btnRetry.isVisible = state is UiState.Error
        when (state) {
            is UiState.Error -> binding.stateError.tvErrorMessage.text = state.message
            UiState.Empty -> binding.stateError.tvErrorMessage.setText(R.string.state_empty_no_trip)
            else -> Unit
        }
        updateLeaveButton()
    }

    private fun updateLeaveButton() {
        val data = latest
        binding.btnLeaveTrip.isVisible = data != null &&
            !data.isLeader &&
            data.approved.any { it.uid == data.myUid && it.isActive }
        binding.btnLeaveTrip.isEnabled = !viewModel.leaving.value
    }

    private fun toRows(
        data: MemberScreen,
        busy: Set<String>,
    ): List<MemberRow> {
        val rows = mutableListOf<MemberRow>()
        rows +=
            data.approved.mapIndexed { index, m ->
                val status =
                    when {
                        !m.isActive -> getString(R.string.member_left)
                        m.uid == data.leaderId -> getString(R.string.member_role_leader)
                        // Figma: "Thành viên · Thủ quỹ" khi có vai trò phụ.
                        else ->
                            m.subRole?.takeIf { it.isNotBlank() }?.let { getString(R.string.member_role_with_sub, getString(R.string.member_role_member), it) }
                                ?: getString(R.string.member_role_member)
                    }
                MemberRow.Member(
                    m,
                    m.nickname,
                    status,
                    isPending = false,
                    canReview = false,
                    isBusy = false,
                    isMe = m.uid == data.myUid,
                    isFirst = index == 0,
                    isLast = index == data.approved.lastIndex,
                )
            }
        if (data.pending.isNotEmpty()) {
            rows += MemberRow.Header(getString(R.string.member_section_pending, data.pending.size))
            val code = data.trip?.tripCode.orEmpty()
            rows +=
                data.pending.mapIndexed { index, m ->
                    val status =
                        if (code.isBlank()) {
                            getString(R.string.member_waiting_leader)
                        } else {
                            getString(R.string.member_request_by_code, code)
                        }
                    MemberRow.Member(
                        m,
                        m.nickname,
                        status,
                        isPending = true,
                        canReview = data.isLeader,
                        isBusy = m.uid in busy,
                        isMe = m.uid == data.myUid,
                        isFirst = index == 0,
                        isLast = index == data.pending.lastIndex,
                    )
                }
        }
        return rows
    }

    private fun confirmLeave() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.member_leave_confirm_title)
            .setMessage(R.string.member_leave_confirm_message)
            .setCancelable(false)
            .setNegativeButton(R.string.expense_cancel, null)
            .setPositiveButton(R.string.member_leave) { _, _ -> viewModel.leave() }
            .show()
    }

    private fun onEvent(event: MemberEvent) {
        when (event) {
            is MemberEvent.Message -> Toast.makeText(requireContext(), event.text, Toast.LENGTH_LONG).show()
            MemberEvent.Left -> {
                Toast.makeText(requireContext(), R.string.member_left_done, Toast.LENGTH_LONG).show()
                // Đã bị gỡ khỏi memberIds: bỏ chuyến đang chọn để các listener không đọc tiếp rồi về Trang chủ.
                session.selectTrip(null)
                backToHome()
            }
        }
    }

    override fun onHubAdd() {
        openTripScreen(InviteQrFragment.newInstance())
    }

    override fun onDestroyView() {
        binding.rvMembers.adapter = null
        latest = null
        _binding = null
        super.onDestroyView()
    }
}
