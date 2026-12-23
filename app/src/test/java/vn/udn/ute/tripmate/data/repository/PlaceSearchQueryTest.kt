package vn.udn.ute.tripmate.data.repository

import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import vn.udn.ute.tripmate.data.remote.firestore.FirestorePaths
import vn.udn.ute.tripmate.model.PlaceCategory

/** K2: lọc loại địa điểm nằm trong truy vấn, trước limit(20). */
class PlaceSearchQueryTest {
    private val db = mockk<FirebaseFirestore>()
    private val places = mockk<CollectionReference>()
    private val query = mockk<Query>()

    private fun repository(): PlaceRepository {
        val snapshot = mockk<QuerySnapshot> { every { documents } returns emptyList() }
        val task =
            mockk<Task<QuerySnapshot>> {
                every { isComplete } returns true
                every { isCanceled } returns false
                every { exception } returns null
                every { result } returns snapshot
            }
        mockkObject(FirestorePaths)
        every { FirestorePaths.places(db) } returns places
        every { places.whereIn(any<String>(), any()) } returns query
        every { places.orderBy(any<String>()) } returns query
        every { query.whereEqualTo(any<String>(), any()) } returns query
        every { query.orderBy(any<String>()) } returns query
        every { query.limit(any()) } returns query
        every { query.get() } returns task
        return PlaceRepository(mockk(), { db })
    }

    @After
    fun tearDown() = unmockkAll()

    @Test
    fun locLoaiTruocLimit() =
        runTest {
            repository().searchPlaces("", "Đà Nẵng", PlaceCategory.CAFE)

            verifyOrder {
                query.whereEqualTo("category", "CAFE")
                query.limit(20)
                query.get()
            }
        }

    @Test
    fun khongChonLoaiThiKhongLoc() =
        runTest {
            repository().searchPlaces("", "Đà Nẵng")

            verify(exactly = 0) { query.whereEqualTo(any<String>(), any()) }
        }
}
