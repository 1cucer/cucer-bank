package com.cucer.bank.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

class GoalTest {
    private val today = LocalDate(2026, 12, 28)
    private val account = Account("Reserve", own = true)

    @Test fun aGoalIsAPositiveAmount() {
        assertFailsWith<IllegalArgumentException> { Goal("Bike", Cents.Zero, today) }
        assertFailsWith<IllegalArgumentException> { Goal("Bike", -(5.euros), today) }
    }

    /** Whoever puts aside what the app says, in every full month that is left, has the whole amount. */
    @Test fun theMonthlyAmountIsAlwaysEnough() {
        for (missing in listOf(1L, 99L, 10_000L, 33_334L, 1_000_001L)) for (months in 0..12) {
            val reach = Reach(0.0, Cents.Zero, Cents(missing), 40, months)
            assertTrue(reach.perMonth.value * months.coerceAtLeast(1) >= missing, "$missing in $months months: ${reach.perMonth}")
            assertTrue(reach.perMonth.value - 100 < missing.toDouble() / months.coerceAtLeast(1), "not a euro more than needed")
        }
    }

    /** More time and more money never make a goal less likely where money only comes in. */
    @Test fun aLaterGoalIsNotHarder() {
        val saver = Holding(account, Spending(3.euros), listOf(Recurring(1, "Saving", 200.euros)))
        val odds = (2..12).map { Reach.of(Goal("Trip", 1000.euros, today.plus(it, DateTimeUnit.MONTH)), saver, 100.euros, today).odds }
        assertEquals(odds.sorted(), odds)
        assertTrue(odds.first() < 0.1 && odds.last() > 0.9, "$odds")
    }

    @Test fun aGoalLiesAtMostAYearAhead() {
        fun until(days: Int) = Reach.of(Goal("Trip", 1.euros, today.plus(days, DateTimeUnit.DAY)), Holding(account), 5.euros, today)
        assertEquals(1.0, until(Reach.FURTHEST).odds)
        assertFailsWith<IllegalArgumentException> { until(Reach.FURTHEST + 1) }
    }
}
