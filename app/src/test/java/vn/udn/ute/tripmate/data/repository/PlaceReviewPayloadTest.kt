package vn.udn.ute.tripmate.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceReviewPayloadTest {
    private val serverTime = "SERVER_TIME"

    @Test
    fun newReview_setsBothCreatedAtAndUpdatedAt() {
        val data =
            PlaceRepository.reviewPayload(
                rating = 5,
                highlightTags = listOf("view"),
                comment = "Đẹp",
                authorName = "Khuyên",
                authorAvatarUrl = null,
                isEdit = false,
                serverTime = serverTime,
            )
        assertEquals(serverTime, data["createdAt"])
        assertEquals(serverTime, data["updatedAt"])
    }

    @Test
    fun editReview_doesNotWriteCreatedAt_soOrderingStaysPut() {
        val data =
            PlaceRepository.reviewPayload(
                rating = 4,
                highlightTags = emptyList(),
                comment = "Sửa lại",
                authorName = "Khuyên",
                authorAvatarUrl = "https://example.com/a.png",
                isEdit = true,
                serverTime = serverTime,
            )
        assertFalse(data.containsKey("createdAt"))
        assertEquals(serverTime, data["updatedAt"])
    }

    @Test
    fun payload_keepsRatingTagsCommentAndNullAvatar() {
        val data =
            PlaceRepository.reviewPayload(
                rating = 3,
                highlightTags = listOf("price", "food"),
                comment = "Ổn",
                authorName = "Hiền",
                authorAvatarUrl = null,
                isEdit = false,
                serverTime = serverTime,
            )
        assertEquals(3, data["rating"])
        assertEquals(listOf("price", "food"), data["highlightTags"])
        assertEquals("Ổn", data["comment"])
        assertEquals("Hiền", data["authorName"])
        assertTrue(data.containsKey("authorAvatarUrl"))
        assertEquals(null, data["authorAvatarUrl"])
    }
}
