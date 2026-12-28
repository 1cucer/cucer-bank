package com.cucer.bank.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** The demo is what everybody sees first, and the README quotes its figures. */
class DemoTest {
    private fun outlook(today: LocalDate): Outlook {
        val bank = Demo.bank(today)
        val plan = bank.expected(Demo.Principal)
        return Outlook(Walks.simulate(today, plan.recurring, plan.spending), bank.likelyBalance(Demo.Principal), plan.scheduled)
    }

    /** When this fails, the simulation has changed, and the film and the README tell an old story. */
    @Test fun theFiguresInTheReadmeAreTrue() {
        val outlook = outlook(LocalDate(2026, 12, 28))
        fun sinking(day: Int) = (0 until outlook.count).count { outlook.sinks(it, 890.euros, day) }
        assertEquals(2000, outlook.count)
        assertEquals(1547, sinking(0))
        val good = outlook.firstGoodDay(890.euros)!!
        assertEquals(LocalDate(2027, 3, 15), outlook.date(good))
        assertEquals(31, sinking(good))
    }

    /** A visitor may come on any day of the year. The story must hold: the lens is too much today, and a good day exists. */
    @Test fun theStoryHoldsOnEveryDayOfTheYear() {
        for (ahead in 0 until 365 step 5) {
            val today = LocalDate(2027, 1, 1).plus(ahead, DateTimeUnit.DAY)
            val outlook = outlook(today)
            assertTrue(outlook.risk(890.euros) > 0.25, "On $today the lens sinks only ${outlook.risk(890.euros)}")
            assertTrue((outlook.firstGoodDay(890.euros) ?: 0) > 0, "On $today no later day is good")
        }
    }

    /** The presentation shows these on a slide of their own, for the same day as the film. */
    @Test fun theFiguresOnTheEnduranceSlideAreTrue() {
        val today = LocalDate(2026, 12, 28)
        val bank = Demo.bank(today)
        val shocks = Shocks.of(bank.expected(Demo.Principal), bank.likelyBalance(Demo.Principal), outlook(today))
        assertEquals(mapOf(Shock.LatePay to 1.0, Shock.LostPay to 1.0, Shock.SuddenBill to 0.967, Shock.DearerLife to 0.069), shocks.risks)
        assertEquals(LocalDate(2027, 1, 29), today.plus(shocks.lastsUntil!!, DateTimeUnit.DAY))
    }
}
