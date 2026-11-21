package vn.udn.ute.tripmate.ui.expense

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import vn.udn.ute.tripmate.data.local.AppDatabase
import vn.udn.ute.tripmate.data.local.DatabaseProvider
import vn.udn.ute.tripmate.data.local.entity.CategoriesEntity
import vn.udn.ute.tripmate.data.local.entity.ExpenseSplitsEntity
import vn.udn.ute.tripmate.data.local.entity.ExpensesEntity
import vn.udn.ute.tripmate.data.local.entity.SettlementTransactionsEntity
import vn.udn.ute.tripmate.data.local.entity.TripActivitiesEntity
import vn.udn.ute.tripmate.data.local.entity.TripsEntity

/** Single source of truth: Room. Note text is supplementary because v1 expenses has no note column. */
class ExpenseRoomRepository(context: Context) {
    private val db: AppDatabase = DatabaseProvider.getDatabase(context)
    private val prefs = context.applicationContext.getSharedPreferences("tripmate_room_expense_notes", Context.MODE_PRIVATE)
    private val defaultCategoryNames = listOf("Ăn uống", "Lưu trú", "Di chuyển", "Vé tham quan", "Khác")

    data class Snapshot(
        val trip: TripsEntity,
        val members: List<ExpenseMemberChoice>,
        val expenses: List<ExpenseDraft>,
        val settlements: List<SettlementTransactionsEntity>,
        val activities: List<TripActivitiesEntity>
    ) {
        val memberNames get() = members.associate { it.id to it.name }

        fun balances(): Map<Long, Long> {
            val approved = members.filter { it.joinStatus == "APPROVED" }.map { it.id }
            val payments = expenses.map { it.payerMemberId to it.amount }
            val splits = expenses.flatMap { it.splitAmounts.toList() }
            val done = settlements.filter { it.status == "COMPLETED" }
                .map { DebtSimplifier.DebtTx(it.fromMemberId, it.toMemberId, it.amount) }
            return DebtSimplifier.computeNetBalances(approved, payments, splits, done)
        }
    }

    suspend fun trip(tripId: Long): TripsEntity =
        requireNotNull(db.tripsDao().getTripById(tripId)) { "Chuyến đi #$tripId không tồn tại trong Room" }

    suspend fun members(tripId: Long): List<ExpenseMemberChoice> =
        db.tripMembersDao().getMembersByTrip(tripId).first().map { member ->
            ExpenseMemberChoice(member.tripMemberId, member.nickname, member.joinStatus, member.isActive)
        }

    suspend fun categories(): List<CategoriesEntity> {
        val existing = db.categoriesDao().getAllCategories().first()
        val names = existing.map { it.name }.toSet()
        defaultCategoryNames.filterNot { it in names }.forEach { name ->
            try {
                db.categoriesDao().insertCategory(CategoriesEntity(name = name, iconResName = "ic_category_default"))
            } catch (_: android.database.sqlite.SQLiteConstraintException) {
                // Another caller inserted this unique category simultaneously.
            }
        }
        return db.categoriesDao().getAllCategories().first()
    }

    suspend fun expenses(tripId: Long): List<ExpenseDraft> {
        trip(tripId)
        val cats = db.categoriesDao().getAllCategories().first().associate { it.categoryId to it.name }
        return db.expensesDao().getExpensesByTrip(tripId).first().map { expense ->
            val splits = db.expenseSplitsDao().getSplitsByExpense(expense.expenseId).first()
            ExpenseDraft(
                id = expense.expenseId,
                title = expense.title,
                amount = expense.amount,
                payerMemberId = expense.payerMemberId,
                splitMemberIds = splits.map { it.memberId },
                category = cats[expense.categoryId] ?: "Danh mục #${expense.categoryId}",
                expenseDate = expense.expenseDate,
                receiptImagePath = expense.receiptImagePath,
                note = prefs.getString(noteKey(expense.expenseId), "").orEmpty(),
                categoryId = expense.categoryId,
                splitAmounts = splits.associate { it.memberId to it.splitAmount }
            )
        }
    }

    suspend fun expense(tripId: Long, expenseId: Long): ExpenseDraft? =
        expenses(tripId).firstOrNull { it.id == expenseId }

    suspend fun snapshot(tripId: Long): Snapshot = Snapshot(
        trip = trip(tripId),
        members = members(tripId),
        expenses = expenses(tripId),
        settlements = db.settlementTransactionsDao().getSettlementsByTrip(tripId).first(),
        activities = db.tripActivitiesDao().getActivitiesByTrip(tripId).first()
    )

    suspend fun save(tripId: Long, draft: ExpenseDraft): Long {
        require(draft.title.isNotBlank() && draft.amount > 0L)
        require(draft.splitMemberIds.isNotEmpty() && draft.splitMemberIds.distinct().size == draft.splitMemberIds.size)
        val allowed = members(tripId).filter { it.joinStatus == "APPROVED" && it.isActive }.map { it.id }.toSet()
        val before = if (draft.id > 0L) expense(tripId, draft.id) else null
        if (draft.id > 0L) requireNotNull(before) { "Khoản chi không tồn tại trong chuyến đi" }
        val oldIds = before?.splitMemberIds.orEmpty().toSet()
        require(draft.splitMemberIds.all { it in allowed || it in oldIds }) {
            "Chỉ được thêm thành viên APPROVED và đang hoạt động vào phần chia"
        }
        require(draft.payerMemberId in allowed || draft.payerMemberId == before?.payerMemberId) {
            "Người trả tiền phải là thành viên đã duyệt và đang hoạt động"
        }
        require(categories().any { it.categoryId == draft.categoryId }) { "Danh mục không hợp lệ" }
        val now = System.currentTimeMillis()
        val amounts = DebtSimplifier.splitEqually(draft.amount, draft.splitMemberIds)
        val savedId = db.withTransaction {
            val entity = ExpensesEntity(
                expenseId = draft.id,
                tripId = tripId,
                payerMemberId = draft.payerMemberId,
                categoryId = draft.categoryId,
                title = draft.title,
                amount = draft.amount,
                receiptImagePath = draft.receiptImagePath,
                expenseDate = draft.expenseDate,
                splitType = "EQUAL",
                createdAt = if (draft.id > 0L) requireNotNull(db.expensesDao().getExpenseById(draft.id)).createdAt else now,
                updatedAt = now
            )
            val id = if (draft.id > 0L) {
                db.expensesDao().updateExpense(entity)
                draft.id
            } else db.expensesDao().insertExpense(entity)
            db.expenseSplitsDao().deleteSplitsByExpense(id)
            db.expenseSplitsDao().insertSplits(amounts.map { (memberId, amount) ->
                ExpenseSplitsEntity(expenseId = id, memberId = memberId, splitAmount = amount)
            })
            id
        }
        prefs.edit().putString(noteKey(savedId), draft.note).apply()
        return savedId
    }

    data class DeletedExpense(val entity: ExpensesEntity, val splits: List<ExpenseSplitsEntity>, val note: String)

    suspend fun delete(tripId: Long, id: Long): DeletedExpense? {
        val deleted = db.withTransaction {
            val entity = db.expensesDao().getExpenseById(id)?.takeIf { it.tripId == tripId }
                ?: return@withTransaction null
            val splits = db.expenseSplitsDao().getSplitsByExpenseOnce(id)
            db.expensesDao().deleteExpense(id) // ON DELETE CASCADE removes splits atomically
            DeletedExpense(entity, splits, prefs.getString(noteKey(id), "").orEmpty())
        }
        if (deleted != null) prefs.edit().remove(noteKey(id)).apply()
        return deleted
    }

    suspend fun undoDelete(deleted: DeletedExpense) {
        db.withTransaction {
            db.expensesDao().insertExpense(deleted.entity)
            db.expenseSplitsDao().insertSplits(deleted.splits)
        }
        prefs.edit().putString(noteKey(deleted.entity.expenseId), deleted.note).apply()
    }

    data class BankDestination(val bin: String, val account: String, val holderName: String)

    suspend fun bankDestination(tripId: Long, memberId: Long): BankDestination? {
        val member = db.tripMembersDao().getMembersByTrip(tripId).first()
            .firstOrNull { it.tripMemberId == memberId } ?: return null
        val user = db.usersDao().getUserById(member.userId) ?: return null
        val bankBin = user.bankCode ?: return null
        val account = user.bankAccountNo ?: return null
        if (!bankBin.matches(Regex("[0-9]{6}")) || !account.matches(Regex("[0-9A-Za-z]{3,30}"))) return null
        return BankDestination(bankBin, account, user.bankAccountName.orEmpty())
    }

    suspend fun markCompleted(tripId: Long, transaction: DebtSimplifier.DebtTx, qrPayload: String? = null) {
        require(transaction.amount > 0L && transaction.fromMemberId != transaction.toMemberId)
        db.withTransaction {
            val pending = db.settlementTransactionsDao().getSettlementsByTripOnce(tripId)
                .firstOrNull { it.status == "PENDING" && it.fromMemberId == transaction.fromMemberId &&
                    it.toMemberId == transaction.toMemberId && it.amount == transaction.amount }
            if (pending != null) {
                db.settlementTransactionsDao().updateSettlement(pending.copy(
                    status = "COMPLETED",
                    settledAt = System.currentTimeMillis(),
                    paymentMethod = if (qrPayload == null) "MANUAL" else "VIETQR",
                    qrPayload = qrPayload
                ))
            } else {
                db.settlementTransactionsDao().insertSettlement(SettlementTransactionsEntity(
                    tripId = tripId,
                    fromMemberId = transaction.fromMemberId,
                    toMemberId = transaction.toMemberId,
                    amount = transaction.amount,
                    paymentMethod = if (qrPayload == null) "MANUAL" else "VIETQR",
                    qrPayload = qrPayload,
                    status = "COMPLETED",
                    settledAt = System.currentTimeMillis()
                ))
            }
        }
    }

    suspend fun undoSettlement(tripId: Long, settlementId: Long) {
        db.withTransaction {
            val row = requireNotNull(db.settlementTransactionsDao().getSettlementById(settlementId))
            require(row.tripId == tripId && row.status == "COMPLETED")
            db.settlementTransactionsDao().updateSettlement(row.copy(status = "PENDING", settledAt = null))
        }
    }

    private fun noteKey(id: Long) = "expense_note_$id"
}
