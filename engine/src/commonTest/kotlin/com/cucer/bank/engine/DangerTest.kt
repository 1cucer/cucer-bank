package com.cucer.bank.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

class DangerTest {
    private val today = LocalDate(2026, 12, 28)
    private val account = Account("Everyday", own = true)
    private val luck = Luck.draw(count = 300)
    private fun bank(holding: Holding, balance: Cents) = Bank(today, listOf(holding)).setBalance(account, balance)

    /** Without any chance in it, the day of the danger is the day of the bill. */
    @Test fun theWarningNamesTheDay() {
        val danger = assertNotNull(Danger.of(bank(Holding(account, recurring = listOf(Recurring(10, "Rent", -(800.euros)))), 700.euros), account, luck))
        assertEquals(LocalDate(2027, 1, 10), today.plus(danger.day, DateTimeUnit.DAY))
        assertEquals(1.0, danger.risk)
        assertEquals(emptyList(), danger.remedies, "one account, no spending and no income: nothing helps")
    }

    /** A bill that comes just before the pay is the classic case, and moving it is all it takes. */
    @Test fun aBillBeforeThePayIsMovedBehindIt() {
        val plan = Holding(account, recurring = listOf(Recurring(20, "Pay", 2000.euros), Recurring(18, "Rent", -(900.euros))))
        val danger = assertNotNull(Danger.of(bank(plan, 100.euros), account, luck))
        assertEquals(listOf(Remedy.Shift(plan.recurring.last(), 21, 0.0)), danger.remedies)
    }

    /** The proposed cut is the smallest that is enough, in steps of five percent. */
    @Test fun nobodyIsAskedToSaveMoreThanNeeded() {
        val plan = Holding(account, Spending(40.euros), listOf(Recurring(1, "Pay", 1200.euros)))
        val bank = bank(plan, 900.euros)
        val cut = assertNotNull(Danger.of(bank, account, luck)).remedies.filterIsInstance<Remedy.SpendLess>().single()
        fun riskAt(percent: Int) = Danger.of(bank.plan(account) { it.copy(spending = Spending(Cents(4000L * (100 - percent) / 100))) }, account, luck)?.risk ?: 0.0
        assertTrue(riskAt(cut.percent) <= Outlook.ACCEPTED_RISK, "$cut")
        assertTrue(riskAt(cut.percent - 5) > Outlook.ACCEPTED_RISK, "$cut")
    }

    /** The most useful step stands first. */
    @Test fun remediesAreInTheOrderOfTheirHelp() {
        val plan = Holding(account, Spending(45.euros), listOf(Recurring(20, "Pay", 2500.euros), Recurring(18, "Rent", -(1100.euros))))
        val bank = bank(plan, 1200.euros).open("Reserve", 9000.euros)
        val risks = assertNotNull(Danger.of(bank, account, luck)).remedies.map { it.risk }
        assertTrue(risks.size > 1, "$risks")
        assertEquals(risks.sorted(), risks)
    }
}
