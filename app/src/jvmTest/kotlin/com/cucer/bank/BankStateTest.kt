package com.cucer.bank

import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Outlook
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

class BankStateTest {
    private val state = BankState(LocalDate(2026, 12, 26))

    @Test fun payingChangesNothingAboutTheFuturesItWasTriedOn() {
        val risk = state.risk
        state.commit()
        assertEquals(Cents.Zero, state.amount)
        assertEquals(risk, state.risk)
    }

    @Test fun undoBringsEverythingBack() {
        val before = state.bank
        state.commit()
        state.topUp()
        state.undo()
        state.undo()
        assertEquals(before, state.bank)
        assertTrue(!state.canUndo)
    }

    @Test fun waitingForTheBetterDayMakesItFine() {
        assertTrue(state.risk > Outlook.ACCEPTED_RISK)
        state.tryDay(assertNotNull(state.betterDay))
        assertTrue(state.risk <= Outlook.ACCEPTED_RISK)
        assertEquals(null, state.betterDay)
    }

    @Test fun theDemoTellsTheSameStoryOnAnyDate() {
        for (days in 0..360 step 9) {
            val other = BankState(LocalDate(2027, 1, 1).plus(days, DateTimeUnit.DAY))
            assertEquals(Cents(26437), other.free, "${other.today}")
            assertTrue(other.risk > 0.2, "${other.today}: ${other.risk}")
            assertNotNull(other.betterDay, "${other.today}")
        }
    }

    @Test fun smallRisksAreNotHidden() {
        assertEquals("none", outOf100(0.0))
        assertEquals("fewer than 1", outOf100(0.0005))
        assertEquals("more than 99", outOf100(0.9995))
        assertEquals("43", outOf100(0.43))
    }
}
