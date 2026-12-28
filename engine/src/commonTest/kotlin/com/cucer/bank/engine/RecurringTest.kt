package com.cucer.bank.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

class RecurringTest {
    private fun day(year: Int, month: Int, day: Int) = LocalDate(year, month, day)

    /** Over ten years every rhythm comes exactly as often as its name says, whatever its day. */
    @Test fun everyRhythmKeepsItsCount() {
        val start = day(2024, 1, 1)
        for (every in Recurring.RHYTHMS) for (dayOfMonth in listOf(1, 28, 29, 30, 31)) {
            val item = Recurring(dayOfMonth, "Fee", -(10.euros), every, month = 2)
            val times = (0 until start.daysUntil(day(2034, 1, 1))).count { item.fallsOn(start.plus(it, DateTimeUnit.DAY)) }
            assertEquals(120 / every, times, "every $every months on the $dayOfMonth")
        }
    }

    @Test fun aYearlyItemOfTheLeapDayComesEveryYear() {
        val item = Recurring(29, "Club", -(60.euros), every = 12, month = 2)
        assertEquals(day(2027, 2, 28), item.next(day(2026, 12, 28)))
        assertEquals(day(2028, 2, 29), item.next(day(2027, 2, 28)))
    }

    /** On the day itself the next time is the one after it. */
    @Test fun nextIsNeverToday() = assertEquals(day(2027, 1, 28), Recurring(28, "Rent", -(1.euros)).next(day(2026, 12, 28)))

    @Test fun anItemThatCameEarlyWaitsForItsNextTurn() {
        val pay = Recurring(30, "Pay", 1.euros, notBefore = day(2026, 12, 31))
        assertFalse(pay.fallsOn(day(2026, 12, 30)))
        assertEquals(day(2027, 1, 30), pay.next(day(2026, 12, 28)))
    }

    @Test fun impossibleItemsAreRefused() {
        for (make in listOf<() -> Recurring>(
            { Recurring(0, "x", 1.euros) }, { Recurring(32, "x", 1.euros) }, { Recurring(1, "x", Cents.Zero) },
            { Recurring(1, "x", 1.euros, every = 2) }, { Recurring(1, "x", 1.euros, month = 13) },
        )) assertFailsWith<IllegalArgumentException> { make() }
    }
}
