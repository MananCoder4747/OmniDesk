package com.omnidesk.app.feature.khata.domain

import kotlinx.coroutines.flow.Flow

interface KhataRepository {
    fun observeEntries(): Flow<List<LedgerEntry>>
    fun observeEntry(id: Long): Flow<LedgerEntry?>
    suspend fun saveEntry(entry: LedgerEntry)
    suspend fun deleteEntry(id: Long)
    suspend fun addPayment(entryId: Long, payment: Payment)
    suspend fun deletePayment(paymentId: Long)

    fun observeTrips(): Flow<List<Trip>>
    fun observeTrip(id: Long): Flow<Trip?>
    suspend fun createTrip(name: String, memberNames: List<String>)
    suspend fun deleteTrip(id: Long)
    suspend fun addMember(tripId: Long, name: String)
    suspend fun addExpense(tripId: Long, expense: Expense)
    suspend fun deleteExpense(expenseId: Long)
}
