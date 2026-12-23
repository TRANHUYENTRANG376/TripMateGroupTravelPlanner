package vn.udn.ute.tripmate

import android.content.Context
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import vn.udn.ute.tripmate.data.repository.AuthRepository
import vn.udn.ute.tripmate.data.repository.PrepRepository
import vn.udn.ute.tripmate.data.repository.TripRepository
import vn.udn.ute.tripmate.utils.CrashReporter
import vn.udn.ute.tripmate.viewmodel.SessionViewModel
import vn.udn.ute.tripmate.worker.ReceiptUploadQueue
import java.time.Clock

/** T2: đăng xuất phải bỏ ảnh hóa đơn đang chờ tải TRƯỚC khi signOut. */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionSignOutTest {
    private val context = mockk<Context>(relaxed = true)
    private val auth = mockk<AuthRepository>(relaxed = true)
    private val trips = mockk<TripRepository>(relaxed = true)
    private val prep = mockk<PrepRepository>(relaxed = true)
    private val queue = mockk<ReceiptUploadQueue>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        mockkObject(CrashReporter)
        every { CrashReporter.setUser(any()) } returns Unit
        every { CrashReporter.setTrip(any()) } returns Unit
        every { CrashReporter.recordNonFatal(any()) } returns Unit
        every { context.applicationContext } returns context
        every { context.getSharedPreferences(any(), any()) } returns
            mockk(relaxed = true) {
                every { getString(any(), any()) } returns null
            }
        every { auth.currentUid } returns "u1"
        every { auth.authState() } returns flowOf("u1")
        every { trips.observeMyTrips(any()) } returns flowOf(emptyList())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    @Test
    fun dangXuatHuyHangDoiAnhTruocKhiSignOut() {
        var done = false
        SessionViewModel(context, auth, trips, prep, queue, Clock.systemUTC()).signOut { done = true }

        verify(exactly = 1) { queue.cancelAll() }
        coVerifyOrder {
            queue.cancelAll()
            auth.signOut()
        }
        assertTrue(done)
    }
}
