package vn.udn.ute.tripmate.ui.member

import android.content.Context
import androidx.room.withTransaction
import vn.udn.ute.tripmate.data.local.DatabaseProvider
import vn.udn.ute.tripmate.data.local.entity.*
import java.util.Locale

/** H-05/H-06: works with the existing TripMate Room tables, not demo preferences. */
class MemberPollRepository(private val database: vn.udn.ute.tripmate.data.local.AppDatabase) {
    constructor(context: Context) : this(DatabaseProvider.getDatabase(context.applicationContext))
    private val query = database.memberPollDao()

    data class MemberRow(
        val membership: TripMembersEntity,
        val name: String,
        val netBalance: Long
    )

    data class OptionRow(val option: PollOptionsEntity, val votes: Int)
    data class PollRow(
        val poll: PollsEntity,
        val options: List<OptionRow>,
        val myOptionId: Long?
    )

    suspend fun tripCode(tripId: Long): String =
        query.trip(tripId)?.tripCode ?: error("Không tìm thấy chuyến đi")

    suspend fun userName(userId: Long): String =
        query.user(userId)?.fullName ?: error("Không tìm thấy tài khoản")

    suspend fun members(tripId: Long, actorUserId: Long): List<MemberRow> = database.withTransaction {
        approvedMember(tripId, actorUserId)
        val members = query.members(tripId)
        val balances = netBalances(tripId, members)
        members.map { member ->
            val name = member.nickname.ifBlank {
                query.user(member.userId)?.fullName ?: "Thành viên #${member.tripMemberId}"
            }
            MemberRow(member, name, balances[member.tripMemberId] ?: 0L)
        }
    }

    /** Includes APPROVED members who already left the group, as required by V6. */
    private suspend fun netBalances(
        tripId: Long,
        members: List<TripMembersEntity>
    ): Map<Long, Long> {
        val balances = members.filter { it.joinStatus == "APPROVED" }
            .associate { it.tripMemberId to 0L }.toMutableMap()
        query.expenses(tripId).forEach { expense ->
            val memberId = expense.payerMemberId
            balances[memberId] = (balances[memberId] ?: 0L) + expense.amount
        }
        query.expenseSplits(tripId).forEach { split ->
            val memberId = split.memberId
            balances[memberId] = (balances[memberId] ?: 0L) - split.splitAmount
        }
        query.completedSettlements(tripId).forEach { settlement ->
            balances[settlement.fromMemberId] =
                (balances[settlement.fromMemberId] ?: 0L) + settlement.amount
            balances[settlement.toMemberId] =
                (balances[settlement.toMemberId] ?: 0L) - settlement.amount
        }
        check(balances.values.sum() == 0L) {
            "Dữ liệu chi tiêu/chia tiền không cân bằng; chưa thể xét rời nhóm"
        }
        return balances
    }

    private suspend fun approvedMember(tripId: Long, actorUserId: Long): TripMembersEntity {
        val member = query.membership(tripId, actorUserId)
            ?: error("Tài khoản chưa tham gia chuyến đi")
        check(member.joinStatus == "APPROVED" && member.isActive) {
            "Tài khoản chưa được duyệt hoặc đã rời nhóm"
        }
        return member
    }

    private suspend fun leader(tripId: Long, actorUserId: Long): TripMembersEntity {
        val member = approvedMember(tripId, actorUserId)
        check(member.role == "LEADER") { "Chỉ trưởng nhóm được thực hiện thao tác này" }
        return member
    }

    suspend fun isLeader(tripId: Long, actorUserId: Long): Boolean =
        query.membership(tripId, actorUserId)?.let {
            it.role == "LEADER" && it.joinStatus == "APPROVED" && it.isActive
        } ?: false

    suspend fun review(tripId: Long, actorUserId: Long, memberId: Long, approve: Boolean) {
        database.withTransaction {
            leader(tripId, actorUserId)
            val target = query.members(tripId).firstOrNull { it.tripMemberId == memberId }
                ?: error("Không tìm thấy thành viên")
            check(target.joinStatus == "PENDING") { "Yêu cầu này đã được xử lý" }
            database.tripMembersDao().updateMember(
                target.copy(joinStatus = if (approve) "APPROVED" else "REJECTED",
                    isActive = approve)
            )
        }
    }

    suspend fun leave(tripId: Long, actorUserId: Long) {
        database.withTransaction {
            val member = approvedMember(tripId, actorUserId)
            check(member.role != "LEADER") { "Trưởng nhóm cần chuyển quyền trước khi rời nhóm" }
            val net = netBalances(tripId, query.members(tripId))
            check(net[member.tripMemberId] == 0L) {
                "Không thể rời nhóm khi công nợ khác 0đ"
            }
            database.tripMembersDao().updateMember(
                member.copy(isActive = false, leftAt = System.currentTimeMillis())
            )
        }
    }

    /** The user must already exist in users; login/signup is owned by the team. */
    suspend fun joinByCode(userId: Long, rawCode: String): String = database.withTransaction {
        val code = rawCode.trim().uppercase(Locale.ROOT)
        require(code.matches(Regex("TRIP-[0-9]{4}"))) { "Mã phải có dạng TRIP-1234" }
        val trip = query.tripByCode(code) ?: error("Không tìm thấy chuyến đi với mã này")
        val user = query.user(userId) ?: error("Bạn cần đăng nhập trước khi tham gia")
        val existing = query.membership(trip.tripId, userId)
        when {
            existing == null -> {
                database.tripMembersDao().insertMember(
                    TripMembersEntity(
                        tripId = trip.tripId,
                        userId = userId,
                        nickname = user.fullName,
                        role = "MEMBER",
                        joinStatus = "PENDING",
                        isActive = false,
                        joinedAt = System.currentTimeMillis()
                    )
                )
                "Đã gửi yêu cầu tham gia $code, đang chờ duyệt"
            }
            existing.joinStatus == "PENDING" -> "Yêu cầu đang chờ trưởng nhóm duyệt"
            existing.joinStatus == "APPROVED" && existing.isActive ->
                "Bạn đã là thành viên chuyến đi"
            else -> {
                database.tripMembersDao().updateMember(
                    existing.copy(joinStatus = "PENDING", isActive = false, leftAt = null)
                )
                "Đã gửi lại yêu cầu tham gia $code"
            }
        }
    }

    suspend fun polls(tripId: Long, actorUserId: Long): List<PollRow> =
        database.withTransaction {
            val member = approvedMember(tripId, actorUserId)
            query.closeExpiredPolls(tripId, System.currentTimeMillis())
            query.polls(tripId).map { poll ->
                val votes = query.votes(poll.pollId)
                PollRow(
                    poll = poll,
                    options = query.options(poll.pollId).map { option ->
                        OptionRow(option, votes.count { it.optionId == option.optionId })
                    },
                    myOptionId = votes.firstOrNull {
                        it.memberId == member.tripMemberId
                    }?.optionId
                )
            }
        }

    suspend fun createPoll(
        tripId: Long,
        actorUserId: Long,
        question: String,
        deadlineHours: Int
    ) {
        database.withTransaction {
            val member = approvedMember(tripId, actorUserId)
            require(question.isNotBlank()) { "Nhập câu hỏi bình chọn" }
            require(deadlineHours in 1..8760) { "Hạn chót phải từ 1 đến 8760 giờ" }
            val now = System.currentTimeMillis()
            val pollId = database.pollsDao().insertPoll(
                PollsEntity(
                    tripId = tripId,
                    createdByMemberId = member.tripMemberId,
                    question = question.trim(),
                    deadlineAt = now + deadlineHours.toLong() * 3_600_000L,
                    status = "OPEN",
                    createdAt = now
                )
            )
            database.pollOptionsDao().insertOptions(
                listOf("Đồng ý", "Không đồng ý").map {
                    PollOptionsEntity(
                        pollId = pollId,
                        addedByMemberId = member.tripMemberId,
                        title = it
                    )
                }
            )
        }
    }

    private suspend fun openPoll(tripId: Long, pollId: Long): PollsEntity {
        val poll = query.poll(pollId)
            ?.takeIf { it.tripId == tripId } ?: error("Không tìm thấy bình chọn")
        if (poll.deadlineAt <= System.currentTimeMillis()) {
            error("Bình chọn đã quá hạn")
        }
        check(poll.status == "OPEN") { "Bình chọn đã đóng" }
        return poll
    }

    suspend fun addOption(tripId: Long, actorUserId: Long, pollId: Long, name: String) {
        // Commit expired status separately, so a subsequent rejected action cannot roll it back.
        query.closeExpiredPolls(tripId, System.currentTimeMillis())
        database.withTransaction {
            val member = approvedMember(tripId, actorUserId)
            openPoll(tripId, pollId)
            require(name.isNotBlank()) { "Nhập tên phương án" }
            database.pollOptionsDao().insertOption(
                PollOptionsEntity(
                    pollId = pollId,
                    addedByMemberId = member.tripMemberId,
                    title = name.trim()
                )
            )
        }
    }

    suspend fun vote(tripId: Long, actorUserId: Long, pollId: Long, optionId: Long) {
        query.closeExpiredPolls(tripId, System.currentTimeMillis())
        database.withTransaction {
            val member = approvedMember(tripId, actorUserId)
            openPoll(tripId, pollId)
            val option = query.option(optionId)
            require(option?.pollId == pollId) { "Phương án không thuộc bình chọn này" }
            val existing = query.vote(pollId, member.tripMemberId)
            if (existing == null) {
                database.pollVotesDao().insertVote(
                    PollVotesEntity(
                        pollId = pollId,
                        memberId = member.tripMemberId,
                        optionId = optionId,
                        votedAt = System.currentTimeMillis()
                    )
                )
            } else {
                database.pollVotesDao().updateVote(
                    existing.copy(optionId = optionId, votedAt = System.currentTimeMillis())
                )
            }
        }
    }

    suspend fun closePoll(tripId: Long, actorUserId: Long, pollId: Long) {
        database.withTransaction {
            leader(tripId, actorUserId)
            val poll = query.poll(pollId)
            require(poll?.tripId == tripId) { "Không tìm thấy bình chọn" }
            database.pollsDao().closePoll(pollId)
        }
    }
}
