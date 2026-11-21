package vn.udn.ute.tripmate.ui.profile

import android.content.res.Configuration
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.FragmentTransaction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.repository.UserRepository
import vn.udn.ute.tripmate.databinding.FragmentProfileBinding
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.viewmodel.ProfileSummary
import vn.udn.ute.tripmate.viewmodel.ProfileViewModel

class ProfileFragment : Fragment() {

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: ProfileViewModel
    private var avatarLoadJob: Job? = null
    private var lastLoadedAvatarPath: String? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        val argUserId = arguments?.getLong(ARG_USER_ID, -1L) ?: -1L
        viewModel = ViewModelProvider(requireActivity(), ProfileViewModel.factory(requireContext()))[ProfileViewModel::class.java]
        viewModel.ensureActiveUser(argUserId)

        applyThemeColors()
        setupViews()
        observeState()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        avatarLoadJob?.cancel()
        avatarLoadJob = null
        lastLoadedAvatarPath = null
        _binding = null
    }

    private fun setupViews() {
        binding.btnHeaderSettings.setOnClickListener {
            openSettings()
        }

        binding.btnEditProfile.setOnClickListener {
            val activeUserId = viewModel.currentUserId.value
            if (activeUserId > 0L) {
                openEditProfile(activeUserId)
            } else {
                Toast.makeText(requireContext(), "Vui lòng chọn tài khoản trước khi chỉnh sửa", Toast.LENGTH_SHORT).show()
            }
        }

        binding.layoutMenuPrep.setOnClickListener {
            Toast.makeText(requireContext(), "Mở mục Chuẩn bị ở thanh điều hướng bên dưới", Toast.LENGTH_SHORT).show()
        }

        binding.layoutMenuFavorites.setOnClickListener {
            Toast.makeText(requireContext(), "Mở danh sách Địa điểm yêu thích sau khi tích hợp điều hướng chung", Toast.LENGTH_SHORT).show()
        }

        binding.layoutMenuExpense.setOnClickListener {
            Toast.makeText(requireContext(), "Quản lý dư nợ & VietQR nằm trong màn Chi tiêu chuyến đi", Toast.LENGTH_SHORT).show()
        }

        binding.layoutMenuExport.setOnClickListener {
            Toast.makeText(requireContext(), "Xuất báo cáo chuyến đi nằm trong phân hệ Báo cáo", Toast.LENGTH_SHORT).show()
        }

        binding.layoutMenuSettings.setOnClickListener {
            openSettings()
        }

        binding.btnLogout.setOnClickListener {
            showLogoutConfirmation()
        }
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.profileState.collect { state ->
                        renderState(state)
                    }
                }
                launch {
                    viewModel.toastMessage.collect { message ->
                        if (message != null) {
                            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                            viewModel.consumeToast()
                        }
                    }
                }
                launch {
                    viewModel.errorMessage.collect { message ->
                        if (message != null) {
                            Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                            viewModel.consumeError()
                        }
                    }
                }
            }
        }
    }

    private fun renderState(state: UiState<ProfileSummary>) {
        when (state) {
            is UiState.Loading -> {
                binding.layoutProfileEmpty.visibility = View.GONE
            }
            is UiState.Empty -> {
                binding.tvProfileName.text = "Khách TripMate"
                binding.tvProfileEmail.text = "Chưa đăng nhập"
                binding.tvProfileRoleBadge.text = "Chưa chọn tài khoản"
                binding.tvStatTripsCount.text = "0"
                binding.tvStatFavoritesCount.text = "0"
                binding.tvStatReviewsCount.text = "0"
                binding.tvMenuFavoritesSubtitle.text = "0 địa điểm đã lưu"
                binding.btnEditProfile.isEnabled = false
                binding.cardProfileMenu.visibility = View.VISIBLE
                binding.cardLogoutButton.visibility = View.GONE
                binding.layoutProfileEmpty.visibility = View.VISIBLE
                showInitials("TM")
            }
            is UiState.Error -> {
                binding.layoutProfileEmpty.visibility = View.VISIBLE
                binding.tvProfileEmptyTitle.text = "Không thể tải hồ sơ"
                binding.tvProfileEmptySubtitle.text = state.message
                binding.cardLogoutButton.visibility = View.GONE
            }
            is UiState.Success -> {
                val summary = state.data
                val user = summary.user
                binding.btnEditProfile.isEnabled = true
                binding.cardProfileMenu.visibility = View.VISIBLE
                binding.cardLogoutButton.visibility = View.VISIBLE
                binding.layoutProfileEmpty.visibility = View.GONE

                binding.tvProfileName.text = user.fullName
                binding.tvProfileEmail.text = user.email
                binding.tvProfileRoleBadge.text = "${summary.roleLabel} · ${summary.tripCount} chuyến đi"

                binding.tvStatTripsCount.text = summary.tripCount.toString()
                binding.tvStatFavoritesCount.text = summary.favoriteCount.toString()
                binding.tvStatReviewsCount.text = summary.reviewCount.toString()
                binding.tvMenuFavoritesSubtitle.text =
                    if (summary.favoriteCount > 0) {
                        "${summary.favoriteCount} địa điểm đã lưu"
                    } else {
                        "Chưa có địa điểm yêu thích"
                    }

                renderAvatar(user.avatarPath, user.fullName)
            }
        }
    }

    private fun renderAvatar(
        avatarPath: String?,
        fullName: String
    ) {
        val initials = UserRepository.extractInitials(fullName)
        if (avatarPath.isNullOrBlank()) {
            lastLoadedAvatarPath = null
            avatarLoadJob?.cancel()
            showInitials(initials)
            return
        }
        if (avatarPath == lastLoadedAvatarPath && binding.ivProfileAvatar.drawable != null) {
            return
        }
        lastLoadedAvatarPath = avatarPath
        showInitials(initials)
        val sizePx = (AVATAR_SIZE_DP * resources.displayMetrics.density).toInt().coerceAtLeast(120)
        avatarLoadJob?.cancel()
        avatarLoadJob =
            viewLifecycleOwner.lifecycleScope.launch {
                val bitmap = UserRepository.decodeSampledAvatar(avatarPath, sizePx, sizePx)
                val currentBinding = _binding ?: return@launch
                if (bitmap != null) {
                    currentBinding.ivProfileAvatar.setImageBitmap(bitmap)
                    currentBinding.ivProfileAvatar.visibility = View.VISIBLE
                    currentBinding.tvProfileInitials.visibility = View.GONE
                } else {
                    showInitials(initials)
                }
            }
    }

    private fun showInitials(initials: String) {
        binding.ivProfileAvatar.setImageDrawable(null)
        binding.ivProfileAvatar.visibility = View.GONE
        binding.tvProfileInitials.text = initials
        binding.tvProfileInitials.visibility = View.VISIBLE
    }

    private fun showLogoutConfirmation() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Đăng xuất tài khoản")
            .setMessage("Bạn có chắc muốn đăng xuất khỏi tài khoản hiện tại?")
            .setNegativeButton("Hủy", null)
            .setPositiveButton("Đăng xuất") { _, _ ->
                viewModel.logout()
            }
            .show()
    }

    private fun openEditProfile(userId: Long) {
        val containerId =
            (view?.parent as? ViewGroup)?.id?.takeIf { it != View.NO_ID } ?: android.R.id.content
        parentFragmentManager.commit {
            setReorderingAllowed(true)
            replace(containerId, EditProfileFragment.newInstance(userId))
            addToBackStack(null)
        }
    }

    private fun openSettings() {
        val containerId =
            (view?.parent as? ViewGroup)?.id?.takeIf { it != View.NO_ID } ?: android.R.id.content
        parentFragmentManager.commit {
            setReorderingAllowed(true)
            replace(containerId, SettingsFragment.newInstance(viewModel.currentUserId.value))
            addToBackStack(null)
        }
    }

    private fun applyThemeColors() {
        val isNight =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        if (!isNight) return

        val screenBg = 0xFF0F1419.toInt()
        val surfaceBg = 0xFF1A222C.toInt()
        val dividerColor = 0xFF2E3A4A.toInt()
        val primaryDark = 0xFF2DD4A8.toInt()
        val tint2Dark = 0xFF16352E.toInt()
        val textPrimary = 0xFFF8FAFC.toInt()
        val textSecondary = 0xFF94A3B8.toInt()
        val dangerDark = 0xFFFF6961.toInt()

        binding.layoutProfileRoot.setBackgroundColor(screenBg)
        binding.viewProfileHeaderBg.setBackgroundColor(0xFF122924.toInt())
        binding.cardProfileAvatar.setCardBackgroundColor(tint2Dark)
        binding.tvProfileInitials.setTextColor(primaryDark)

        val cards = listOf(binding.cardProfileStats, binding.cardProfileMenu, binding.cardLogoutButton)
        for (card in cards) {
            card.setCardBackgroundColor(surfaceBg)
            card.strokeColor = dividerColor
        }

        val iconCards =
            listOf(
                binding.cardMenuPrepIcon,
                binding.cardMenuFavoritesIcon,
                binding.cardMenuExpenseIcon,
                binding.cardMenuExportIcon,
                binding.cardMenuSettingsIcon
            )
        for (iconCard in iconCards) {
            iconCard.setCardBackgroundColor(tint2Dark)
        }

        val dividers =
            listOf(
                binding.viewStatDivider1,
                binding.viewStatDivider2,
                binding.viewMenuDivider1,
                binding.viewMenuDivider2,
                binding.viewMenuDivider3,
                binding.viewMenuDivider4
            )
        for (divider in dividers) {
            divider.setBackgroundColor(dividerColor)
        }

        binding.tvStatTripsCount.setTextColor(primaryDark)
        binding.tvStatFavoritesCount.setTextColor(textPrimary)
        binding.tvStatReviewsCount.setTextColor(textPrimary)
        binding.tvStatTripsLabel.setTextColor(textSecondary)
        binding.tvStatFavoritesLabel.setTextColor(textSecondary)
        binding.tvStatReviewsLabel.setTextColor(textSecondary)

        val titles =
            listOf(
                binding.tvMenuPrepTitle,
                binding.tvMenuFavoritesTitle,
                binding.tvMenuExpenseTitle,
                binding.tvMenuExportTitle,
                binding.tvMenuSettingsTitle,
                binding.tvProfileEmptyTitle
            )
        for (tv in titles) {
            tv.setTextColor(textPrimary)
        }

        val subtitles =
            listOf(
                binding.tvMenuPrepSubtitle,
                binding.tvMenuFavoritesSubtitle,
                binding.tvMenuExpenseSubtitle,
                binding.tvMenuExportSubtitle,
                binding.tvMenuSettingsSubtitle,
                binding.tvProfileEmptySubtitle
            )
        for (tv in subtitles) {
            tv.setTextColor(textSecondary)
        }

        binding.tvMenuFavoritesIcon.setTextColor(primaryDark)
        binding.btnLogout.setTextColor(dangerDark)
    }

    private inline fun FragmentManager.commit(body: FragmentTransaction.() -> Unit) {
        val transaction = beginTransaction()
        transaction.body()
        transaction.commit()
    }

    companion object {
        private const val ARG_USER_ID = "arg_user_id"
        private const val AVATAR_SIZE_DP = 60

        fun newInstance(userId: Long = -1L): ProfileFragment =
            ProfileFragment().apply {
                arguments =
                    Bundle().apply {
                        putLong(ARG_USER_ID, userId)
                    }
            }
    }
}
