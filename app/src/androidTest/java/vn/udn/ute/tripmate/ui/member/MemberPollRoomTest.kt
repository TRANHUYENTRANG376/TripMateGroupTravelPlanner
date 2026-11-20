package vn.udn.ute.tripmate.ui.member

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import vn.udn.ute.tripmate.data.local.AppDatabase
import vn.udn.ute.tripmate.data.local.entity.TripMembersEntity
import vn.udn.ute.tripmate.data.local.entity.TripsEntity
import vn.udn.ute.tripmate.data.local.entity.UsersEntity

/** Instrumentation tests for H-05/H-06 Room persistence and permissions. */
@RunWith(AndroidJUnit4::class)
class MemberPollRoomTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: MemberPollRepository
    private var tripId = 0L
    private var leaderUserId = 0L
    private var voterUserId = 0L

    @Before fun setUp() {
        runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repository = MemberPollRepository(db)
        val now = System.currentTimeMillis()
        suspend fun user(email: String, name: String) = db.usersDao().insertUser(
            UsersEntity(email = email, fullName = name,
                passwordHash = "test", passwordSalt = "test",
                createdAt = now, updatedAt = now)
        )
        leaderUserId = user("leader@tests.invalid", "Trần Huyền Trang")
        voterUserId = user("member@tests.invalid", "Đoàn Thị Mai Hiền")
        tripId = db.tripsDao().insertTrip(TripsEntity(
            tripCode = "TRIP-4321", title = "Test", destination = "Đà Nẵng",
            startDate = now, endDate = now + 86_400_000,
            createdById = leaderUserId, createdAt = now, updatedAt = now
        ))
        db.tripMembersDao().insertMember(TripMembersEntity(
            tripId = tripId, userId = leaderUserId, nickname = "Huyền Trang",
            role = "LEADER", joinStatus = "APPROVED", isActive = true, joinedAt = now
        ))
        }
    }

    @After fun tearDown() { db.close() }

    @Test fun joinCreatesPendingAndLeaderApproves() = runBlocking {
        assertTrue(repository.joinByCode(voterUserId, " trip-4321 ").contains("chờ duyệt"))
        val pending = db.tripMembersDao().getMemberByTripAndUser(tripId, voterUserId)!!
        assertEquals("PENDING", pending.joinStatus)
        assertFalse(pending.isActive)
        assertTrue(runCatching {
            repository.review(tripId, voterUserId, pending.tripMemberId, true)
        }.isFailure)
        repository.review(tripId, leaderUserId, pending.tripMemberId, true)
        val approved = db.tripMembersDao().getMemberByTripAndUser(tripId, voterUserId)!!
        assertEquals("APPROVED", approved.joinStatus)
        assertTrue(approved.isActive)
    }

    @Test fun changeVoteUpdatesSingleRoomRowAndLeaderCloses() = runBlocking {
        repository.joinByCode(voterUserId, "TRIP-4321")
        val pending = db.tripMembersDao().getMemberByTripAndUser(tripId, voterUserId)!!
        repository.review(tripId, leaderUserId, pending.tripMemberId, true)
        repository.createPoll(tripId, leaderUserId, "Đi biển?", 24)
        val poll = repository.polls(tripId, voterUserId).single()
        val option1 = poll.options[0].option.optionId
        val option2 = poll.options[1].option.optionId
        repository.vote(tripId, voterUserId, poll.poll.pollId, option1)
        repository.vote(tripId, voterUserId, poll.poll.pollId, option2)
        val votes = db.pollVotesDao().getVoteByMember(poll.poll.pollId, pending.tripMemberId)
        assertEquals(option2, votes?.optionId)
        assertEquals(1, db.memberPollDao().votes(poll.poll.pollId).size)
        assertTrue(runCatching { repository.closePoll(tripId, voterUserId, poll.poll.pollId) }.isFailure)
        repository.closePoll(tripId, leaderUserId, poll.poll.pollId)
        assertTrue(runCatching {
            repository.vote(tripId, voterUserId, poll.poll.pollId, option1)
        }.isFailure)
    }

    @Test fun zeroDebtMemberCanLeaveButLeaderCannot() = runBlocking {
        repository.joinByCode(voterUserId, "TRIP-4321")
        val pending = db.tripMembersDao().getMemberByTripAndUser(tripId, voterUserId)!!
        repository.review(tripId, leaderUserId, pending.tripMemberId, true)
        repository.leave(tripId, voterUserId)
        assertFalse(db.tripMembersDao().getMemberByTripAndUser(tripId, voterUserId)!!.isActive)
        assertTrue(runCatching { repository.leave(tripId, leaderUserId) }.isFailure)
    }
}
