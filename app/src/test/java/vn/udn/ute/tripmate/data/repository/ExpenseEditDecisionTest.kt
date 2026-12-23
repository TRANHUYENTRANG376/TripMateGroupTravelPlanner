package vn.udn.ute.tripmate.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

/** H-08: sửa khoản chi chỉ ghi khi updatedAt trên server đúng bằng bản đang sửa. */
class ExpenseEditDecisionTest {
    @Test fun sameVersionIsSaved() = assertEquals(EditResult.Saved, decideEdit(true, 1_000L, 1_000L))

    @Test fun otherEditIsConflict() = assertEquals(EditResult.Conflict, decideEdit(true, 2_000L, 1_000L))

    @Test fun missingUpdatedAtIsConflict() = assertEquals(EditResult.Conflict, decideEdit(true, null, 1_000L))

    @Test fun deletedIsNotFound() = assertEquals(EditResult.NotFound, decideEdit(false, null, 1_000L))
}
