package vn.udn.ute.tripmate.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "expense_splits",
    foreignKeys = [
        ForeignKey(
            entity = ExpensesEntity::class,
            parentColumns = ["expense_id"],
            childColumns = ["expense_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TripMembersEntity::class,
            parentColumns = ["trip_member_id"],
            childColumns = ["member_id"],
            onDelete = ForeignKey.NO_ACTION,
        ),
    ],
    indices = [
        Index(value = ["expense_id", "member_id"], unique = true),
        Index(value = ["expense_id"]),
        Index(value = ["member_id"]),
    ],
)
data class ExpenseSplitsEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "split_id")
    val splitId: Long = 0,
    @ColumnInfo(name = "expense_id")
    val expenseId: Long,
    @ColumnInfo(name = "member_id")
    val memberId: Long,
    @ColumnInfo(name = "split_amount")
    val splitAmount: Long,
)
