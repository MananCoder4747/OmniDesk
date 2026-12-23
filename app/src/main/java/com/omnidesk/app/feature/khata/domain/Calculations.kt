package com.omnidesk.app.feature.khata.domain

import java.time.LocalDate

fun summarize(entries: List<LedgerEntry>, today: LocalDate): LedgerSummary = LedgerSummary(
    toReceiveMinor = entries.filter { it.type == LedgerType.LENT }.sumOf { it.outstandingMinor },
    toPayMinor = entries.filter { it.type == LedgerType.BORROWED }.sumOf { it.outstandingMinor },
    overdueCount = entries.count { it.isOverdue(today) },
)

/** Splits exactly: leftover minor units go one each to the first members. */
fun splitEqually(amountMinor: Long, memberIds: List<Long>): Map<Long, Long> {
    require(memberIds.isNotEmpty()) { "Choose at least one member" }
    val base = amountMinor / memberIds.size
    val remainder = (amountMinor % memberIds.size).toInt()
    return memberIds.mapIndexed { i, id -> id to base + if (i < remainder) 1L else 0L }.toMap()
}

/** Positive means the group owes this member; negative means the member owes the group. */
fun netBalances(members: List<Member>, expenses: List<Expense>): Map<Long, Long> {
    val balances = members.associate { it.id to 0L }.toMutableMap()
    for (expense in expenses) {
        balances.merge(expense.paidById, expense.amountMinor, Long::plus)
        for ((memberId, share) in expense.shares) balances.merge(memberId, -share, Long::plus)
    }
    return balances
}

/** Greedy matching of the biggest debtor with the biggest creditor: at most members - 1 payments. */
fun settleUp(balances: Map<Long, Long>): List<Settlement> {
    val remaining = balances.toMutableMap()
    val result = mutableListOf<Settlement>()
    while (true) {
        val creditor = remaining.entries.filter { it.value > 0 }.maxByOrNull { it.value } ?: break
        val debtor = remaining.entries.filter { it.value < 0 }.minByOrNull { it.value } ?: break
        val from = debtor.key
        val to = creditor.key
        val amount = minOf(creditor.value, -debtor.value)
        result += Settlement(from, to, amount)
        remaining[from] = remaining.getValue(from) + amount
        remaining[to] = remaining.getValue(to) - amount
    }
    return result
}
