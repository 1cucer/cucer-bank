package com.cucer.bank

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/** Mistakes that a review found, each with the test that keeps it from coming back. */
class KeepFiguresTest {
    private val today = LocalDate(2026, 12, 28)

    /** A storage that fails while reading but would accept a new text. */
    private class Stumbling : Vault {
        val written = mutableListOf<String>()
        override fun read(name: String): String? = throw IllegalStateException("The disk did not answer")
        override fun write(name: String, text: String) { written += name }
    }

    @Test fun aFailedReadNeverLetsTheDemoReplaceTheFigures() {
        val vault = Stumbling()
        val state = BankState(today, vault)
        state.select(state.bank.accounts.last())
        state.commit()
        assertTrue(state.isLocked)
        assertEquals(emptyList(), vault.written)
    }

    @Test fun payingAtOnceMeansToday() {
        val state = BankState(today)
        state.tryDay(20)
        state.tryParts(1)
        assertEquals(0, state.day)
    }
}
