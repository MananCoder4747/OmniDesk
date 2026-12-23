package com.omnidesk.app.feature.khata.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omnidesk.app.feature.khata.domain.Expense
import com.omnidesk.app.feature.khata.domain.KhataRepository
import com.omnidesk.app.feature.khata.domain.LedgerEntry
import com.omnidesk.app.feature.khata.domain.LedgerSummary
import com.omnidesk.app.feature.khata.domain.Payment
import com.omnidesk.app.feature.khata.domain.Settlement
import com.omnidesk.app.feature.khata.domain.Trip
import com.omnidesk.app.feature.khata.domain.summarize
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class KhataUiState(
    val entries: List<LedgerEntry> = emptyList(),
    val summary: LedgerSummary = LedgerSummary(),
)

private fun <T> Flow<T>.asState(viewModel: ViewModel, initial: T) =
    stateIn(viewModel.viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

/** The screens already block invalid input; runCatching covers a record changing underneath them. */
private fun ViewModel.write(block: suspend () -> Unit) {
    viewModelScope.launch { runCatching { block() } }
}

@HiltViewModel
class KhataViewModel @Inject constructor(private val repository: KhataRepository) : ViewModel() {
    val ledger = repository.observeEntries()
        .map { KhataUiState(it, summarize(it, LocalDate.now())) }
        .asState(this, KhataUiState())
    val trips = repository.observeTrips().asState(this, emptyList())

    fun saveEntry(entry: LedgerEntry) = write { repository.saveEntry(entry) }
    fun createTrip(name: String, members: List<String>) = write { repository.createTrip(name, members) }
}

@HiltViewModel(assistedFactory = EntryViewModel.Factory::class)
class EntryViewModel @AssistedInject constructor(
    @Assisted private val id: Long,
    private val repository: KhataRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(id: Long): EntryViewModel
    }

    val entry = repository.observeEntry(id).asState(this, null)

    fun save(entry: LedgerEntry) = write { repository.saveEntry(entry) }
    fun addPayment(payment: Payment) = write { repository.addPayment(id, payment) }
    fun deletePayment(paymentId: Long) = write { repository.deletePayment(paymentId) }

    /** Leaves the screen only after the delete finishes, so it cannot be cancelled halfway. */
    fun delete(onDone: () -> Unit) = write {
        repository.deleteEntry(id)
        onDone()
    }
}

@HiltViewModel(assistedFactory = TripViewModel.Factory::class)
class TripViewModel @AssistedInject constructor(
    @Assisted private val id: Long,
    private val repository: KhataRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(id: Long): TripViewModel
    }

    val trip = repository.observeTrip(id).asState<Trip?>(this, null)

    fun addExpense(expense: Expense) = write { repository.addExpense(id, expense) }
    fun deleteExpense(expenseId: Long) = write { repository.deleteExpense(expenseId) }
    fun addMember(name: String) = write { repository.addMember(id, name) }

    fun markPaid(settlement: Settlement, title: String) = addExpense(
        Expense(
            title = title,
            amountMinor = settlement.amountMinor,
            paidById = settlement.fromId,
            date = LocalDate.now(),
            shares = mapOf(settlement.toId to settlement.amountMinor),
            isSettlement = true,
        )
    )

    fun delete(onDone: () -> Unit) = write {
        repository.deleteTrip(id)
        onDone()
    }
}
