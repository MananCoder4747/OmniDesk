package com.omnidesk.app.feature.calendar.presentation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omnidesk.app.feature.calendar.data.CalendarDao
import com.omnidesk.app.feature.calendar.data.EventEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class CalendarViewModel @Inject constructor(private val dao: CalendarDao) : ViewModel() {
    var month by mutableStateOf(YearMonth.now())
        private set
    var selectedDate by mutableStateOf(LocalDate.now())
        private set

    @OptIn(ExperimentalCoroutinesApi::class)
    val eventDays = kotlinx.coroutines.flow.MutableStateFlow(month)
        .flatMapLatest { ym ->
            val from = ym.atDay(1).minusDays(7).toEpochDay()
            val to = ym.atEndOfMonth().plusDays(7).toEpochDay()
            dao.daysWithEvents(from, to).map { it.toSet() }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val dayEvents = kotlinx.coroutines.flow.MutableStateFlow(selectedDate.toEpochDay())
        .flatMapLatest { dao.observeDay(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun previousMonth() {
        month = month.minusMonths(1)
    }

    fun nextMonth() {
        month = month.plusMonths(1)
    }

    fun selectDate(date: LocalDate) {
        selectedDate = date
        if (date.month != month.month || date.year != month.year) {
            month = YearMonth.of(date.year, date.month)
        }
    }

    fun goToToday() {
        val today = LocalDate.now()
        month = YearMonth.of(today.year, today.month)
        selectedDate = today
    }

    fun addEvent(event: EventEntity) {
        viewModelScope.launch { dao.insert(event) }
    }

    fun updateEvent(event: EventEntity) {
        viewModelScope.launch { dao.update(event) }
    }

    fun deleteEvent(id: Long) {
        viewModelScope.launch { dao.delete(id) }
    }
}
