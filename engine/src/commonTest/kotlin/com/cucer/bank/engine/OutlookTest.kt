package com.cucer.bank.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/** The answers about the future: that the fast way of working them out is right, and that they make sense. */
class OutlookTest {
    private val today = LocalDate(2026, 12, 26)
    private val recurring = listOf(
        Recurring(15, "Salary", 3400.euros),
        Recurring(1, "Rent", -(1150.euros)),
        Recurring(5, "Loan", -(240.euros)),
    )
    private val spending = Spending(43.euros, surprises = true)
    private val luck = Luck.draw(count = 400)
    private val walks = Walks.simulate(today, recurring, spending, luck)
    private val balance = 3000.euros
    private val outlook = Outlook(walks, balance)

    /** The definition, spelled out: walk every day of every future. */
    private fun slowRisk(amount: Cents, day: Int): Double = (0 until walks.count).count { future ->
        (0..walks.days).any { balance.value + walks[future, it] - (if (it >= day) amount.value else 0) < 0 }
    } / walks.count.toDouble()

    /** The app uses a shortcut to answer while a finger moves. It must give exactly what the slow way gives. */
    @Test fun shortcutAgreesWithTheDefinition() {
        for (day in listOf(0, 1, 20, 21, 80, outlook.lastDay)) {
            for (euros in listOf(0, 300, 900, 2000, 5000)) {
                assertEquals(slowRisk(euros.euros, day), outlook.risk(euros.euros, day), "€$euros on day $day")
            }
        }
    }

    /** A payment has the same effect whether it is only tried or already promised. */
    @Test fun aScheduledPaymentEqualsTryingIt() {
        val amount = 700.euros
        val scheduled = Outlook(walks, balance, listOf(Scheduled(outlook.date(40), "Lens", amount)))
        assertEquals(outlook.risk(amount, 40), scheduled.risk())
        assertEquals(outlook.balance(7, 39), scheduled.balance(7, 39))
        assertEquals(outlook.balance(7, 40) - amount, scheduled.balance(7, 40))
    }

    /** A larger payment can only raise the risk or leave it. */
    @Test fun payingMoreIsNeverSafer() {
        val risks = (0..3000 step 100).map { outlook.risk(it.euros, 10) }
        assertEquals(risks.sorted(), risks)
    }

    /** "Free to spend" is still fine, and one cent more is not. */
    @Test fun freeToSpendIsTheExactEdge() {
        val free = outlook.freeToSpend()
        assertTrue(free > Cents.Zero)
        assertTrue(outlook.risk(free) <= Outlook.ACCEPTED_RISK)
        assertTrue(outlook.risk(free + Cents(1)) > Outlook.ACCEPTED_RISK)
        assertEquals(Cents.Zero, Outlook(walks, Cents.Zero).freeToSpend())
    }

    /** The proposed day is within the accepted risk, and no earlier day is. */
    @Test fun firstGoodDayIsGoodAndFirst() {
        val amount = outlook.freeToSpend() + 200.euros
        val day = assertNotNull(outlook.firstGoodDay(amount))
        assertTrue(day > 0)
        assertTrue(outlook.risk(amount, day) <= Outlook.ACCEPTED_RISK)
        assertTrue((0 until day).all { outlook.risk(amount, it) > Outlook.ACCEPTED_RISK })
        assertNull(outlook.firstGoodDay(100_000.euros))
    }

    /** Everybody with the same plan sees the same futures, and another seed gives others. */
    @Test fun sameSeedSameFutures() {
        val again = Walks.simulate(today, recurring, spending, Luck.draw(count = 400))
        val other = Walks.simulate(today, recurring, spending, Luck.draw(count = 400, seed = 2))
        assertTrue((0 until 400).all { again[it, 150] == walks[it, 150] })
        assertFalse((0 until 400).all { other[it, 150] == walks[it, 150] })
    }

    /** The figure on the Month tab is what the simulation really takes out on average. */
    @Test fun theMonthlyFigureMatchesTheSimulation() {
        // Whole weeks, so that the share of weekend days is exact.
        val days = 147
        for (each in listOf(Spending(43.euros), Spending(surprises = true), spending)) {
            val futures = Walks.simulate(today, emptyList(), each)
            val perDay = (0 until futures.count).sumOf { -futures[it, days].toDouble() } / futures.count / days
            val perMonth = perDay * Spending.DAYS_PER_MONTH
            assertEquals(each.perMonth.value.toDouble(), perMonth, each.perMonth.value * 0.02, "$each")
        }
    }

    /** Without daily spending there is no chance involved, so all futures are the same. */
    @Test fun anAccountNobodySpendsFromHasOneFuture() {
        val still = Walks.simulate(today, recurring, Spending(), luck)
        assertTrue((0 until 400).all { still[it, 150] == still[0, 150] })
    }

    /** Changing income leaves the bills alone, and the other way round. */
    @Test fun aWhatIfChangesOnlyItsOwnPart() {
        val holding = Holding(Account("Everyday", own = true), spending, recurring)
        assertEquals(holding, WhatIf.None.applyTo(holding))
        val changed = WhatIf(income = -100, bills = 10, spending = -50).applyTo(holding)
        assertEquals(listOf(Recurring(1, "Rent", -(1265.euros)), Recurring(5, "Loan", -(264.euros))), changed.recurring)
        assertEquals(Spending(Cents(2150), surprises = true), changed.spending)
        assertFailsWith<IllegalArgumentException> { WhatIf(bills = -101) }
    }

    /** Less income, dearer bills or more spending can never lower the risk. */
    @Test fun aHarderLifeIsNeverSafer() {
        val holding = Holding(Account("Everyday", own = true), spending, recurring)
        fun risk(whatIf: WhatIf) = whatIf.applyTo(holding).let { Outlook(Walks.simulate(today, it.recurring, it.spending, luck), balance).risk() }
        for (change in listOf<(Int) -> WhatIf>({ WhatIf(income = -it) }, { WhatIf(bills = it) }, { WhatIf(spending = it) })) {
            val risks = (0..100 step 10).map { risk(change(it)) }
            assertEquals(risks.sorted(), risks)
        }
    }

    /** The largest amount a person can type still adds up correctly over all months. */
    @Test fun largeAmountsDoNotOverflow() {
        val huge = Outlook(Walks.simulate(today, listOf(Recurring(1, "Income", Cents.Largest)), Spending(), luck), Cents.Largest)
        assertEquals(0.0, huge.risk())
        assertEquals(Cents(Cents.Largest.value * 6), huge.balance(0, 150))
    }

    /** A rent on the 31st is paid in February too, in leap years a day later. */
    @Test fun monthlyPaymentsReachShortMonths() {
        val last = Recurring(31, "Rent", -(1.euros))
        assertTrue(last.fallsOn(LocalDate(2027, 2, 28)))
        assertFalse(last.fallsOn(LocalDate(2028, 2, 28)))
        assertTrue(last.fallsOn(LocalDate(2028, 2, 29)))
        assertFalse(last.fallsOn(LocalDate(2027, 1, 30)))
    }

    /** A fee every three months moves in four months of the year, and a yearly bill in one. */
    @Test fun rarerItemsSkipTheOtherMonths() {
        fun months(item: Recurring) = (1..12).filter { item.fallsOn(LocalDate(2027, it, 15)) }
        assertEquals(listOf(2, 5, 8, 11), months(Recurring(15, "Fee", -(1.euros), every = 3, month = 11)))
        assertEquals(listOf(4), months(Recurring(15, "Insurance", -(1.euros), every = 12, month = 4)))
        assertEquals(LocalDate(2028, 4, 15), Recurring(15, "Insurance", -(1.euros), every = 12, month = 4).next(LocalDate(2027, 4, 15)))
        assertFailsWith<IllegalArgumentException> { Recurring(1, "Odd", 1.euros, every = 5) }
    }
}
