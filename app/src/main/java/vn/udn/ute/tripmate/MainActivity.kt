package vn.udn.ute.tripmate

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.commit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import vn.udn.ute.tripmate.data.remote.firestore.UiEvent
import vn.udn.ute.tripmate.data.remote.firestore.WriteEvents
import vn.udn.ute.tripmate.databinding.ActivityMainBinding
import vn.udn.ute.tripmate.ui.TopLevelDestination
import vn.udn.ute.tripmate.ui.auth.WelcomeFragment
import vn.udn.ute.tripmate.ui.map.MapRouteFragment
import vn.udn.ute.tripmate.ui.member.JoinCodeFragment
import vn.udn.ute.tripmate.ui.member.QrCodes
import vn.udn.ute.tripmate.ui.prep.MyPrepFragment
import vn.udn.ute.tripmate.ui.profile.ProfileFragment
import vn.udn.ute.tripmate.ui.trip.HomeFragment
import vn.udn.ute.tripmate.ui.trip.TripHubFragment
import vn.udn.ute.tripmate.utils.EdgeBandsDrawable
import vn.udn.ute.tripmate.utils.edgeColor
import vn.udn.ute.tripmate.utils.networkOnlineFlow
import vn.udn.ute.tripmate.utils.showSnackbar
import vn.udn.ute.tripmate.viewmodel.NoticeViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

class MainActivity : androidx.appcompat.app.AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val sessionViewModel: SessionViewModel by viewModels {
        (application as TripMateApplication).viewModelFactory
    }

    private val noticeViewModel: NoticeViewModel by viewModels {
        (application as TripMateApplication).viewModelFactory
    }

    /** Giới hạn 600dp cho form và danh sách (DAC_TA_V7 layout sw600dp); riêng Bản đồ cần full màn hình. */
    private val contentMaxWidthPx by lazy { resources.getDimensionPixelSize(R.dimen.content_max_width) }

    private val lifecycleCallbacks =
        object : FragmentManager.FragmentLifecycleCallbacks() {
            override fun onFragmentResumed(
                fm: FragmentManager,
                f: Fragment,
            ) {
                if (f is DialogFragment) return
                applyContentMaxWidth(f is MapRouteFragment)
                val tab = f as? TopLevelDestination
                val show = tab != null
                val visibility = if (show) View.VISIBLE else View.GONE
                binding.bottomNavigation.visibility = visibility
                binding.viewBottomNavDivider.visibility = visibility
                // isChecked không kích hoạt listener, tránh vòng lặp chuyển tab.
                tab?.let {
                    binding.bottomNavigation.menu
                        .findItem(it.navId)
                        ?.isChecked = true
                }
                f.view?.let { v -> v.post { paintEdgeBands(v, show) } }
            }
        }

    private lateinit var edgeBands: EdgeBandsDrawable
    private var topInset = 0
    private var bottomInset = 0

    /** Tô dải thanh trạng thái / thanh điều hướng cùng màu mép màn đang xem để header tràn viền như Figma. */
    private fun paintEdgeBands(
        screen: View,
        navVisible: Boolean,
    ) {
        val top = screen.edgeColor(top = true) ?: getColor(R.color.color_bg_screen)
        val bottom =
            if (navVisible) getColor(R.color.color_bg_surface) else screen.edgeColor(top = false) ?: getColor(R.color.color_bg_screen)
        edgeBands.update(middle = getColor(R.color.color_bg_screen), top = top, bottom = bottom, topInset = topInset, bottomInset = bottomInset)
        androidx.core.view.WindowCompat.getInsetsController(window, binding.main).apply {
            isAppearanceLightStatusBars = androidx.core.graphics.ColorUtils.calculateLuminance(top) > 0.5
            isAppearanceLightNavigationBars = androidx.core.graphics.ColorUtils.calculateLuminance(bottom) > 0.5
        }
    }

    /** 0 = không giới hạn (ConstraintLayout.LayoutParams.matchConstraintMaxWidth). */
    private fun applyContentMaxWidth(fullWidth: Boolean) {
        val container = binding.mainFragmentContainer
        val lp = container.layoutParams as ConstraintLayout.LayoutParams
        val wanted = if (fullWidth) 0 else contentMaxWidthPx
        if (lp.matchConstraintMaxWidth != wanted) {
            lp.matchConstraintMaxWidth = wanted
            container.layoutParams = lp
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        edgeBands = EdgeBandsDrawable(getColor(R.color.color_bg_screen))
        binding.main.background = edgeBands
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { view, insets ->
            val bars =
                insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
                )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            topInset = bars.top
            bottomInset = bars.bottom
            edgeBands.update(topInset = topInset, bottomInset = bottomInset)
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            WindowInsetsCompat.CONSUMED
        }

        // recursive = false: tab con của TripHub không làm BottomNav biến mất (V7 Mục 3.2).
        supportFragmentManager.registerFragmentLifecycleCallbacks(lifecycleCallbacks, false)

        // Mục 3.1: Firebase tự giữ phiên; chỉ kiểm tra khi Activity tạo lần đầu.
        if (savedInstanceState == null) {
            if (sessionViewModel.uid == null) showAuthStart() else showHome()
            openJoinLink(intent)
        }
        setupBottomNavigation()
        collectSessionEvents()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openJoinLink(intent)
    }

    /** Liên kết mời tripmate://join?code=TRIP-XXXX: đã đăng nhập thì mở màn Nhập mã điền sẵn mã. */
    private fun openJoinLink(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "tripmate" || data.host != "join" || sessionViewModel.uid == null) return
        val code = QrCodes.tripCodeFrom(data.getQueryParameter("code")) ?: return
        intent.data = null
        supportFragmentManager.commit {
            setReorderingAllowed(true)
            replace(R.id.mainFragmentContainer, JoinCodeFragment.newInstance(code))
            addToBackStack(TAB_BACK_STACK)
        }
    }

    override fun onDestroy() {
        supportFragmentManager.unregisterFragmentLifecycleCallbacks(lifecycleCallbacks)
        super.onDestroy()
    }

    /** Chưa đăng nhập: nạp WelcomeFragment (Mục 3.1). Cũng dùng sau khi đăng xuất: xóa back stack (Mục 3.2). */
    fun showAuthStart() = showRoot(WelcomeFragment())

    /** Đã đăng nhập, hoặc vừa đăng nhập/đăng ký xong: xóa back stack Auth và nạp Trang chủ (Mục 3.1). */
    fun showHome() = showRoot(HomeFragment())

    private fun showRoot(fragment: Fragment) {
        supportFragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        supportFragmentManager.commit {
            setReorderingAllowed(true)
            replace(R.id.mainFragmentContainer, fragment)
        }
    }

    /**
     * Lỗi ghi Firestore (Mục 12.2) và mất quyền vào chuyến (bị loại, chuyến bị xóa) hiện Snackbar.
     * Banner "Đang ngoại tuyến": NetworkCallback đăng ký khi STARTED, gỡ khi STOPPED (Mục 12.2).
     */
    private fun collectSessionEvents() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    networkOnlineFlow().collect { online -> binding.tvOfflineBanner.isVisible = !online }
                }
                launch {
                    WriteEvents.events.collect { event ->
                        val text =
                            when (event) {
                                is UiEvent.Message -> event.text
                                is UiEvent.WriteFailed -> event.text
                            }
                        binding.root.showSnackbar(text)
                    }
                }
                // CHẾ ĐỘ SPARK (S3): khoản chi, bình chọn, yêu cầu tham gia mới của chuyến đang chọn.
                launch {
                    noticeViewModel.notices(sessionViewModel.currentTripId).collect { binding.root.showSnackbar(it) }
                }
                launch {
                    sessionViewModel.lostAccess.collect {
                        switchTab(R.id.nav_home, HomeFragment())
                        binding.root.showSnackbar(getString(R.string.error_removed_from_trip))
                    }
                }
                // Thông báo chung của web admin (config/app.announcement): hiện một lần cho mỗi id.
                launch {
                    sessionViewModel.currentUser.filterNotNull().first()
                    val ann = (application as TripMateApplication).container.appConfigRepository.load().announcement ?: return@launch
                    val prefs = getSharedPreferences("announcements", MODE_PRIVATE)
                    if (prefs.getString("lastSeen", null) == ann.id) return@launch
                    prefs.edit().putString("lastSeen", ann.id).apply()
                    MaterialAlertDialogBuilder(this@MainActivity)
                        .setTitle(ann.title.ifBlank { getString(R.string.announcement_default_title) })
                        .setMessage(ann.body)
                        .setPositiveButton(R.string.report_cancel, null)
                        .show()
                }
                // Web admin khóa tài khoản: đăng xuất ngay và báo lý do.
                launch {
                    sessionViewModel.currentUser.filterNotNull().filter { it.isDisabled || it.isDeleted }.collect { gone ->
                        sessionViewModel.signOut {
                            showAuthStart()
                            binding.root.showSnackbar(
                                getString(if (gone.isDeleted) R.string.error_account_deleted else R.string.error_account_disabled),
                            )
                        }
                    }
                }
            }
        }
    }

    private fun setupBottomNavigation() {
        binding.bottomNavigation.setOnItemSelectedListener { item ->
            val target: Fragment =
                when (item.itemId) {
                    R.id.nav_home -> HomeFragment()
                    R.id.nav_schedule -> TripHubFragment()
                    R.id.nav_prep -> MyPrepFragment()
                    R.id.nav_map -> MapRouteFragment()
                    R.id.nav_profile -> ProfileFragment()
                    else -> return@setOnItemSelectedListener false
                }
            switchTab(item.itemId, target)
            true
        }
        binding.bottomNavigation.setOnItemReselectedListener { /* không dựng lại tab đang xem */ }
    }

    /** Chọn một tab của BottomNav từ màn con (ví dụ Chi tiết chuyến mở tab Lịch trình); đi qua listener như khi bấm. */
    fun openTab(navId: Int) {
        binding.bottomNavigation.selectedItemId = navId
    }

    /** Home luôn là gốc, không vào back stack; tab khác addToBackStack(TAB) nên Back về Home. */
    private fun switchTab(
        tabId: Int,
        fragment: Fragment,
    ) {
        supportFragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        supportFragmentManager.commit {
            setReorderingAllowed(true)
            replace(R.id.mainFragmentContainer, HomeFragment())
        }
        if (tabId != R.id.nav_home) {
            supportFragmentManager.commit {
                setReorderingAllowed(true)
                replace(R.id.mainFragmentContainer, fragment)
                addToBackStack(TAB_BACK_STACK)
            }
        }
    }

    private companion object {
        const val TAB_BACK_STACK = "TAB"
    }
}
