package vn.udn.ute.tripmate.ui.profile

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.MainActivity
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentSettingsBinding
import vn.udn.ute.tripmate.ui.adapter.applyBrandTint
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.ProfileViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: ProfileViewModel by viewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private var isUpdatingFromState = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        applyThemeColors()
        binding.swPushNotifications.applyBrandTint()
        binding.swDarkMode.applyBrandTint()
        binding.tvAppVersion.text = ProfileViewModel.VERSION_LABEL
        binding.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.btnLogout.setOnClickListener { confirmSignOut(session) }

        binding.swDarkMode.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingFromState) return@setOnCheckedChangeListener
            viewModel.setDarkMode(isChecked)
            val mode = if (isChecked) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
            if (AppCompatDelegate.getDefaultNightMode() != mode) AppCompatDelegate.setDefaultNightMode(mode)
        }
        binding.swPushNotifications.setOnCheckedChangeListener { _, _ ->
            if (!isUpdatingFromState) openNotificationSettings()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.isDarkMode.collect { enabled -> setCheckedSilently(enabled, isDarkSwitch = true) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        setCheckedSilently(NotificationManagerCompat.from(requireContext()).areNotificationsEnabled(), isDarkSwitch = false)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun setCheckedSilently(checked: Boolean, isDarkSwitch: Boolean) {
        val switch = if (isDarkSwitch) binding.swDarkMode else binding.swPushNotifications
        isUpdatingFromState = true
        try {
            if (switch.isChecked != checked) switch.isChecked = checked
        } finally {
            isUpdatingFromState = false
        }
    }

    private fun openNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().packageName)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            binding.root.showSnackbar("Không mở được cài đặt thông báo trên thiết bị này")
            setCheckedSilently(NotificationManagerCompat.from(requireContext()).areNotificationsEnabled(), isDarkSwitch = false)
        }
    }

    private fun applyThemeColors() {
        val context = requireContext()
        fun color(id: Int) = ContextCompat.getColor(context, id)
        binding.layoutSettingsRoot.setBackgroundColor(color(R.color.color_bg_screen))
        binding.btnBack.backgroundTintList = ColorStateList.valueOf(color(R.color.color_bg_surface))
        binding.btnBack.strokeColor = ColorStateList.valueOf(color(R.color.color_divider))
        binding.btnBack.setTextColor(color(R.color.color_text_primary))
        binding.cardSettingsOptions.setCardBackgroundColor(color(R.color.color_bg_surface))
        binding.cardSettingsOptions.strokeColor = color(R.color.color_divider)
        listOf(
            binding.tvSettingsTitle, binding.tvPushNotificationLabel, binding.tvDarkModeLabel,
            binding.tvLanguageLabel, binding.tvCurrencyLabel
        ).forEach { it.setTextColor(color(R.color.color_text_primary)) }
        binding.tvLanguageValue.setTextColor(color(R.color.color_text_secondary))
        binding.tvCurrencyValue.setTextColor(color(R.color.color_primary))
        binding.tvAppVersion.setTextColor(color(R.color.color_text_secondary))
        listOf(binding.viewSettingsDivider1, binding.viewSettingsDivider2, binding.viewSettingsDivider3)
            .forEach { it.setBackgroundColor(color(R.color.color_divider)) }
        binding.btnLogout.backgroundTintList = ColorStateList.valueOf(color(R.color.color_bg_surface))
    }

    companion object {
        fun newInstance(): SettingsFragment = SettingsFragment()
    }
}

internal fun Fragment.confirmSignOut(session: SessionViewModel) {
    MaterialAlertDialogBuilder(requireContext())
        .setTitle("Đăng xuất tài khoản")
        .setMessage("Báo thức của tài khoản này trên máy sẽ bị hủy. Bạn có chắc muốn đăng xuất?")
        .setCancelable(false)
        .setNegativeButton("Hủy", null)
        .setPositiveButton("Đăng xuất") { _, _ ->
            val activity = activity as? MainActivity
            session.signOut { activity?.takeUnless { it.isFinishing }?.showAuthStart() }
        }
        .show()
}
