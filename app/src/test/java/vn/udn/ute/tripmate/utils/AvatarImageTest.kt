package vn.udn.ute.tripmate.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarImageTest {
    @Test fun buildsAndParsesAvatarRef() {
        val ref = AvatarImage.ref("user_123", 1700000L)
        assertEquals("firestore:avatars/user_123?v=1700000", ref)
        assertEquals("user_123", AvatarImage.uidOf(ref))
        assertNull(AvatarImage.uidOf("https://example.com/a.jpg"))
    }

    @Test fun centerSquareCropsCentered() {
        val (left, top, side) = AvatarImage.centerSquare(800, 600)
        assertEquals(100, left)
        assertEquals(0, top)
        assertEquals(600, side)
    }

    @Test fun fitUnderPicksFirstQualityUnderLimit() {
        val out = AvatarImage.fitUnder(100) { q -> ByteArray(q * 2) }
        assertTrue(out.size <= 100)
        assertEquals(100, out.size)
    }
}
