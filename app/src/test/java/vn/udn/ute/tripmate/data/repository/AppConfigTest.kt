package vn.udn.ute.tripmate.data.repository

import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class AppConfigTest {
    private val now = 1_000_000L

    @Test
    fun `thiếu cấu hình thì dùng mặc định`() {
        assertEquals(AppConfig(), AppConfigRepository.parse(null, now))
        assertEquals(AppConfig(), AppConfigRepository.parse(emptyMap(), now))
    }

    @Test
    fun `giá trị ngoài khoảng bị kẹp lại để cấu hình sai không khóa người dùng`() {
        val c = AppConfigRepository.parse(mapOf("joinCodeMaxTries" to 0L, "joinCodeWindowMin" to 99999L), now)
        assertEquals(1, c.joinCodeMaxTries)
        assertEquals(1440, c.joinCodeWindowMin)
    }

    @Test
    fun `thông báo chỉ hiện khi bật, đủ nội dung và chưa hết hạn`() {
        fun ann(
            active: Boolean,
            expires: Long?,
            body: String = "Bảo trì",
        ) = mapOf(
            "announcement" to
                mapOf(
                    "id" to "a1",
                    "title" to "T",
                    "body" to body,
                    "active" to active,
                    "expiresAt" to expires?.let { Timestamp(Date(it)) },
                ),
        )
        assertNotNull(AppConfigRepository.parse(ann(true, null), now).announcement)
        assertNotNull(AppConfigRepository.parse(ann(true, now + 1000), now).announcement)
        assertNull(AppConfigRepository.parse(ann(false, null), now).announcement)
        assertNull(AppConfigRepository.parse(ann(true, now - 1000), now).announcement)
        assertNull(AppConfigRepository.parse(ann(true, null, body = ""), now).announcement)
    }

    @Test
    fun `giới hạn thử mã theo cửa sổ thời gian`() {
        val limiter = JoinAttemptLimiter({ 3 }, { 60_000L })
        assertTrue(limiter.tryAcquire(0))
        assertTrue(limiter.tryAcquire(1_000))
        assertTrue(limiter.tryAcquire(2_000))
        assertFalse(limiter.tryAcquire(3_000))
        assertTrue(limiter.tryAcquire(60_000)) // lần đầu đã ra khỏi cửa sổ
    }
}
