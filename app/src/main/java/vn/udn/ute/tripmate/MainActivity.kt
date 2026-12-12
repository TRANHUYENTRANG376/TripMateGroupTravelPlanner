package vn.udn.ute.tripmate

import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.annotation.IdRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.ViewModelProvider
import vn.udn.ute.tripmate.databinding.ActivityMainBinding
import vn.udn.ute.tripmate.ui.map.MapRouteFragment
import vn.udn.ute.tripmate.ui.prep.MyPrepFragment
import vn.udn.ute.tripmate.ui.profile.ProfileFragment
import vn.udn.ute.tripmate.ui.schedule.DailyScheduleFragment
import vn.udn.ute.tripmate.ui.trip.HomeFragment
import vn.udn.ute.tripmate.viewmodel.ProfileViewModel

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var profileViewModel: ProfileViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { view, insets ->
            val systemBars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                        WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(
                systemBars.left,
                systemBars.top,
                systemBars.right,
                systemBars.bottom
            )
            WindowInsetsCompat.CONSUMED
        }

        profileViewModel = ViewModelProvider(
            this,
            ProfileViewModel.factory(this)
        )[ProfileViewModel::class.java]

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .setReorderingAllowed(true)
                .replace(R.id.mainFragmentContainer, HomeFragment())
                .commit()
            binding.bottomNavigation.selectedItemId = R.id.nav_home
        }

        setupBottomNavigation()
        supportFragmentManager.addOnBackStackChangedListener {
            updateBottomNavVisibility()
        }
        updateBottomNavVisibility()
    }

    fun selectBottomTab(@IdRes tabId: Int) {
        if (supportFragmentManager.backStackEntryCount > 0) {
            supportFragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        }
        binding.bottomNavigation.selectedItemId = tabId
    }

    private fun setupBottomNavigation() {
        binding.bottomNavigation.setOnItemSelectedListener { item ->
            val currentUserId = profileViewModel.currentUserId.value
            val tabUserId = currentUserId.takeIf { it > 0L } ?: DEFAULT_USER_ID

            val targetFragment = when (item.itemId) {
                R.id.nav_home -> HomeFragment()
                R.id.nav_schedule -> DailyScheduleFragment.newInstance(DEFAULT_TRIP_ID, tabUserId)
                R.id.nav_prep -> MyPrepFragment.newInstance(DEFAULT_TRIP_ID, tabUserId)
                R.id.nav_map -> MapRouteFragment.newInstance(DEFAULT_TRIP_ID)
                R.id.nav_profile -> ProfileFragment.newInstance()
                else -> return@setOnItemSelectedListener false
            }

            switchRootTab(targetFragment)
            true
        }
    }

    private fun switchRootTab(fragment: Fragment) {
        if (supportFragmentManager.backStackEntryCount > 0) {
            supportFragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        }
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.mainFragmentContainer, fragment)
            .commit()
    }

    private fun updateBottomNavVisibility() {
        val showBottomNav = supportFragmentManager.backStackEntryCount == 0
        val visibility = if (showBottomNav) View.VISIBLE else View.GONE
        binding.bottomNavigation.visibility = visibility
        binding.viewBottomNavDivider.visibility = visibility
    }

    companion object {
        private const val DEFAULT_TRIP_ID = 1L
        private const val DEFAULT_USER_ID = 1L
    }
}
