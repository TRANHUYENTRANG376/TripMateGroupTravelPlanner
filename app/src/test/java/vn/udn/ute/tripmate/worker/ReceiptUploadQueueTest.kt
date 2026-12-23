package vn.udn.ute.tripmate.worker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** H-08: mỗi khoản chi một tệp ảnh chờ và một tác vụ WorkManager duy nhất (tải lại thì thay, không nhân đôi). */
class ReceiptUploadQueueTest {
    @Test fun namesAreStablePerExpense() {
        assertEquals("t1_e1.jpg", ReceiptUploadQueue.fileName("t1", "e1"))
        assertEquals(ReceiptUploadQueue.workName("t1", "e1"), ReceiptUploadQueue.workName("t1", "e1"))
        assertNotEquals(ReceiptUploadQueue.workName("t1", "e1"), ReceiptUploadQueue.workName("t1", "e2"))
        assertNotEquals(ReceiptUploadQueue.workName("t1", "e1"), ReceiptUploadQueue.workName("t2", "e1"))
    }
}
