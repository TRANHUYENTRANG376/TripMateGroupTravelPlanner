package vn.udn.ute.tripmate

import android.content.Context
import android.content.SharedPreferences
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import vn.udn.ute.tripmate.data.repository.AuthRepository
import vn.udn.ute.tripmate.data.repository.PrepRepository
import vn.udn.ute.tripmate.data.repository.TripRepository
import vn.udn.ute.tripmate.model.Trip
import vn.udn.ute.tripmate.utils.CrashReporter
import vn.udn.ute.tripmate.viewmodel.SessionViewModel
import java.time.Clock
import java.time.LocalDate

/** Ngày chuyến đổi thì đồng bộ lại báo thức; đồng bộ hỏng thì lần sau thử lại. */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionAlarmResyncTest {
    private val stored = mutableMapOf<String, String?>("last_active_trip_id" to "t1")
    private val context = mockk<Context>(relaxed = true)
    private val auth = mockk<AuthRepository>(relaxed = true)
    private val trips = mockk<TripRepository>(relaxed = true)
    private val prep = mockk<PrepRepository>(relaxed = true)

    private fun trip(
        end: Int,
        title: String = "",
    ) = mockk<Trip> {
        every { id } returns "t1"
        every { startDate } returns LocalDate.of(2026, 12, 20)
        every { endDate } returns LocalDate.of(2026, 12, end)
        every { this@mockk.toString() } returns "$end$title"
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        mockkObject(CrashReporter)
        every { CrashReporter.setUser(any()) } returns Unit
        every { CrashReporter.setTrip(any()) } returns Unit
        every { CrashReporter.recordNonFatal(any()) } returns Unit
        val key = slot<String>()
        val value = slot<String>()
        val editor = mockk<SharedPreferences.Editor>(relaxed = true)
        every { editor.putString(capture(key), capture(value)) } answers {
            stored[key.captured] = value.captured
            editor
        }
        every { context.applicationContext } returns context
        every { context.getSharedPreferences(any(), any()) } returns
            mockk {
                every { getString(any(), any()) } answers { stored[firstArg()] }
                every { edit() } returns editor
            }
        every { auth.currentUid } returns "u1"
        every { auth.authState() } returns flowOf("u1")
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    private fun start(flow: MutableStateFlow<List<Trip>>) {
        every { trips.observeMyTrips("u1") } returns flow
        SessionViewModel(context, auth, trips, prep, mockk(relaxed = true), Clock.systemUTC())
    }

    @Test
    fun doiNgayThiDongBoLai_giuNguyenNgayThiKhong() {
        val flow = MutableStateFlow(listOf(trip(24)))
        start(flow)
        coVerify(exactly = 1) { prep.syncAfterDatesChanged("t1", any()) }

        flow.value = listOf(trip(24, "tên mới"))
        coVerify(exactly = 1) { prep.syncAfterDatesChanged("t1", any()) }

        flow.value = listOf(trip(21))
        coVerify(exactly = 2) { prep.syncAfterDatesChanged("t1", any()) }
        // Lần đầu chưa có ngày cũ; lần sau truyền ngày bắt đầu cũ để dời báo thức chỉnh tay.
        coVerify(exactly = 1) { prep.syncAfterDatesChanged("t1", null) }
        coVerify(exactly = 1) { prep.syncAfterDatesChanged("t1", LocalDate.of(2026, 12, 20)) }
    }

    @Test
    fun dongBoHongThiLanSauThuLai() {
        coEvery { prep.syncAfterDatesChanged("t1", any()) } throws IllegalStateException("offline") andThen Unit
        val flow = MutableStateFlow(listOf(trip(24)))
        start(flow)

        flow.value = listOf(trip(24, "bản từ server"))
        flow.value = listOf(trip(24, "tên mới"))

        coVerify(exactly = 2) { prep.syncAfterDatesChanged("t1", any()) }
    }
}
