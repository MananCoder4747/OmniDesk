package com.omnidesk.app.feature.khata.data

import com.omnidesk.app.feature.khata.domain.Expense
import com.omnidesk.app.feature.khata.domain.KhataRepository
import com.omnidesk.app.feature.khata.domain.LedgerEntry
import com.omnidesk.app.feature.khata.domain.Member
import com.omnidesk.app.feature.khata.domain.Payment
import com.omnidesk.app.feature.khata.domain.Trip
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class KhataRepositoryImpl @Inject constructor(private val dao: KhataDao) : KhataRepository {

    override fun observeEntries(): Flow<List<LedgerEntry>> =
        dao.observeEntries().map { list -> list.map { it.toDomain() } }

    override fun observeEntry(id: Long): Flow<LedgerEntry?> = dao.observeEntry(id).map { it?.toDomain() }

    override suspend fun saveEntry(entry: LedgerEntry) = dao.saveEntryChecked(
        LedgerEntryEntity(
            id = entry.id,
            person = entry.person,
            type = entry.type,
            amountMinor = entry.amountMinor,
            dateEpochDay = entry.date.toEpochDay(),
            dueEpochDay = entry.dueDate?.toEpochDay(),
            note = entry.note,
        )
    )

    override suspend fun deleteEntry(id: Long) = dao.deleteEntry(id)

    override suspend fun addPayment(entryId: Long, payment: Payment) = dao.addPaymentChecked(
        PaymentEntity(
            entryId = entryId,
            amountMinor = payment.amountMinor,
            dateEpochDay = payment.date.toEpochDay(),
            note = payment.note,
        )
    )

    override suspend fun deletePayment(paymentId: Long) = dao.deletePayment(paymentId)

    override fun observeTrips(): Flow<List<Trip>> =
        dao.observeTrips().map { list -> list.map { it.toDomain() } }

    override fun observeTrip(id: Long): Flow<Trip?> = dao.observeTrip(id).map { it?.toDomain() }

    override suspend fun createTrip(name: String, memberNames: List<String>) =
        dao.createTrip(TripEntity(name = name, createdEpochDay = LocalDate.now().toEpochDay()), memberNames)

    override suspend fun deleteTrip(id: Long) = dao.deleteTrip(id)

    override suspend fun addMember(tripId: Long, name: String) =
        dao.insertMember(MemberEntity(tripId = tripId, name = name))

    override suspend fun addExpense(tripId: Long, expense: Expense) = dao.addExpenseWithShares(
        ExpenseEntity(
            id = expense.id,
            tripId = tripId,
            title = expense.title,
            amountMinor = expense.amountMinor,
            paidById = expense.paidById,
            dateEpochDay = expense.date.toEpochDay(),
            isSettlement = expense.isSettlement,
        ),
        expense.shares,
    )

    override suspend fun deleteExpense(expenseId: Long) = dao.deleteExpense(expenseId)
}

private fun EntryWithPayments.toDomain() = LedgerEntry(
    id = entry.id,
    person = entry.person,
    type = entry.type,
    amountMinor = entry.amountMinor,
    date = LocalDate.ofEpochDay(entry.dateEpochDay),
    dueDate = entry.dueEpochDay?.let(LocalDate::ofEpochDay),
    note = entry.note,
    payments = payments
        .sortedByDescending { it.dateEpochDay }
        .map { Payment(it.id, it.amountMinor, LocalDate.ofEpochDay(it.dateEpochDay), it.note) },
)

private fun TripWithDetails.toDomain() = Trip(
    id = trip.id,
    name = trip.name,
    createdOn = LocalDate.ofEpochDay(trip.createdEpochDay),
    members = members.sortedBy { it.id }.map { Member(it.id, it.name) },
    expenses = expenses
        .sortedWith(compareByDescending<ExpenseWithShares> { it.expense.dateEpochDay }.thenByDescending { it.expense.id })
        .map { item ->
            Expense(
                id = item.expense.id,
                title = item.expense.title,
                amountMinor = item.expense.amountMinor,
                paidById = item.expense.paidById,
                date = LocalDate.ofEpochDay(item.expense.dateEpochDay),
                shares = item.shares.associate { it.memberId to it.amountMinor },
                isSettlement = item.expense.isSettlement,
            )
        },
)
