package com.omnidesk.app.feature.khata.domain

import java.time.LocalDate

enum class LedgerType { LENT, BORROWED }

data class Payment(
    val id: Long = 0,
    val amountMinor: Long,
    val date: LocalDate,
    val note: String = "",
)

data class LedgerEntry(
    val id: Long = 0,
    val person: String,
    val type: LedgerType,
    val amountMinor: Long,
    val date: LocalDate,
    val dueDate: LocalDate? = null,
    val note: String = "",
    val payments: List<Payment> = emptyList(),
) {
    val paidMinor: Long get() = payments.sumOf { it.amountMinor }
    val outstandingMinor: Long get() = (amountMinor - paidMinor).coerceAtLeast(0)
    val isSettled: Boolean get() = outstandingMinor == 0L
    fun isOverdue(today: LocalDate): Boolean = !isSettled && dueDate != null && dueDate.isBefore(today)
}

data class LedgerSummary(
    val toReceiveMinor: Long = 0,
    val toPayMinor: Long = 0,
    val overdueCount: Int = 0,
) {
    val netMinor: Long get() = toReceiveMinor - toPayMinor
}

data class Member(val id: Long, val name: String)

data class Expense(
    val id: Long = 0,
    val title: String,
    val amountMinor: Long,
    val paidById: Long,
    val date: LocalDate,
    /** Member id to the part of the amount that member owes. */
    val shares: Map<Long, Long>,
    /** True for a repayment between members, which is not trip spending. */
    val isSettlement: Boolean = false,
)

data class Trip(
    val id: Long,
    val name: String,
    val createdOn: LocalDate,
    val members: List<Member>,
    val expenses: List<Expense>,
) {
    val totalSpentMinor: Long get() = expenses.filterNot { it.isSettlement }.sumOf { it.amountMinor }
}

data class Settlement(val fromId: Long, val toId: Long, val amountMinor: Long)
