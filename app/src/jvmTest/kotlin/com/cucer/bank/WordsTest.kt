package com.cucer.bank

import com.cucer.bank.engine.Luck
import com.cucer.bank.engine.Outlook
import com.cucer.bank.engine.Recurring
import com.cucer.bank.engine.Spending
import com.cucer.bank.engine.Walks
import com.cucer.bank.engine.euros
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/** The sentences of the app, checked as text. A figure that is worded wrongly misleads as much as a wrong figure. */
class WordsTest {
    private val today = LocalDate(2026, 12, 28)
    private val item = Recurring(15, "Pay", 1000.euros)
    private val outlook = Outlook(Walks.simulate(today, listOf(item, Recurring(5, "Rent", -(600.euros))), Spending(), Luck.draw(count = 20)), 700.euros)
    private fun said(amount: Int, day: Int = 0, parts: Int = 1): String {
        val risk = outlook.risk(amount.euros, day)
        return verdict(outlook, amount.euros, day, risk, if (risk > Outlook.ACCEPTED_RISK) outlook.firstGoodDay(amount.euros) else null, parts).toString()
    }

    /** Neither a small risk nor a small hope is rounded away. */
    @Test fun aRiskIsNeverRoundedToNothing() {
        assertEquals(
            listOf("none", "fewer than 1", "1", "3", "99", "more than 99", "100"),
            listOf(0.0, 0.0005, 0.01, 0.03, 0.99, 0.9995, 1.0).map(::outOf100),
        )
    }

    /** Without any spending every future is the same, so the whole sentence is known beforehand. */
    @Test fun theVerdictNamesTheRiskAndTheBetterDay() {
        val end = outlook.date(outlook.days).spoken()
        assertEquals("Pay €100 today and none of 100 futures fall below zero before $end.", said(100))
        assertEquals("Pay €300 today and 100 of 100 futures fall below zero before $end. Wait until 15 January and it is none.", said(300))
        assertEquals("With no new payment, none of 100 futures fall below zero before $end.", said(0))
    }

    /** Where all futures agree there is no range to speak of. */
    @Test fun aCertainBalanceHasNoRange() = assertEquals("On 5 January you will most likely have €100.", said(0, day = 8))

    @Test fun partsAreNamedAndNeverPostponed() {
        assertTrue(said(3000, parts = 3).startsWith("Pay €3,000 in 3 monthly parts and 100 of 100 futures"))
        assertFalse("Wait" in said(3000, parts = 3))
    }

    @Test fun daysOfTheMonthAreCounted() = assertEquals(
        "1st 2nd 3rd 4th 11th 12th 13th 21st 22nd 23rd 30th 31st",
        listOf(1, 2, 3, 4, 11, 12, 13, 21, 22, 23, 30, 31).joinToString(" ", transform = ::ordinal),
    )

    @Test fun rhythmsAreSpokenAsPeopleSayThem() {
        assertEquals("15th of the month", item.spoken(today))
        assertEquals("Every year, next on 2 March", item.copy(dayOfMonth = 2, every = 12, month = 3).spoken(today))
        assertEquals("Every 3 months", rhythm(3))
        assertEquals(listOf("as now", "+10%", "−20%"), listOf(0, 10, -20).map(::change))
    }
}
