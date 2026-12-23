package vn.udn.ute.tripmate

import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import vn.udn.ute.tripmate.data.remote.firestore.FirestorePaths
import vn.udn.ute.tripmate.data.repository.ScheduleRepository
import vn.udn.ute.tripmate.model.Activity

/** T5: hoàn tác xóa phải ghi lại cả category, transportMode, costEstimate, note. */
class ScheduleRestoreActivityTest {
    @After
    fun tearDown() = unmockkAll()

    @Test
    fun hoanTacGiuDuBonTruongBoSung() {
        val db = mockk<FirebaseFirestore>()
        val collection = mockk<CollectionReference>(relaxed = true)
        mockkObject(FirestorePaths)
        every { FirestorePaths.activities(db, "t1") } returns collection
        val data = slot<Any>()
        val repository = ScheduleRepository({ db }, mockk(relaxed = true), CoroutineScope(Dispatchers.Unconfined))

        repository.restoreActivity(
            "t1",
            Activity(
                id = "a1",
                tripId = "t1",
                dayIndex = 2,
                orderIndex = 2,
                placeId = "p1",
                title = "Ăn trưa",
                location = "Đà Nẵng",
                lat = 16.0,
                lng = 108.2,
                startTimeMin = 720,
                endTimeMin = 780,
                travelFromPrevMin = 10,
                distanceFromPrevKm = 2.5,
                status = "PENDING",
                category = "FOOD",
                transportMode = "CAR",
                costEstimate = 150_000L,
                note = "Đặt bàn trước",
            ),
        )

        verify { collection.document("a1").set(capture(data), any<SetOptions>()) }
        val written = data.captured as Map<*, *>
        assertEquals("FOOD", written["category"])
        assertEquals("CAR", written["transportMode"])
        assertEquals(150_000L, written["costEstimate"])
        assertEquals("Đặt bàn trước", written["note"])
    }
}
