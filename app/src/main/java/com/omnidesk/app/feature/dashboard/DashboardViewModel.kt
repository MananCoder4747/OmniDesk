package com.omnidesk.app.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omnidesk.app.feature.khata.domain.KhataRepository
import com.omnidesk.app.feature.khata.domain.summarize
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Money is kept in minor units (paise, cents) to avoid floating point errors. */
data class DashboardUiState(
    val toReceiveMinor: Long = 0,
    val toPayMinor: Long = 0,
    val overdueCount: Int = 0,
    val openCount: Int = 0,
)

@HiltViewModel
class DashboardViewModel @Inject constructor(repository: KhataRepository) : ViewModel() {
    val state: StateFlow<DashboardUiState> = repository.observeEntries()
        .map { entries ->
            val summary = summarize(entries, LocalDate.now())
            DashboardUiState(
                toReceiveMinor = summary.toReceiveMinor,
                toPayMinor = summary.toPayMinor,
                overdueCount = summary.overdueCount,
                openCount = entries.count { !it.isSettled },
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())
}
