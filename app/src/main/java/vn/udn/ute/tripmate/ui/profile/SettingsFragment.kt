package vn.udn.ute.tripmate.ui.profile

import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.materialswitch.MaterialSwitch
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.databinding.FragmentSettingsBinding
import vn.udn.ute.tripmate.ui.adapter.DemoAccountAdapter
import vn.udn.ute.tripmate.viewmodel.ProfileViewModel

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: ProfileViewModel
    private lateinit var demoAccountAdapter: DemoAccountAdapter

    private var isUpdatingFromState = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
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
        binding.rvDemoAccounts.adapter = null
        _binding = null
    }

    private fun setupViews() {
        styleSwitch(binding.swPushNotifications)
        styleSwitch(binding.swDarkMode)

        demoAccountAdapter =
            DemoAccountAdapter(
                onSelectAccount = { account ->
                    viewModel.switchDemoAccount(account)
                }
            )
        binding.rvDemoAccounts.layoutManager = LinearLayoutManager(requireContext())
        binding.rvDemoAccounts.adapter = demoAccountAdapter

        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.swPushNotifications.setOnCheckedChangeListener { _, isChecked ->
            if (!isUpdatingFromState) {
                viewModel.setPushNotificationEnabled(isChecked)
            }
        }

        binding.swDarkMode.setOnCheckedChangeListener { _, isChecked ->
            if (!isUpdatingFromState) {
                viewModel.setDarkMode(isChecked)
                val targetMode =
                    if (isChecked) {
                        AppCompatDelegate.MODE_NIGHT_YES
                    } else {
                        AppCompatDelegate.MODE_NIGHT_NO
                    }
                if (AppCompatDelegate.getDefaultNightMode() != targetMode) {
                    AppCompatDelegate.setDefaultNightMode(targetMode)
                }
            }
        }

        binding.btnQuickSwitchDemo.setOnClickListener {
            viewModel.switchToNextDemoAccount()
        }

        binding.tvAppVersion.text = APP_VERSION_LABEL
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.isDarkMode.collect { enabled ->
                        isUpdatingFromState = true
                        try {
                            if (binding.swDarkMode.isChecked != enabled) {
                                binding.swDarkMode.isChecked = enabled
                            }
                        } finally {
                            isUpdatingFromState = false
                        }
                    }
                }
                launch {
                    viewModel.isPushNotificationEnabled.collect { enabled ->
                        isUpdatingFromState = true
                        try {
                            if (binding.swPushNotifications.isChecked != enabled) {
                                binding.swPushNotifications.isChecked = enabled
                            }
                        } finally {
                            isUpdatingFromState = false
                        }
                    }
                }
                launch {
                    viewModel.demoAccounts.collect { accounts ->
                        val isEmpty = accounts.isEmpty()
                        binding.rvDemoAccounts.visibility = if (isEmpty) View.GONE else View.VISIBLE
                        binding.tvEmptyDemoAccounts.visibility = if (isEmpty) View.VISIBLE else View.GONE
                        demoAccountAdapter.submitList(accounts)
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

    private fun styleSwitch(switchView: MaterialSwitch) {
        val isNight = isNightMode()
        val checked = intArrayOf(android.R.attr.state_checked)
        val unchecked = intArrayOf()
        switchView.trackTintList =
            ColorStateList(
                arrayOf(checked, unchecked),
                intArrayOf(
                    if (isNight) COLOR_PRIMARY_DARK else COLOR_PRIMARY_LIGHT,
                    if (isNight) COLOR_DIVIDER_DARK else 0xFFD1D5DB.toInt()
                )
            )
        switchView.thumbTintList =
            ColorStateList(
                arrayOf(checked, unchecked),
                intArrayOf(
                    0xFFFFFFFF.toInt(),
                    if (isNight) COLOR_TEXT_SECONDARY_DARK else COLOR_TEXT_SECONDARY_LIGHT
                )
            )
    }

    private fun applyThemeColors() {
        if (!isNightMode()) return

        binding.layoutSettingsRoot.setBackgroundColor(COLOR_SCREEN_DARK)
        binding.btnBack.backgroundTintList = ColorStateList.valueOf(COLOR_SURFACE_DARK)
        binding.btnBack.strokeColor = ColorStateList.valueOf(COLOR_DIVIDER_DARK)
        binding.btnBack.setTextColor(COLOR_TEXT_PRIMARY_DARK)
        binding.tvSettingsTitle.setTextColor(COLOR_TEXT_PRIMARY_DARK)

        binding.cardSettingsOptions.setCardBackgroundColor(COLOR_SURFACE_DARK)
        binding.cardSettingsOptions.strokeColor = COLOR_DIVIDER_DARK

        binding.tvPushNotificationLabel.setTextColor(COLOR_TEXT_PRIMARY_DARK)
        binding.tvDarkModeLabel.setTextColor(COLOR_TEXT_PRIMARY_DARK)
        binding.tvLanguageLabel.setTextColor(COLOR_TEXT_PRIMARY_DARK)
        binding.tvCurrencyLabel.setTextColor(COLOR_TEXT_PRIMARY_DARK)
        binding.tvLanguageValue.setTextColor(COLOR_TEXT_SECONDARY_DARK)
        binding.tvCurrencyValue.setTextColor(COLOR_PRIMARY_DARK)

        binding.viewSettingsDivider1.setBackgroundColor(COLOR_DIVIDER_DARK)
        binding.viewSettingsDivider2.setBackgroundColor(COLOR_DIVIDER_DARK)
        binding.viewSettingsDivider3.setBackgroundColor(COLOR_DIVIDER_DARK)

        binding.tvDemoSectionTitle.setTextColor(COLOR_TEXT_PRIMARY_DARK)
        binding.btnQuickSwitchDemo.backgroundTintList = ColorStateList.valueOf(COLOR_TINT2_DARK)
        binding.btnQuickSwitchDemo.setTextColor(COLOR_PRIMARY_DARK)
        binding.tvEmptyDemoAccounts.setTextColor(COLOR_TEXT_SECONDARY_DARK)
        binding.tvAppVersion.setTextColor(COLOR_TEXT_SECONDARY_DARK)
    }

    private fun isNightMode(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    companion object {
        private const val ARG_USER_ID = "arg_user_id"
        private const val APP_VERSION_LABEL = "TripMate Android · Phiên bản 1.0.0"

        private const val COLOR_PRIMARY_LIGHT = 0xFF0F7A63.toInt()
        private const val COLOR_PRIMARY_DARK = 0xFF2DD4A8.toInt()
        private const val COLOR_TINT2_DARK = 0xFF16352E.toInt()
        private const val COLOR_SCREEN_DARK = 0xFF0F1419.toInt()
        private const val COLOR_SURFACE_DARK = 0xFF1A222C.toInt()
        private const val COLOR_DIVIDER_DARK = 0xFF2E3A4A.toInt()
        private const val COLOR_TEXT_PRIMARY_DARK = 0xFFF8FAFC.toInt()
        private const val COLOR_TEXT_SECONDARY_LIGHT = 0xFF6B7280.toInt()
        private const val COLOR_TEXT_SECONDARY_DARK = 0xFF94A3B8.toInt()

        fun newInstance(userId: Long = -1L): SettingsFragment =
            SettingsFragment().apply {
                arguments =
                    Bundle().apply {
                        putLong(ARG_USER_ID, userId)
                    }
            }
    }
}
