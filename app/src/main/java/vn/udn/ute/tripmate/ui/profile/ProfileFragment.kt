package vn.udn.ute.tripmate.ui.profile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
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
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.databinding.FragmentProfileBinding
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.model.UserProfile
import vn.udn.ute.tripmate.ui.schedule.FavoritePlacesFragment
import vn.udn.ute.tripmate.ui.trip.openTripScreen
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.ProfileViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

class ProfileFragment : Fragment() {

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: ProfileViewModel by viewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        applyThemeColors()
        binding.btnHeaderSettings.setOnClickListener { openTripScreen(SettingsFragment.newInstance()) }
        binding.layoutMenuSettings.setOnClickListener { openTripScreen(SettingsFragment.newInstance()) }
        binding.btnEditProfile.setOnClickListener { openTripScreen(EditProfileFragment.newInstance()) }
        binding.layoutMenuFavorites.setOnClickListener { openTripScreen(FavoritePlacesFragment.newInstance()) }
        binding.layoutMenuPrep.setOnClickListener { (activity as? MainActivity)?.openTab(R.id.nav_prep) }
        binding.layoutMenuExpense.setOnClickListener {
            binding.root.showSnackbar("Quản lý dư nợ & VietQR nằm trong màn Chi tiêu của chuyến đi")
        }
        binding.layoutMenuExport.setOnClickListener {
            binding.root.showSnackbar("Xuất báo cáo nằm trong phân hệ Báo cáo của chuyến đi")
        }
        binding.btnLogout.setOnClickListener { confirmSignOut(session) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.profile.collect(::renderProfile) }
                launch { viewModel.favoriteCount.collect(::renderFavoriteCount) }
                launch {
                    viewModel.events.collect { event ->
                        val text = when (event) {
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
                binding.tvProfileRoleBadge.text = session.currentTrip.value?.title ?: "Chưa chọn chuyến đi"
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
        binding.tvStatTripsCount.text = STAT_UNKNOWN
        binding.tvStatReviewsCount.text = STAT_UNKNOWN
    }

    private fun renderFavoriteCount(count: Int) {
        binding.tvStatFavoritesCount.text = count.toString()
        binding.tvMenuFavoritesSubtitle.text = if (count > 0) "$count địa điểm đã lưu" else "Chưa có địa điểm yêu thích"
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
                onError = { _, _ ->
                    _binding?.ivProfileAvatar?.isVisible = false
                    _binding?.tvProfileInitials?.isVisible = true
                }
            )
        }
    }

    private fun applyThemeColors() {
        val context = requireContext()
        fun color(id: Int) = ContextCompat.getColor(context, id)
        binding.layoutProfileRoot.setBackgroundColor(color(R.color.color_bg_screen))
        binding.viewProfileHeaderBg.setBackgroundColor(color(R.color.color_primary_tint))
        binding.cardProfileAvatar.setCardBackgroundColor(color(R.color.color_primary_tint_2))
        binding.tvProfileInitials.setTextColor(color(R.color.color_primary))
        listOf(binding.cardProfileStats, binding.cardProfileMenu, binding.cardLogoutButton).forEach {
            it.setCardBackgroundColor(color(R.color.color_bg_surface))
            it.strokeColor = color(R.color.color_divider)
        }
        listOf(
            binding.cardMenuPrepIcon, binding.cardMenuFavoritesIcon, binding.cardMenuExpenseIcon,
            binding.cardMenuExportIcon, binding.cardMenuSettingsIcon
        ).forEach { it.setCardBackgroundColor(color(R.color.color_primary_tint_2)) }
        listOf(
            binding.viewStatDivider1, binding.viewStatDivider2, binding.viewMenuDivider1,
            binding.viewMenuDivider2, binding.viewMenuDivider3, binding.viewMenuDivider4
        ).forEach { it.setBackgroundColor(color(R.color.color_divider)) }
        binding.tvStatTripsCount.setTextColor(color(R.color.color_primary))
        listOf(binding.tvStatFavoritesCount, binding.tvStatReviewsCount, binding.tvProfileName).forEach {
            it.setTextColor(color(R.color.color_text_primary))
        }
        listOf(
            binding.tvMenuPrepTitle, binding.tvMenuFavoritesTitle, binding.tvMenuExpenseTitle,
            binding.tvMenuExportTitle, binding.tvMenuSettingsTitle, binding.tvProfileEmptyTitle
        ).forEach { it.setTextColor(color(R.color.color_text_primary)) }
        listOf(
            binding.tvStatTripsLabel, binding.tvStatFavoritesLabel, binding.tvStatReviewsLabel, binding.tvProfileEmail,
            binding.tvMenuPrepSubtitle, binding.tvMenuFavoritesSubtitle, binding.tvMenuExpenseSubtitle,
            binding.tvMenuExportSubtitle, binding.tvMenuSettingsSubtitle, binding.tvProfileEmptySubtitle
        ).forEach { it.setTextColor(color(R.color.color_text_secondary)) }
        binding.tvMenuFavoritesIcon.setTextColor(color(R.color.color_primary))
        binding.btnLogout.setTextColor(color(R.color.color_error_danger))
    }

    companion object {
        private const val STAT_UNKNOWN = "–"

        fun newInstance(): ProfileFragment = ProfileFragment()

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
