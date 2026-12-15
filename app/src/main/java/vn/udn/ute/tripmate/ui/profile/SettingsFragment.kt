package vn.udn.ute.tripmate.ui.profile

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationManagerCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.BuildConfig
import vn.udn.ute.tripmate.MainActivity
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentSettingsBinding
import vn.udn.ute.tripmate.ui.adapter.applyBrandTint
import vn.udn.ute.tripmate.utils.hasPermission
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.ProfileViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

/**
 * Cài đặt (K-06, frame 35): Dark Mode thật (AppCompatDelegate + PREF_DARK_MODE), thông báo đẩy theo quyền hệ thống,
 * nhãn phiên bản và Đăng xuất. Không còn mục đổi nhanh tài khoản Demo.
 */
class SettingsFragment : Fragment() {
    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: ProfileViewModel by viewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private var isUpdatingFromState = false

    /** Android 13+: bật thông báo = xin POST_NOTIFICATIONS; bị từ chối hẳn thì mở cài đặt thông báo của app. */
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) openNotificationSettings()
            refreshNotificationSwitch()
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding.swPushNotifications.applyBrandTint()
        binding.swDarkMode.applyBrandTint()
        binding.tvAppVersion.text = getString(R.string.settings_version_label, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
        binding.header.tvHeaderTitle.setText(R.string.settings_cai_dat)
        binding.header.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.btnLogout.setOnClickListener { confirmSignOut(session) }

        binding.swDarkMode.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingFromState) return@setOnCheckedChangeListener
            viewModel.setDarkMode(isChecked)
            val mode = if (isChecked) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
            if (AppCompatDelegate.getDefaultNightMode() != mode) AppCompatDelegate.setDefaultNightMode(mode)
        }
        binding.swPushNotifications.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingFromState) return@setOnCheckedChangeListener
            val needsRuntime =
                isChecked &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !requireContext().hasPermission(Manifest.permission.POST_NOTIFICATIONS)
            if (needsRuntime) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else openNotificationSettings()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.isDarkMode.collect { enabled -> setCheckedSilently(enabled, isDarkSwitch = true) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshNotificationSwitch()
    }

    private fun refreshNotificationSwitch() {
        if (_binding == null) return
        setCheckedSilently(NotificationManagerCompat.from(requireContext()).areNotificationsEnabled(), isDarkSwitch = false)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun setCheckedSilently(
        checked: Boolean,
        isDarkSwitch: Boolean,
    ) {
        val switch = if (isDarkSwitch) binding.swDarkMode else binding.swPushNotifications
        isUpdatingFromState = true
        try {
            if (switch.isChecked != checked) switch.isChecked = checked
        } finally {
            isUpdatingFromState = false
        }
    }

    /** Bật/tắt thông báo là quyền hệ thống: mở màn thông báo của TripMate thay vì giả lập bằng một cờ trong app. */
    private fun openNotificationSettings() {
        val intent =
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().packageName)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            binding.root.showSnackbar("Không mở được cài đặt thông báo trên thiết bị này")
            setCheckedSilently(NotificationManagerCompat.from(requireContext()).areNotificationsEnabled(), isDarkSwitch = false)
        }
    }

    companion object {
        fun newInstance(): SettingsFragment = SettingsFragment()
    }
}

/**
 * Đăng xuất dùng chung cho Hồ sơ và Cài đặt: SessionViewModel bỏ chuyến đang chọn, hủy báo thức của tài khoản,
 * AuthRepository gỡ token FCM và signOut (Core terminate + clearPersistence), rồi về WelcomeFragment, xóa back stack.
 */
internal fun Fragment.confirmSignOut(session: SessionViewModel) {
    MaterialAlertDialogBuilder(requireContext())
        .setTitle("Đăng xuất tài khoản")
        .setMessage("Báo thức của tài khoản này trên máy sẽ bị hủy. Bạn có chắc muốn đăng xuất?")
        .setCancelable(false)
        .setNegativeButton("Hủy", null)
        .setPositiveButton("Đăng xuất") { _, _ ->
            val activity = activity as? MainActivity
            session.signOut { activity?.takeUnless { it.isFinishing }?.showAuthStart() }
        }.show()
}
