package com.omnidesk.app.feature.khata.domain

import com.omnidesk.app.core.money.formatMoney

/** Positive [netMinor] means this person owes me. */
data class PersonBalance(val name: String, val netMinor: Long, val openCount: Int)

fun byPerson(entries: List<LedgerEntry>): List<PersonBalance> =
    entries.filterNot { it.isSettled }
        .groupBy { it.person.trim().lowercase() }
        .map { (_, list) ->
            val net = list.sumOf { if (it.type == LedgerType.LENT) it.outstandingMinor else -it.outstandingMinor }
            PersonBalance(list.first().person.trim(), net, list.size)
        }
        .sortedByDescending { kotlin.math.abs(it.netMinor) }

fun reminderText(entry: LedgerEntry): String {
    val due = entry.dueDate?.let { " (due ${it.dayOfMonth}/${it.monthValue}/${it.year})" }.orEmpty()
    return if (entry.type == LedgerType.LENT) {
        "Hi ${entry.person}, a friendly reminder: ${formatMoney(entry.outstandingMinor)} is pending$due. Thank you!"
    } else {
        "Hi ${entry.person}, I still owe you ${formatMoney(entry.outstandingMinor)}$due."
    }
}

/** Quotes every field and defuses text that a spreadsheet would run as a formula. */
private fun csvField(text: String): String {
    val safe = if (text.firstOrNull() in listOf('=', '+', '-', '@')) "'$text" else text
    return "\"${safe.replace("\"", "\"\"")}\""
}

fun ledgerCsv(entries: List<LedgerEntry>): String =
    "Person,Type,Date,Due date,Amount (INR),Paid (INR),Balance (INR),Note\r\n" +
        entries.joinToString("") { e ->
            fun rupees(minor: Long) = java.math.BigDecimal.valueOf(minor, 2).toPlainString()
            listOf(
                csvField(e.person), if (e.type == LedgerType.LENT) "Lent" else "Borrowed",
                e.date.toString(), e.dueDate?.toString().orEmpty(),
                rupees(e.amountMinor), rupees(e.paidMinor), rupees(e.outstandingMinor), csvField(e.note),
            ).joinToString(",") + "\r\n"
        }

fun tripReport(trip: Trip): String = buildString {
    val names = trip.members.associate { it.id to it.name }
    appendLine("${trip.name}: total ${formatMoney(trip.totalSpentMinor)}")
    appendLine()
    trip.expenses.filterNot { it.isSettlement }.forEach {
        appendLine("• ${it.title}: ${formatMoney(it.amountMinor)} (paid by ${names[it.paidById].orEmpty()})")
    }
    appendLine()
    val plan = settleUp(netBalances(trip.members, trip.expenses))
    if (plan.isEmpty()) appendLine("All settled.")
    plan.forEach { appendLine("${names[it.fromId]} pays ${names[it.toId]} ${formatMoney(it.amountMinor)}") }
}
