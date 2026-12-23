package vn.udn.ute.tripmate.ui.trip

import androidx.annotation.StringRes
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.ui.expense.ExpenseOverviewFragment
import vn.udn.ute.tripmate.ui.member.MemberListFragment
import vn.udn.ute.tripmate.ui.schedule.DailyScheduleFragment

/**
 * 3 tab của TripHub trong childFragmentManager (DAC_TA_V7 Mục 3.2): A Lịch trình, B Chi tiêu, C Thành viên.
 * Các tab tự đọc tripId từ SessionViewModel nên không truyền tham số.
 */
class TripHubPagerAdapter(
    fragment: Fragment,
) : FragmentStateAdapter(fragment) {
    override fun getItemCount(): Int = TAB_COUNT

    override fun createFragment(position: Int): Fragment =
        when (position) {
            TAB_SCHEDULE -> DailyScheduleFragment()
            TAB_EXPENSE -> ExpenseOverviewFragment()
            else -> MemberListFragment()
        }

    companion object {
        const val TAB_SCHEDULE = 0
        const val TAB_EXPENSE = 1
        const val TAB_MEMBERS = 2
        private const val TAB_COUNT = 3

        @StringRes
        fun titleRes(position: Int): Int =
            when (position) {
                TAB_SCHEDULE -> R.string.trip_hub_tab_schedule
                TAB_EXPENSE -> R.string.trip_hub_tab_expense
                else -> R.string.trip_hub_tab_members
            }
    }
}
