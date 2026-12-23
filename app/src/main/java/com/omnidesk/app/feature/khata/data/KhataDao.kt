package com.omnidesk.app.feature.khata.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface KhataDao {
    @Transaction
    @Query("SELECT * FROM ledger_entries ORDER BY dateEpochDay DESC, id DESC")
    fun observeEntries(): Flow<List<EntryWithPayments>>

    @Transaction
    @Query("SELECT * FROM ledger_entries WHERE id = :id")
    fun observeEntry(id: Long): Flow<EntryWithPayments?>

    @Upsert
    suspend fun upsertEntry(entry: LedgerEntryEntity)

    @Query("DELETE FROM ledger_entries WHERE id = :id")
    suspend fun deleteEntry(id: Long)

    @Query("SELECT amountMinor FROM ledger_entries WHERE id = :entryId")
    suspend fun entryAmount(entryId: Long): Long?

    @Query("SELECT COALESCE(SUM(amountMinor), 0) FROM payments WHERE entryId = :entryId")
    suspend fun paidTotal(entryId: Long): Long

    @Insert
    suspend fun insertPayment(payment: PaymentEntity)

    @Query("DELETE FROM payments WHERE id = :id")
    suspend fun deletePayment(id: Long)

    /** Checks and writes in one transaction, so an entry can never be overpaid. */
    @Transaction
    suspend fun addPaymentChecked(payment: PaymentEntity) {
        val amount = requireNotNull(entryAmount(payment.entryId)) { "Entry no longer exists" }
        require(payment.amountMinor in 1..amount - paidTotal(payment.entryId)) { "Payment exceeds balance" }
        insertPayment(payment)
    }

    /** An edit may not lower the amount below what has already been paid. */
    @Transaction
    suspend fun saveEntryChecked(entry: LedgerEntryEntity) {
        require(entry.amountMinor >= paidTotal(entry.id)) { "Amount is less than already paid" }
        upsertEntry(entry)
    }

    @Transaction
    @Query("SELECT * FROM trips ORDER BY createdEpochDay DESC, id DESC")
    fun observeTrips(): Flow<List<TripWithDetails>>

    @Transaction
    @Query("SELECT * FROM trips WHERE id = :id")
    fun observeTrip(id: Long): Flow<TripWithDetails?>

    @Insert
    suspend fun insertTrip(trip: TripEntity): Long

    @Insert
    suspend fun insertMember(member: MemberEntity)

    @Insert
    suspend fun insertExpense(expense: ExpenseEntity): Long

    @Insert
    suspend fun insertShares(shares: List<ShareEntity>)

    @Query("DELETE FROM trips WHERE id = :id")
    suspend fun deleteTrip(id: Long)

    @Query("DELETE FROM trip_expenses WHERE id = :id")
    suspend fun deleteExpense(id: Long)

    @Transaction
    suspend fun createTrip(trip: TripEntity, memberNames: List<String>) {
        val tripId = insertTrip(trip)
        memberNames.forEach { insertMember(MemberEntity(tripId = tripId, name = it)) }
    }

    @Transaction
    suspend fun addExpenseWithShares(expense: ExpenseEntity, shares: Map<Long, Long>) {
        if (expense.id != 0L) deleteExpense(expense.id)
        val expenseId = insertExpense(expense)
        insertShares(shares.map { (memberId, amount) -> ShareEntity(expenseId, memberId, amount) })
    }
}
