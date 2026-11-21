package vn.udn.ute.tripmate

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import vn.udn.ute.tripmate.data.local.DatabaseProvider
import vn.udn.ute.tripmate.data.local.entity.TripMembersEntity
import vn.udn.ute.tripmate.data.local.entity.TripsEntity
import vn.udn.ute.tripmate.data.local.entity.UsersEntity
import vn.udn.ute.tripmate.ui.expense.DebtSimplifier
import vn.udn.ute.tripmate.ui.expense.ExpenseDraft
import vn.udn.ute.tripmate.ui.expense.ExpenseRoomRepository

/** Instrumented test, run via :app:connectedDebugAndroidTest with an emulator. */
@RunWith(AndroidJUnit4::class)
class ExpenseRoomFlowTest {
    @Test fun expenseSaveSplitDeleteUndoAndSettlement() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val db = DatabaseProvider.getDatabase(ctx)
        val repo = ExpenseRoomRepository(ctx)
        val now = System.currentTimeMillis()
        val suffix = System.nanoTime().toString()
        val users = listOf("Nguoi tra", "Nguoi chia")
        val userIds = users.mapIndexed { index, name ->
            db.usersDao().insertUser(UsersEntity(
                email = "tripmate_room_test_${suffix}_$index@example.invalid",
                passwordHash = "test", passwordSalt = "test", fullName = name,
                createdAt = now, updatedAt = now
            ))
        }
        val tripId = db.tripsDao().insertTrip(TripsEntity(
            tripCode = "TRM_TEST_$suffix", title = "Room test", destination = "Test",
            startDate = now, endDate = now + 86_400_000L,
            createdById = userIds[0], createdAt = now, updatedAt = now, totalBudget = 1_000_000L
        ))
        try {
            val first = db.tripMembersDao().insertMember(TripMembersEntity(
                tripId = tripId, userId = userIds[0], nickname = users[0], joinedAt = now
            ))
            val second = db.tripMembersDao().insertMember(TripMembersEntity(
                tripId = tripId, userId = userIds[1], nickname = users[1], joinedAt = now
            ))
            val category = repo.categories().first()
            val expenseId = repo.save(tripId, ExpenseDraft(
                id = 0L, title = "Bua an", amount = 100_001L,
                payerMemberId = first, splitMemberIds = listOf(first, second),
                category = category.name, categoryId = category.categoryId,
                expenseDate = now, receiptImagePath = null, note = "Test note"
            ))
            val created = requireNotNull(repo.expense(tripId, expenseId))
            assertEquals(100_001L, created.amount)
            assertEquals(100_001L, created.splitAmounts.values.sum())
            assertEquals("Test note", created.note)
            assertEquals(50_001L, created.splitAmounts[first])
            assertEquals(50_000L, created.splitAmounts[second])

            repo.save(tripId, created.copy(amount = 100_000L))
            assertEquals(100_000L, repo.expense(tripId, expenseId)?.amount)
            val balances = repo.snapshot(tripId).balances()
            assertEquals(50_000L, balances[first])
            assertEquals(-50_000L, balances[second])
            val transfer = DebtSimplifier.simplifyDebts(balances).single()
            repo.markCompleted(tripId, transfer)
            assertEquals(0L, repo.snapshot(tripId).balances().getValue(first))
            val settled = repo.snapshot(tripId).settlements.single()
            repo.undoSettlement(tripId, settled.settlementId)
            assertEquals(50_000L, repo.snapshot(tripId).balances().getValue(first))

            val removed = repo.delete(tripId, expenseId)
            assertNotNull(removed)
            assertNull(repo.expense(tripId, expenseId))
            repo.undoDelete(requireNotNull(removed))
            assertEquals(100_000L, repo.expense(tripId, expenseId)?.amount)
        } finally {
            db.tripsDao().deleteTripById(tripId)
            userIds.forEach { db.usersDao().deleteUserById(it) }
        }
    }
}
