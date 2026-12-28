package com.cucer.bank

import com.cucer.bank.engine.Category
import com.cucer.bank.engine.Habits
import com.cucer.bank.engine.Statement
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/** The invented statements for testers: the same person in the layouts of five banks. */
class SamplesTest {
    private val files = File("../samples").listFiles { it -> it.extension == "csv" }!!.sortedBy { it.name }

    /** Date order, decimal comma, encoding and headings differ. What the app reads must not. */
    @Test fun everyLayoutTellsTheSameStory() {
        assertEquals(5, files.size)
        val read = files.map { Statement.read(it.readBytes()) }
        for ((file, statement) in files zip read) {
            assertEquals(emptyMap(), statement.skipped, file.name)
            fun Statement.story() = lines.map { Triple(it.date, it.label, it.amount) }.sortedBy { it.toString() }
            assertEquals(read.first().story(), statement.story(), file.name)
        }
    }

    /** A tester who follows the guide gets income, bills, savings and a graded forecast. */
    @Test fun aTesterCanFollowTheGuide() {
        val state = BankState(LocalDate(2026, 12, 28)).apply { showOwn(); read(files.first().readBytes()) }
        state.acceptStatement(state.reading!!.suggested)
        val habits = assertNotNull(state.habits)
        val regular = habits.regular.associateBy { it.label }
        assertTrue(listOf("Hausverwaltung Muster", "Beispiel Werke AG", "Tagesgeld Eigenes Konto").all { it in regular }, regular.keys.toString())
        assertEquals(Category.Savings, habits.payees.single { "Tagesgeld" in it.label }.category)
        assertTrue(state.checks.isNotEmpty())
        state.learn()
        assertTrue(!state.canLearn)
    }
}
