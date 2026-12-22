package vn.udn.ute.tripmate.ui.profile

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
import coil.load
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.MainActivity
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.ui.TopLevelDestination
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.data.remote.sql.SqlStats
import vn.udn.ute.tripmate.databinding.FragmentProfileBinding
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.model.UserProfile
import vn.udn.ute.tripmate.ui.expense.DebtSplitFragment
import vn.udn.ute.tripmate.ui.expense.ExportReportFragment
import vn.udn.ute.tripmate.ui.schedule.FavoritePlacesFragment
import vn.udn.ute.tripmate.ui.trip.TripListItem
import vn.udn.ute.tripmate.ui.trip.TripViewModel
import vn.udn.ute.tripmate.ui.trip.openTripScreen
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.ProfileViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel
import vn.udn.ute.tripmate.viewmodel.SqlStatsViewModel

/**
 * Hồ sơ cá nhân (K-06, frame 33, Tab 5). Đọc users/{uid}; số địa điểm đã lưu đếm bằng count() trên
 * users/{uid}/favorites. Ảnh đại diện nạp bằng Coil. Màu lấy từ tài nguyên nên tự đổi theo Light/Dark.
 */
class ProfileFragment :
    Fragment(),
    TopLevelDestination {
    override val navId: Int = R.id.nav_profile

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: ProfileViewModel by viewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }
    private val tripViewModel: TripViewModel by viewModels { factory }
    private val sqlViewModel: SqlStatsViewModel by viewModels { factory }

    // Số từ server SQL được ưu tiên; không có thì giữ số đếm từ Firestore.
    private var sqlStats: SqlStats? = null
    private var tripCount: Int? = null
    private var favoriteCount: Int? = null
    private var reviewCount: Int? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnHeaderSettings.setOnClickListener { openTripScreen(SettingsFragment.newInstance()) }
        binding.layoutMenuSettings.setOnClickListener { openTripScreen(SettingsFragment.newInstance()) }
        binding.btnEditProfile.setOnClickListener { openTripScreen(EditProfileFragment.newInstance()) }
        binding.layoutMenuFavorites.setOnClickListener { openTripScreen(FavoritePlacesFragment.newInstance()) }
        binding.layoutMenuPrep.setOnClickListener { (activity as? MainActivity)?.openTab(R.id.nav_prep) }
        binding.layoutMenuExpense.setOnClickListener {
            if (session.currentTripId.value != null) {
                openTripScreen(DebtSplitFragment.newInstance())
            } else {
                binding.root.showSnackbar(getString(R.string.profile_select_trip_first))
            }
        }
        binding.layoutMenuExport.setOnClickListener {
            if (session.currentTripId.value != null) {
                openTripScreen(ExportReportFragment.newInstance())
            } else {
                binding.root.showSnackbar(getString(R.string.profile_select_trip_first))
            }
        }
        binding.btnLogout.setOnClickListener { confirmSignOut(session) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.profile.collect(::renderProfile) }
                launch { viewModel.favoriteCount.collect(::renderFavoriteCount) }
                viewModel.refreshMyReviewCount()
                launch {
                    viewModel.myReviewCount.collect { count ->
                        reviewCount = count
                        renderStatNumbers()
                    }
                }
                launch { tripViewModel.tripsState.collect(::renderTrips) }
                sqlViewModel.loadStats()
                launch { sqlViewModel.stats.collect(::renderSqlStats) }
                launch {
                    viewModel.events.collect { event ->
                        val text =
                            when (event) {
                                is UiEvent.Message -> event.text
                                is UiEvent.WriteFailed -> event.text
                            }
                        binding.root.showSnackbar(text)
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun renderProfile(state: UiState<UserProfile>) {
        val user = (state as? UiState.Success)?.data
        binding.btnEditProfile.isEnabled = user != null
        binding.cardLogoutButton.isVisible = true
        binding.layoutProfileEmpty.isVisible = state is UiState.Error || state is UiState.Empty
        when {
            user != null -> {
                binding.tvProfileName.text = user.fullName.ifBlank { "Thành viên TripMate" }
                binding.tvProfileEmail.text = user.email
                renderAvatar(user)
            }
            state is UiState.Error -> {
                binding.tvProfileEmptyTitle.text = "Không thể tải hồ sơ"
                binding.tvProfileEmptySubtitle.text = state.message
            }
            state is UiState.Empty -> {
                binding.tvProfileEmptyTitle.text = "Chưa có hồ sơ"
                binding.tvProfileEmptySubtitle.text = "Hồ sơ sẽ hiện sau khi đồng bộ xong"
            }
        }
    }

    /** Số chuyến đi từ danh sách "chuyến của tôi"; đang tải hoặc lỗi thì không đoán số. */
    private fun renderTrips(state: UiState<List<TripListItem>>) {
        val count =
            when (state) {
                is UiState.Success -> state.data.size
                UiState.Empty -> 0
                else -> null
            }
        tripCount = count
        renderStatNumbers()
        binding.tvProfileRoleBadge.text =
            count?.let { getString(R.string.profile_badge_trips, it) } ?: getString(R.string.member_role_member)
    }

    private fun renderFavoriteCount(count: Int) {
        favoriteCount = count
        renderStatNumbers()
        binding.tvMenuFavoritesSubtitle.text = if (count > 0) "$count địa điểm đã lưu" else "Chưa có địa điểm yêu thích"
    }

    private fun renderSqlStats(stats: SqlStats?) {
        sqlStats = stats
        binding.layoutStatReviews.isVisible = true
        binding.viewStatDivider2.isVisible = true
        renderStatNumbers()
    }

    private fun renderStatNumbers() {
        binding.tvStatTripsCount.text = (sqlStats?.trips ?: tripCount)?.toString() ?: STAT_UNKNOWN
        binding.tvStatFavoritesCount.text = (sqlStats?.favorites ?: favoriteCount)?.toString() ?: STAT_UNKNOWN
        binding.tvStatReviewsCount.text = (sqlStats?.reviews ?: reviewCount)?.toString() ?: STAT_UNKNOWN
    }

    private fun renderAvatar(user: UserProfile) {
        binding.tvProfileInitials.text = initialsOf(user.fullName)
        val url = user.avatarUrl.orEmpty()
        binding.ivProfileAvatar.contentDescription = "Ảnh đại diện"
        if (url.isBlank()) {
            binding.ivProfileAvatar.isVisible = false
            binding.tvProfileInitials.isVisible = true
            return
        }
        binding.ivProfileAvatar.load(url) {
            crossfade(true)
            listener(
                onSuccess = { _, _ ->
                    _binding?.ivProfileAvatar?.isVisible = true
                    _binding?.tvProfileInitials?.isVisible = false
                },
                onError = { _, result ->
                    android.util.Log.w("TripMateAvatar", "Không tải được ảnh đại diện", result.throwable)
                    _binding?.ivProfileAvatar?.isVisible = false
                    _binding?.tvProfileInitials?.isVisible = true
                },
            )
        }
    }

    companion object {
        private const val STAT_UNKNOWN = "–"

        fun newInstance(): ProfileFragment = ProfileFragment()

        /** Hàm thuần: tối đa 2 chữ cái đầu của họ tên (chữ đầu và chữ cuối). */
        internal fun initialsOf(fullName: String): String {
            val words = fullName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            return when {
                words.isEmpty() -> "TM"
                words.size == 1 -> words[0].take(1).uppercase()
                else -> (words.first().take(1) + words.last().take(1)).uppercase()
            }
        }
    }
}
