package vn.udn.ute.tripmate.ui.member

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentNotificationsBinding
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.ui.adapter.NoticeAdapter
import vn.udn.ute.tripmate.ui.trip.BUNDLE_HUB_TAB
import vn.udn.ute.tripmate.ui.trip.REQ_KEY_HUB_TAB
import vn.udn.ute.tripmate.ui.trip.TripHubPagerAdapter
import vn.udn.ute.tripmate.ui.trip.openTripHubTab
import vn.udn.ute.tripmate.ui.trip.openTripScreen
import vn.udn.ute.tripmate.utils.applySystemInsetsPadding
import vn.udn.ute.tripmate.viewmodel.NoticeViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

/** Màn danh sách thông báo, mở từ nút chuông ở Trang chủ. */
@OptIn(ExperimentalCoroutinesApi::class)
class NotificationsFragment : Fragment() {
    private var _binding: FragmentNotificationsBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: NoticeViewModel by viewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }
    private val retry = MutableStateFlow(0)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentNotificationsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding.root.applySystemInsetsPadding(bottom = true)
        binding.header.tvHeaderTitle.setText(R.string.home_cd_notifications)
        binding.header.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        val adapter = NoticeAdapter(::open)
        binding.rvNotices.adapter = adapter
        binding.btnNoticeRetry.setOnClickListener { retry.value++ }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(session.currentTripId, retry) { tripId, _ -> tripId }
                    .flatMapLatest { viewModel.inbox(it) }
                    .collect { render(it, adapter) }
            }
        }
    }

    private fun render(
        state: UiState<List<NoticeItem>>,
        adapter: NoticeAdapter,
    ) {
        adapter.submitList((state as? UiState.Success)?.data.orEmpty())
        binding.rvNotices.isVisible = state is UiState.Success
        binding.progressNotices.isVisible = state is UiState.Loading
        binding.layoutNoticeState.isVisible = state is UiState.Empty || state is UiState.Error
        binding.btnNoticeRetry.isVisible = state is UiState.Error
        binding.tvNoticeState.setText(
            when {
                state is UiState.Error -> R.string.notice_error
                session.currentTripId.value == null -> R.string.state_empty_no_trip
                else -> R.string.notice_empty
            },
        )
    }

    private fun open(item: NoticeItem) {
        when (item.kind) {
            NoticeKind.EXPENSE -> {
                requireActivity().supportFragmentManager.setFragmentResult(
                    REQ_KEY_HUB_TAB,
                    Bundle().apply { putInt(BUNDLE_HUB_TAB, TripHubPagerAdapter.TAB_EXPENSE) },
                )
                requireActivity().onBackPressedDispatcher.onBackPressed()
                openTripHubTab()
            }
            NoticeKind.POLL -> openTripScreen(GroupPollFragment.newInstance())
            NoticeKind.JOIN_REQUEST -> openTripScreen(MemberListFragment())
        }
    }

    override fun onDestroyView() {
        binding.rvNotices.adapter = null
        _binding = null
        super.onDestroyView()
    }
}
