package vn.udn.ute.tripmate.ui.profile

import android.Manifest
import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.core.os.BundleCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import coil.load
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.databinding.FragmentEditProfileBinding
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.model.UserProfile
import vn.udn.ute.tripmate.utils.hasPermission
import vn.udn.ute.tripmate.utils.FormValidator
import vn.udn.ute.tripmate.utils.applySystemInsetsPadding
import vn.udn.ute.tripmate.viewmodel.ProfileViewModel

/**
 * Sửa hồ sơ (K-06, frame 34): tên, SĐT (chuẩn hóa + FormValidator của Core), ảnh đại diện (PickVisualMedia,
 * dự phòng GetContent). Ảnh tải lên Storage trước rồi mới lưu avatarUrl; Storage không dùng được (gói Spark,
 * mất mạng) thì ProfileViewModel chỉ báo "Chưa tải được ảnh" và vẫn lưu tên/SĐT.
 */
class EditProfileFragment : Fragment() {
    private var _binding: FragmentEditProfileBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: ProfileViewModel by viewModels { factory }

    private var currentUser: UserProfile? = null
    private var pendingAvatar: Uri? = null
    private var hasPopulatedForm = false

    private val pickVisualMedia =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(::onAvatarPicked) }
    private val getContent =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let(::onAvatarPicked) }
    private var cameraTarget: Uri? = null
    private val takePicture =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
            val target = cameraTarget
            if (ok && target != null) onAvatarPicked(target)
        }
    private val cameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                launchCamera()
            } else {
                Toast.makeText(requireContext(), R.string.avatar_camera_denied, Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentEditProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        if (savedInstanceState != null) {
            cameraTarget = BundleCompat.getParcelable(savedInstanceState, STATE_CAMERA_URI, Uri::class.java)
            pendingAvatar = BundleCompat.getParcelable(savedInstanceState, STATE_AVATAR_URI, Uri::class.java)
            hasPopulatedForm = savedInstanceState.getBoolean(STATE_POPULATED, false)
        }
        binding.layoutEditProfileRoot.applySystemInsetsPadding(bottom = true, includeIme = true)
        binding.edtEmail.isEnabled = false

        binding.header.tvHeaderTitle.setText(R.string.edit_profile_chinh_sua_ho_so)
        binding.header.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        // CHẾ ĐỘ SPARK: ảnh đại diện lưu Firestore avatars/{uid} (base64 đã nén), nên nút đổi ảnh luôn hiện.
        binding.btnChangeAvatar.isVisible = true
        binding.cardEditAvatar.setOnClickListener { chooseAvatarSource() }
        binding.btnChangeAvatar.setOnClickListener { chooseAvatarSource() }
        binding.edtFullName.doAfterTextChanged { binding.tilFullName.error = null }
        binding.edtPhoneNumber.doAfterTextChanged { binding.tilPhoneNumber.error = null }
        binding.btnSaveProfile.setOnClickListener { validateAndSave() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.profile.collect(::renderProfile) }
                launch {
                    viewModel.isSaving.collect { saving ->
                        binding.btnSaveProfile.isEnabled = !saving
                        binding.btnSaveProfile.text =
                            getString(if (saving) R.string.edit_profile_saving else R.string.edit_profile_luu_thong_tin)
                    }
                }
                launch { viewModel.saved.collect { requireActivity().onBackPressedDispatcher.onBackPressed() } }
                launch {
                    viewModel.events.collect { event ->
                        val text =
                            when (event) {
                                is UiEvent.Message -> event.text
                                is UiEvent.WriteFailed -> event.text
                            }
                        Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putParcelable(STATE_AVATAR_URI, pendingAvatar)
        outState.putParcelable(STATE_CAMERA_URI, cameraTarget)
        outState.putBoolean(STATE_POPULATED, hasPopulatedForm)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun renderProfile(state: UiState<UserProfile>) {
        val user = (state as? UiState.Success)?.data ?: return
        currentUser = user
        if (!hasPopulatedForm) {
            hasPopulatedForm = true
            binding.edtFullName.setText(user.fullName)
            binding.edtPhoneNumber.setText(user.phoneNumber.orEmpty())
        }
        binding.edtEmail.setText(user.email)
        renderAvatarPreview(pendingAvatar?.toString() ?: user.avatarUrl.orEmpty(), user.fullName)
    }

    private fun chooseAvatarSource() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.avatar_choose_title)
            .setItems(arrayOf(getString(R.string.avatar_from_library), getString(R.string.avatar_from_camera))) { _, which ->
                if (which == 0) launchAvatarPicker() else requestCamera()
            }.show()
    }

    private fun requestCamera() {
        if (requireContext().hasPermission(Manifest.permission.CAMERA)) {
            launchCamera()
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    /** Ảnh chụp ghi vào cache/shared (FileProvider), sau đó đi chung đường nén như ảnh chọn từ thư viện. */
    private fun launchCamera() {
        val dir = requireContext().cacheDir.resolve(SHARED_DIR).apply { mkdirs() }
        dir.listFiles { f -> f.name.startsWith(CAMERA_PREFIX) }?.forEach { it.delete() }
        val file = dir.resolve("$CAMERA_PREFIX${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.fileprovider", file)
        cameraTarget = uri
        try {
            takePicture.launch(uri)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), R.string.avatar_no_camera_app, Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchAvatarPicker() {
        try {
            if (ActivityResultContracts.PickVisualMedia.isPhotoPickerAvailable(requireContext())) {
                pickVisualMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            } else {
                getContent.launch(IMAGE_MIME)
            }
        } catch (_: ActivityNotFoundException) {
            try {
                getContent.launch(IMAGE_MIME)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(requireContext(), "Không tìm thấy ứng dụng chọn ảnh", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun onAvatarPicked(uri: Uri) {
        pendingAvatar = uri
        renderAvatarPreview(
            uri.toString(),
            binding.edtFullName.text
                ?.toString()
                .orEmpty(),
        )
    }

    private fun validateAndSave() {
        val user = currentUser ?: return
        val cleanName =
            binding.edtFullName.text
                ?.toString()
                .orEmpty()
                .trim()
                .replace(WHITESPACE, " ")
        if (cleanName.length < MIN_NAME_LENGTH) {
            binding.tilFullName.error =
                if (cleanName.isEmpty()) "Vui lòng nhập họ và tên" else "Họ và tên cần ít nhất $MIN_NAME_LENGTH ký tự"
            return
        }
        val rawPhone =
            binding.edtPhoneNumber.text
                ?.toString()
                .orEmpty()
        val phone = FormValidator.normalizePhone(rawPhone).trim()
        if (phone.isNotEmpty() && !FormValidator.validatePhone(phone)) {
            binding.tilPhoneNumber.error = "Số điện thoại gồm 10 số, bắt đầu bằng 03, 05, 07, 08 hoặc 09"
            return
        }
        viewModel.saveProfile(
            current = user,
            fullName = cleanName,
            phoneRaw = phone.ifEmpty { null },
            newAvatar = pendingAvatar,
        )
    }

    private fun renderAvatarPreview(
        source: String,
        fullName: String,
    ) {
        binding.tvEditInitials.text = ProfileFragment.initialsOf(fullName)
        binding.ivEditAvatar.contentDescription = "Ảnh đại diện"
        if (source.isBlank()) {
            binding.ivEditAvatar.isVisible = false
            binding.tvEditInitials.isVisible = true
            return
        }
        binding.ivEditAvatar.load(source) {
            crossfade(true)
            listener(
                onSuccess = { _, _ ->
                    _binding?.ivEditAvatar?.isVisible = true
                    _binding?.tvEditInitials?.isVisible = false
                },
                onError = { _, _ ->
                    _binding?.ivEditAvatar?.isVisible = false
                    _binding?.tvEditInitials?.isVisible = true
                },
            )
        }
    }

    companion object {
        private const val STATE_AVATAR_URI = "state_avatar_uri"
        private const val STATE_POPULATED = "state_populated"
        private const val STATE_CAMERA_URI = "state_camera_uri"
        private const val SHARED_DIR = "shared"
        private const val CAMERA_PREFIX = "avatar_camera_"
        private const val MIN_NAME_LENGTH = 2
        private const val IMAGE_MIME = "image/*"
        private val WHITESPACE = Regex("\\s+")

        fun newInstance(): EditProfileFragment = EditProfileFragment()
    }
}
