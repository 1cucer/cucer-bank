package com.cucer.bank.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

class WalksTest {
    private val today = LocalDate(2026, 12, 28)
    private val luck = Luck.draw(days = 60, count = 400)

    /** Where nothing is spent there is nothing to guess, and every future is the plan itself. */
    @Test fun withoutSpendingAllFuturesAreThePlan() {
        val walks = Walks.simulate(today, listOf(Recurring(1, "Pay", 100.euros), Recurring(5, "Rent", -(40.euros))), Spending(), luck)
        for (future in 0 until walks.count) {
            assertEquals(0, walks[future, 3], "31 December")
            assertEquals(10_000, walks[future, 4])
            assertEquals(6_000, walks[future, 8])
        }
    }

    /** The same luck under a dearer life never leaves more money, on any day of any future. */
    @Test fun spendingMoreNeverLeavesMore() {
        val little = Walks.simulate(today, emptyList(), Spending(20.euros), luck)
        val much = Walks.simulate(today, emptyList(), Spending(21.euros), luck)
        for (future in 0 until luck.count) for (day in 1..luck.days) assertTrue(much[future, day] < little[future, day])
    }

    /** Money that is only spent can only become less. */
    @Test fun spendingNeverBringsMoney() {
        val walks = Walks.simulate(today, emptyList(), Spending(20.euros, surprises = true), luck)
        for (future in 0 until luck.count) for (day in 1..luck.days) assertTrue(walks[future, day] <= walks[future, day - 1])
    }

    @Test fun aDayIsSortedWithoutLosingAFuture() {
        val walks = Walks.simulate(today, emptyList(), Spending(20.euros), luck)
        val sorted = walks.sorted(30).toList()
        assertEquals(sorted.sorted(), sorted)
        assertEquals((0 until luck.count).map { walks[it, 30] }.sorted(), sorted)
    }

    /** Once learned, a person's own days are repeated: whoever only spends at weekends does so in every future. */
    @Test fun aLearnedLifeKeepsItsWeekdays() {
        val rhythm = Rhythm(weekdays = listOf(0, 0, 0), weekends = listOf(5000, 7000), unseen = 0.0)
        val walks = Walks.simulate(today, emptyList(), Spending(Cents(rhythm.average.toLong()), rhythm = rhythm), Luck.draw(days = 60, count = 50))
        val quiet = (1..60).filter { !today.plus(it, DateTimeUnit.DAY).isWeekend() }
        // A rare surprise may fall on any day; everything else falls on weekends.
        val spent = quiet.sumOf { day -> (0 until 50).count { walks[it, day] != walks[it, day - 1] } }
        assertTrue(spent < quiet.size * 50 * 0.03, "$spent")
        val weekend = (1..60).first { today.plus(it, DateTimeUnit.DAY).isWeekend() }
        assertTrue((0 until 50).all { walks[it, weekend] < walks[it, weekend - 1] })
    }

    /** A short acquaintance leaves more doubt than a long one with the same days. */
    @Test fun doubtShrinksWithTime() {
        fun known(weeks: Int) = Rhythm(List(weeks) { listOf(1000L, 2000, 2500, 3000, 9000) }.flatten().sorted(), List(weeks) { listOf(4000L, 8000) }.flatten().sorted())
        assertTrue(known(6).doubt > known(26).doubt && known(26).doubt > known(52).doubt)
        assertEquals(known(6).average, known(52).average, 0.001)
    }

    @Test fun impossibleLivesAreRefused() {
        assertFailsWith<IllegalArgumentException> { Spending(Cents(-1)) }
        assertFailsWith<IllegalArgumentException> { Spending(1.euros, aside = 1.1) }
        assertFailsWith<IllegalArgumentException> { Rhythm(emptyList(), listOf(1)) }
        assertFailsWith<IllegalArgumentException> { Rhythm(listOf(0), listOf(0)) }
    }
}
