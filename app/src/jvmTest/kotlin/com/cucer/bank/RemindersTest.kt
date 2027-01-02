package com.cucer.bank

import com.cucer.bank.engine.Recurring
import com.cucer.bank.engine.endingAfter
import com.cucer.bank.engine.euros
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate

class RemindersTest {
    private val today = LocalDate(2026, 12, 26)

    private class Phone(var allows: Boolean = true) : Reminders {
        var planned = emptyList<Note>()
        override suspend fun allow() = allows
        override fun plan(notes: List<Note>) { planned = notes }
    }

    @Test fun theDemoNeverSendsAnything() = assertTrue(notesFor(BankState(today)).isEmpty())

    /** A comfortable account gets only the weekly question, a tight one a warning before the day itself. */
    @Test fun ownFiguresAreAskedForAndWatched() {
        val state = BankState(today).apply { showOwn() }
        assertTrue(notesFor(state).isEmpty(), "nothing is known yet")
        state.begin(20_000.euros, 3000.euros, 15, 500.euros, 10.euros)
        assertEquals(listOf(2, 9, 16).map { LocalDate(2027, 1, it) }, notesFor(state, setOf(Notice.Balance, Notice.Danger)).map { it.on })
        state.begin(900.euros, 1500.euros, 20, 1000.euros, 30.euros)
        val warning = notesFor(state).single { "run low" in it.title }
        assertTrue(warning.on > today && warning.on <= state.outlookNow.date(state.danger!!.day))
        assertTrue(notesFor(state).none { "€" in it.text + it.title }, "a locked screen shows no amounts")
    }

    /** The day before, by name and without the amount, and the last payment of a loan says that it is the last. */
    @Test fun billsAreAnnouncedTheDayBefore() {
        val state = BankState(today).apply { showOwn(); begin(20_000.euros, 3000.euros, 15, 500.euros, 10.euros) }
        state.putRecurring(null, Recurring(5, "Monitor", -(36.euros)).endingAfter(1, today))
        val notes = notesFor(state, setOf(Notice.Bills))
        val last = notes.single { "Monitor" in it.title }
        assertEquals(LocalDate(2027, 1, 4), last.on)
        assertTrue("last payment" in last.text)
        assertTrue(notes.none { "€" in it.title + it.text } && notes.all { it.on > today })
        assertTrue(notesFor(state, emptySet()).isEmpty())
    }

    /** The app asks by itself once, and only somebody who has figures to be told about. */
    @Test fun theQuestionComesOnce() {
        val vault = Vault.InMemory()
        val nudges = Nudges(Device(vault, reminders = Phone()))
        val state = BankState(today)
        assertFalse(nudges.asks(state), "the demo has nothing to send")
        state.showOwn()
        assertFalse(nudges.asks(state), "nor have empty figures")
        state.begin(900.euros, 1500.euros, 20, 1000.euros, 30.euros)
        assertTrue(nudges.asks(state))
        nudges.want(Notice.Bills, state)
        nudges.decline()
        val later = Nudges(Device(vault, reminders = Phone()))
        assertFalse(nudges.asks(state) || later.asks(state))
        assertEquals(Notice.entries.toSet() - Notice.Bills, later.wanted)
    }

    @Test fun nothingIsPlannedWithoutPermission() = runBlocking {
        val phone = Phone(allows = false)
        val vault = Vault.InMemory()
        val nudges = Nudges(Device(vault, reminders = phone))
        val state = BankState(today).apply { showOwn(); begin(900.euros, 1500.euros, 20, 1000.euros, 30.euros) }
        nudges.turn(true, state)
        assertTrue(nudges.wasRefused)
        assertFalse(nudges.isOn)
        phone.allows = true
        nudges.turn(true, state)
        assertTrue(phone.planned.isNotEmpty())
        assertTrue(Nudges(Device(vault, reminders = phone)).isOn, "the choice is remembered")
        nudges.turn(false, state)
        assertTrue(phone.planned.isEmpty())
    }
}
