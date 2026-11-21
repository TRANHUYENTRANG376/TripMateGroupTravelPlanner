package vn.udn.ute.tripmate.ui.profile

import android.content.ActivityNotFoundException
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.data.repository.UserRepository
import vn.udn.ute.tripmate.databinding.FragmentEditProfileBinding
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.viewmodel.ProfileViewModel

class EditProfileFragment : Fragment() {

    private var _binding: FragmentEditProfileBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: ProfileViewModel

    private var pendingAvatarPath: String? = null
    private var hasPopulatedForm = false
    private var avatarLoadJob: Job? = null

    private val pickVisualMediaLauncher =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) {
                handlePickedImageUri(uri)
            }
        }

    private val getContentLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                handlePickedImageUri(uri)
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEditProfileBinding.inflate(inflater, container, false)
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

        if (savedInstanceState != null) {
            pendingAvatarPath = savedInstanceState.getString(STATE_AVATAR_PATH)
            hasPopulatedForm = savedInstanceState.getBoolean(STATE_POPULATED, false)
        }

        applyThemeColors()
        setupViews()
        observeState()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_AVATAR_PATH, pendingAvatarPath)
        outState.putBoolean(STATE_POPULATED, hasPopulatedForm)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        avatarLoadJob?.cancel()
        avatarLoadJob = null
        _binding = null
    }

    private fun setupViews() {
        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.cardEditAvatar.setOnClickListener {
            launchAvatarPicker()
        }

        binding.btnChangeAvatar.setOnClickListener {
            launchAvatarPicker()
        }

        binding.edtFullName.doAfterTextChanged {
            binding.tilFullName.error = null
        }

        binding.edtPhoneNumber.doAfterTextChanged {
            binding.tilPhoneNumber.error = null
        }

        binding.btnSaveProfile.setOnClickListener {
            validateAndSave()
        }
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.profileState.collect { state ->
                        if (state is UiState.Success) {
                            val user = state.data.user
                            if (!hasPopulatedForm) {
                                hasPopulatedForm = true
                                binding.edtFullName.setText(user.fullName)
                                binding.edtEmail.setText(user.email)
                                binding.edtPhoneNumber.setText(user.phoneNumber.orEmpty())
                                pendingAvatarPath = user.avatarPath
                            } else if (binding.edtEmail.text.isNullOrBlank()) {
                                binding.edtEmail.setText(user.email)
                            }
                            renderAvatarPreview(pendingAvatarPath ?: user.avatarPath, user.fullName)
                        }
                    }
                }
                launch {
                    viewModel.isSaving.collect { saving ->
                        binding.btnSaveProfile.isEnabled = !saving
                        binding.btnSaveProfile.text =
                            if (saving) "Đang lưu..." else "Lưu thông tin"
                    }
                }
                launch {
                    viewModel.saveSuccess.collect { success ->
                        if (success) {
                            viewModel.consumeSaveSuccess()
                            parentFragmentManager.popBackStack()
                        }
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

    private fun launchAvatarPicker() {
        try {
            if (ActivityResultContracts.PickVisualMedia.isPhotoPickerAvailable(requireContext())) {
                pickVisualMediaLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            } else {
                getContentLauncher.launch("image/*")
            }
        } catch (_: ActivityNotFoundException) {
            try {
                getContentLauncher.launch("image/*")
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(requireContext(), "Không tìm thấy ứng dụng chọn ảnh", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun handlePickedImageUri(uri: Uri) {
        viewModel.copyAvatarToInternalStorage(uri) { savedInternalPath ->
            pendingAvatarPath = savedInternalPath
            val currentName = binding.edtFullName.text?.toString().orEmpty()
            renderAvatarPreview(savedInternalPath, currentName)
            Toast.makeText(requireContext(), "Đã chọn ảnh đại diện mới", Toast.LENGTH_SHORT).show()
        }
    }

    private fun validateAndSave() {
        val rawName = binding.edtFullName.text?.toString().orEmpty()
        val cleanName = rawName.trim().replace(Regex("\\s+"), " ")
        if (cleanName.isEmpty()) {
            binding.tilFullName.error = "Vui lòng nhập họ và tên"
            return
        }
        if (cleanName.length < MIN_NAME_LENGTH) {
            binding.tilFullName.error = "Họ và tên cần có ít nhất $MIN_NAME_LENGTH ký tự"
            return
        }

        val rawPhone = binding.edtPhoneNumber.text?.toString().orEmpty()
        val normalizedPhone = UserRepository.normalizePhoneNumber(rawPhone)
        if (!UserRepository.isValidPhoneNumber(normalizedPhone)) {
            binding.tilPhoneNumber.error = "Số điện thoại phải gồm 9–11 chữ số (bắt đầu bằng 0 hoặc +84)"
            return
        }

        viewModel.updateProfile(
            fullName = cleanName,
            phoneNumber = normalizedPhone.orEmpty(),
            avatarPath = pendingAvatarPath
        )
    }

    private fun renderAvatarPreview(
        avatarPath: String?,
        fullName: String
    ) {
        val initials = UserRepository.extractInitials(fullName)
        if (avatarPath.isNullOrBlank()) {
            avatarLoadJob?.cancel()
            showInitials(initials)
            return
        }
        val sizePx = (AVATAR_SIZE_DP * resources.displayMetrics.density).toInt().coerceAtLeast(160)
        avatarLoadJob?.cancel()
        avatarLoadJob =
            viewLifecycleOwner.lifecycleScope.launch {
                val bitmap = UserRepository.decodeSampledAvatar(avatarPath, sizePx, sizePx)
                val currentBinding = _binding ?: return@launch
                if (bitmap != null) {
                    currentBinding.ivEditAvatar.setImageBitmap(bitmap)
                    currentBinding.ivEditAvatar.visibility = View.VISIBLE
                    currentBinding.tvEditInitials.visibility = View.GONE
                } else {
                    showInitials(initials)
                }
            }
    }

    private fun showInitials(initials: String) {
        binding.ivEditAvatar.setImageDrawable(null)
        binding.ivEditAvatar.visibility = View.GONE
        binding.tvEditInitials.text = initials
        binding.tvEditInitials.visibility = View.VISIBLE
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

        binding.layoutEditProfileRoot.setBackgroundColor(screenBg)
        binding.btnBack.backgroundTintList = ColorStateList.valueOf(surfaceBg)
        binding.btnBack.strokeColor = ColorStateList.valueOf(dividerColor)
        binding.btnBack.setTextColor(textPrimary)
        binding.tvEditProfileTitle.setTextColor(textPrimary)

        binding.cardEditAvatar.setCardBackgroundColor(tint2Dark)
        binding.cardEditAvatar.strokeColor = dividerColor
        binding.tvEditInitials.setTextColor(primaryDark)
        binding.btnChangeAvatar.setTextColor(primaryDark)

        binding.cardEditProfileForm.setCardBackgroundColor(surfaceBg)
        binding.cardEditProfileForm.strokeColor = dividerColor

        binding.tilFullName.boxBackgroundColor = screenBg
        binding.tilEmail.boxBackgroundColor = screenBg
        binding.tilPhoneNumber.boxBackgroundColor = screenBg
        binding.edtFullName.setTextColor(textPrimary)
        binding.edtEmail.setTextColor(textSecondary)
        binding.edtPhoneNumber.setTextColor(textPrimary)

        binding.viewEditBottomDivider.setBackgroundColor(dividerColor)
        binding.btnSaveProfile.backgroundTintList = ColorStateList.valueOf(primaryDark)
        binding.btnSaveProfile.setTextColor(screenBg)
    }

    companion object {
        private const val ARG_USER_ID = "arg_user_id"
        private const val STATE_AVATAR_PATH = "state_avatar_path"
        private const val STATE_POPULATED = "state_populated"
        private const val MIN_NAME_LENGTH = 2
        private const val AVATAR_SIZE_DP = 84

        fun newInstance(userId: Long = -1L): EditProfileFragment =
            EditProfileFragment().apply {
                arguments =
                    Bundle().apply {
                        putLong(ARG_USER_ID, userId)
                    }
            }
    }
}
