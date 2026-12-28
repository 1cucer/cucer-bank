package com.cucer.bank

import com.cucer.bank.engine.Demo
import com.cucer.bank.engine.euros
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.datetime.LocalDate

/** Files that open, files that do not, and people who change their mind. */
class FilesTest {
    private val state = BankState(LocalDate(2026, 12, 28))
    private val saved = mutableListOf<Pair<String, String>>()

    /** A device whose dialogs answer at once with what the test says. */
    private fun files(opened: () -> ByteArray? = { null }, saves: () -> Boolean = { true }) = Files(
        CoroutineScope(Dispatchers.Unconfined),
        object : Documents {
            override suspend fun open() = opened()
            override suspend fun save(name: String, text: String) = saves().also { if (it) saved += name to text }
        },
    )

    @Test fun aStatementIsReadButNotBooked() {
        val before = state.bank
        files({ Demo.statement(state.today).encodeToByteArray() }).import(state)
        assertTrue(assertNotNull(state.reading).fresh.isNotEmpty())
        assertEquals(before, state.bank)
    }

    @Test fun changingOnesMindSaysNothing() {
        files().import(state)
        files(saves = { false }).export(state)
        assertNull(state.reading)
        assertNull(state.fileNews)
    }

    @Test fun aDeviceThatRefusesIsExplained() {
        files({ throw IOException("no") }).import(state)
        assertEquals("This file could not be opened.", state.fileNews)
        files(saves = { throw IOException("full") }).export(state)
        assertEquals("The file could not be saved.", state.fileNews)
        files(saves = { throw IOException("full") }).save(Request("Idea", "x", "2026-12-28"))
    }

    /** The name of the file says whose history it is and from when, and holds nothing that a file name must not. */
    @Test fun anExportIsNamedAfterTheAccountAndTheDay() {
        state.select(Demo.GrandTour)
        files().export(state)
        state.open("../ :", 5.euros)
        files().export(state)
        assertEquals(listOf("cucer-bank-grandtour-2026-12-28.csv", "cucer-bank-account-2026-12-28.csv"), saved.map { it.first })
        assertEquals("Saved as cucer-bank-account-2026-12-28.csv.", state.fileNews)
        assertEquals(state.statementAsCsv(), saved.last().second)
    }
}
