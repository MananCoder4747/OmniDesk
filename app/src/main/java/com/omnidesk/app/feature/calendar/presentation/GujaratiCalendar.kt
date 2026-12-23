package com.omnidesk.app.feature.calendar.presentation

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth

/** Gujarati month names (Gregorian months, not Vikram Samvat). */
val GUJARATI_MONTHS = mapOf(
    Month.JANUARY to "જાન્યુઆરી",
    Month.FEBRUARY to "ફેબ્રુઆરી",
    Month.MARCH to "માર્ચ",
    Month.APRIL to "એપ્રિલ",
    Month.MAY to "મે",
    Month.JUNE to "જૂન",
    Month.JULY to "જુલાઈ",
    Month.AUGUST to "ઓગસ્ટ",
    Month.SEPTEMBER to "સપ્ટેમ્બર",
    Month.OCTOBER to "ઓક્ટોબર",
    Month.NOVEMBER to "નવેમ્બર",
    Month.DECEMBER to "ડિસેમ્બર",
)

val GUJARATI_DAYS = mapOf(
    DayOfWeek.MONDAY to "સોમ",
    DayOfWeek.TUESDAY to "મંગળ",
    DayOfWeek.WEDNESDAY to "બુધ",
    DayOfWeek.THURSDAY to "ગુરુ",
    DayOfWeek.FRIDAY to "શુક્ર",
    DayOfWeek.SATURDAY to "શનિ",
    DayOfWeek.SUNDAY to "રવિ",
)

val ENGLISH_DAYS = mapOf(
    DayOfWeek.MONDAY to "Mon",
    DayOfWeek.TUESDAY to "Tue",
    DayOfWeek.WEDNESDAY to "Wed",
    DayOfWeek.THURSDAY to "Thu",
    DayOfWeek.FRIDAY to "Fri",
    DayOfWeek.SATURDAY to "Sat",
    DayOfWeek.SUNDAY to "Sun",
)

/** Indian national holidays (fixed dates). */
val HOLIDAYS: Map<Pair<Int, Int>, String> = mapOf(
    (1 to 26) to "Republic Day / પ્રજાસત્તાક દિવસ",
    (8 to 15) to "Independence Day / સ્વતંત્રતા દિવસ",
    (10 to 2) to "Gandhi Jayanti / ગાંધી જયંતી",
    (1 to 1) to "New Year / નવું વર્ષ",
    (5 to 1) to "Gujarat Day / ગુજરાત દિવસ",
    (11 to 1) to "Gujarat Foundation Day",
    (12 to 25) to "Christmas / નાતાલ",
)

fun monthTitle(ym: YearMonth): String {
    val guj = GUJARATI_MONTHS[ym.month] ?: ym.month.name
    val eng = ym.month.name.lowercase().replaceFirstChar { it.uppercase() }
    return "$guj / $eng ${ym.year}"
}

data class CalendarDay(
    val date: LocalDate,
    val isCurrentMonth: Boolean,
    val isToday: Boolean,
    val holiday: String?,
    val hasEvents: Boolean,
)

fun monthGrid(ym: YearMonth, today: LocalDate, eventDays: Set<Long>): List<CalendarDay> {
    val first = ym.atDay(1)
    // Start from Monday
    val startOffset = (first.dayOfWeek.value - DayOfWeek.MONDAY.value + 7) % 7
    val start = first.minusDays(startOffset.toLong())
    return (0 until 42).map { i ->
        val date = start.plusDays(i.toLong())
        CalendarDay(
            date = date,
            isCurrentMonth = date.month == ym.month,
            isToday = date == today,
            holiday = HOLIDAYS[date.monthValue to date.dayOfMonth],
            hasEvents = date.toEpochDay() in eventDays,
        )
    }
}
