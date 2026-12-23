package com.omnidesk.app.feature.khata.data

import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import androidx.room3.Relation
import com.omnidesk.app.feature.khata.domain.LedgerType

@Entity(tableName = "ledger_entries")
data class LedgerEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val person: String,
    val type: LedgerType,
    val amountMinor: Long,
    val dateEpochDay: Long,
    val dueEpochDay: Long?,
    val note: String,
)

@Entity(
    tableName = "payments",
    foreignKeys = [ForeignKey(
        entity = LedgerEntryEntity::class,
        parentColumns = ["id"], childColumns = ["entryId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("entryId")],
)
data class PaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entryId: Long,
    val amountMinor: Long,
    val dateEpochDay: Long,
    val note: String,
)

@Entity(tableName = "trips")
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdEpochDay: Long,
)

@Entity(
    tableName = "trip_members",
    foreignKeys = [ForeignKey(
        entity = TripEntity::class,
        parentColumns = ["id"], childColumns = ["tripId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("tripId")],
)
data class MemberEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tripId: Long,
    val name: String,
)

@Entity(
    tableName = "trip_expenses",
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["id"], childColumns = ["tripId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = MemberEntity::class,
            parentColumns = ["id"], childColumns = ["paidById"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("tripId"), Index("paidById")],
)
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tripId: Long,
    val title: String,
    val amountMinor: Long,
    val paidById: Long,
    val dateEpochDay: Long,
    val isSettlement: Boolean,
)

@Entity(
    tableName = "expense_shares",
    primaryKeys = ["expenseId", "memberId"],
    foreignKeys = [
        ForeignKey(
            entity = ExpenseEntity::class,
            parentColumns = ["id"], childColumns = ["expenseId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = MemberEntity::class,
            parentColumns = ["id"], childColumns = ["memberId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("memberId")],
)
data class ShareEntity(
    val expenseId: Long,
    val memberId: Long,
    val amountMinor: Long,
)

data class EntryWithPayments(
    @Embedded val entry: LedgerEntryEntity,
    @Relation(parentColumns = ["id"], entityColumns = ["entryId"])
    val payments: List<PaymentEntity>,
)

data class ExpenseWithShares(
    @Embedded val expense: ExpenseEntity,
    @Relation(parentColumns = ["id"], entityColumns = ["expenseId"])
    val shares: List<ShareEntity>,
)

data class TripWithDetails(
    @Embedded val trip: TripEntity,
    @Relation(parentColumns = ["id"], entityColumns = ["tripId"])
    val members: List<MemberEntity>,
    @Relation(entity = ExpenseEntity::class, parentColumns = ["id"], entityColumns = ["tripId"])
    val expenses: List<ExpenseWithShares>,
)
