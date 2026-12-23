package com.omnidesk.app

import com.omnidesk.app.core.money.parseMoney
import com.omnidesk.app.core.money.toInputText
import com.omnidesk.app.feature.khata.domain.*
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KhataLogicTest {
    private val today = LocalDate.of(2026, 12, 23)

    @Test fun parsesMoney() {
        assertEquals(125050L, parseMoney("1,250.50", '.'))
        assertEquals(125050L, parseMoney("1.250,50", ','))
        assertEquals(50L, parseMoney(".5", '.'))
        listOf("", "0", "-5", "1.234", "abc", "1e5", "10000000000").forEach { assertNull(it, parseMoney(it, '.')) }
        assertEquals("12,30", toInputText(1230, ','))
    }

    @Test fun partialPaymentsAndSummary() {
        val lent = LedgerEntry(
            person = "A", type = LedgerType.LENT, amountMinor = 1000, date = today,
            dueDate = today.minusDays(1), payments = listOf(Payment(amountMinor = 400, date = today)),
        )
        val borrowed = LedgerEntry(person = "B", type = LedgerType.BORROWED, amountMinor = 250, date = today, dueDate = today)
        assertEquals(LedgerSummary(600, 250, 1), summarize(listOf(lent, borrowed), today))
        val cleared = lent.copy(payments = listOf(Payment(amountMinor = 1000, date = today)))
        assertTrue(cleared.isSettled && !cleared.isOverdue(today))
    }

    @Test fun splitKeepsEveryPaisa() {
        assertEquals(mapOf(1L to 34L, 2L to 33L, 3L to 33L), splitEqually(100, listOf(1, 2, 3)))
    }

    @Test fun settlingClearsAllBalances() {
        val random = java.util.Random(7)
        repeat(500) {
            val members = (1L..(2L + random.nextInt(7))).map { Member(it, "m$it") }
            val expenses = List(1 + random.nextInt(10)) {
                val amount = 1L + random.nextInt(100_000)
                val sharing = members.map { it.id }.shuffled(random).take(1 + random.nextInt(members.size))
                Expense(title = "e", amountMinor = amount, paidById = members.random().id, date = today,
                    shares = splitEqually(amount, sharing))
            }
            val balances = netBalances(members, expenses)
            assertEquals(0L, balances.values.sum())
            val plan = settleUp(balances)
            assertTrue(plan.size < members.size)
            val repayments = plan.map {
                Expense(title = "s", amountMinor = it.amountMinor, paidById = it.fromId, date = today,
                    shares = mapOf(it.toId to it.amountMinor), isSettlement = true)
            }
            assertTrue(netBalances(members, expenses + repayments).values.all { it == 0L })
        }
    }
}
