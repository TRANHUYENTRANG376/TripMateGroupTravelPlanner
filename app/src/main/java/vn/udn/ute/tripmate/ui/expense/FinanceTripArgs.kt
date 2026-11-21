package vn.udn.ute.tripmate.ui.expense

import android.os.Bundle
import androidx.fragment.app.Fragment

/** The host MUST pass the selected trip_id; never fabricate trip/member IDs. */
internal object FinanceTripArgs {
    const val TRIP_ID = "trip_id"

    fun of(tripId: Long) = Bundle().apply {
        require(tripId > 0L) { "tripId must be a real Room trip_id" }
        putLong(TRIP_ID, tripId)
    }

    fun get(fragment: Fragment): Long? {
        var current: Fragment? = fragment
        while (current != null) {
            current.arguments?.getLong(TRIP_ID)?.takeIf { it > 0L }?.let { return it }
            current = current.parentFragment
        }
        return null
    }
}
