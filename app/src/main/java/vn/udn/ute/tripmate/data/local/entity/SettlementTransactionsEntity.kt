package vn.udn.ute.tripmate.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "settlement_transactions",
    foreignKeys = [
        ForeignKey(
            entity = TripsEntity::class,
            parentColumns = ["trip_id"],
            childColumns = ["trip_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TripMembersEntity::class,
            parentColumns = ["trip_member_id"],
            childColumns = ["from_member_id"],
            onDelete = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = TripMembersEntity::class,
            parentColumns = ["trip_member_id"],
            childColumns = ["to_member_id"],
            onDelete = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(value = ["trip_id"]),
        Index(value = ["from_member_id"]),
        Index(value = ["to_member_id"])
    ]
)
data class SettlementTransactionsEntity(

    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "settlement_id")
    val settlementId: Long = 0,

    @ColumnInfo(name = "trip_id")
    val tripId: Long,

    @ColumnInfo(name = "from_member_id")
    val fromMemberId: Long,

    @ColumnInfo(name = "to_member_id")
    val toMemberId: Long,

    @ColumnInfo(name = "amount")
    val amount: Long,

    @ColumnInfo(name = "payment_method")
    val paymentMethod: String = "VIETQR",

    @ColumnInfo(name = "qr_payload")
    val qrPayload: String? = null,

    @ColumnInfo(name = "status")
    val status: String = "PENDING",

    @ColumnInfo(name = "settled_at")
    val settledAt: Long? = null
)
