package com.cucer.bank

import com.cucer.bank.engine.Demo
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Recurring
import com.cucer.bank.engine.euros
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** Mistakes that a review found, each with the test that keeps it from coming back. */
class KeepFiguresTest {
    private val today = LocalDate(2026, 12, 28)

    /** A storage that fails while reading but would accept a new text. */
    private class Stumbling : Vault {
        val written = mutableListOf<String>()
        override fun read(name: String): String? = throw IllegalStateException("The disk did not answer")
        override fun write(name: String, text: String) { written += name }
        override fun remove(name: String) { written += name }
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

    /** The person's own bank with one account that holds [holds]. */
    private fun own(holds: Cents, vault: Vault = Vault.InMemory()) = BankState(today, vault).apply { showOwn(); setBalance(holds) }

    @Test fun anOlderStatementDoesNotUndoAConfirmedBalance() {
        val state = own(500.euros)
        state.read("Date;Name;Amount;Balance\n2026-11-28;Shop;-10.00;1900.00\n".encodeToByteArray())
        assertEquals(500.euros, state.reading!!.suggested)
        state.read("Date;Name;Amount;Balance\n2026-12-28;Shop;-10.00;490.00\n".encodeToByteArray())
        assertEquals(490.euros, state.reading!!.suggested, "one that ends today knows it")
    }

    @Test fun aYearlyBillLeavesTheRestOfThePlanAlone() {
        val state = own(3000.euros)
        val days = (1..200).joinToString("\n") { "${today.plus(-it, DateTimeUnit.DAY)};${if (it == 100) "Insurance;-520.00" else "Shop;-20.00"}" }
        state.read("Date;Name;Amount\n$days".encodeToByteArray())
        state.acceptStatement(3000.euros)
        if (state.canLearn) state.learn()
        val gym = Recurring(3, "Gym", -(40.euros))
        state.putRecurring(null, gym)
        state.setSpending(state.holding.spending.copy(daily = state.holding.spending.daily - 5.euros))
        val before = state.holding.spending.daily
        state.comesEveryYear(state.habits!!.seenOnce.single())
        assertTrue(gym in state.holding.recurring)
        assertTrue(state.holding.spending.daily < before, "the yearly bill is no daily spending, and the cut stays")
    }

    @Test fun erasingLeavesNoOlderCopy() {
        val texts = mutableMapOf(Vault.UNREADABLE to "old", Vault.aside(Vault.BANK) to "older")
        own(500.euros, Vault.InMemory(texts)).startOver()
        assertEquals(setOf(Vault.BANK), texts.keys)
    }

    @Test fun everyOwnAccountIsWatchedWhateverIsOpen() {
        val state = own(900.euros)
        state.begin(900.euros, 1500.euros, 20, 1000.euros, 30.euros)
        val planned = notesFor(state)
        assertTrue(planned.any { "Principal" in it.title })
        state.open("Savings", 5000.euros)
        assertEquals(planned, notesFor(state), "another account is open")
        state.showDemo()
        assertEquals(planned, notesFor(state), "the demo is open")
    }

    @Test fun theRobotTellsPricesFromDates() {
        val state = own(20_000.euros)
        fun check(question: String, amount: Int, date: LocalDate) {
            val tried = assertNotNull(state.plainAnswer(question).second, question)
            assertEquals(amount.euros, tried.amount, question)
            assertEquals(date, state.outlookNow.date(tried.day), question)
        }
        check("Pot să plătesc 50 mai târziu?", 50, today)
        check("Pot să plătesc 30 mai târziu?", 30, today)
        check("Can I pay 50 maybe?", 50, today)
        check("On the 15th, can I pay 300?", 300, LocalDate(2027, 1, 15))
        check("Pot plăti 300 pe 15?", 300, LocalDate(2027, 1, 15))
        check("Kann ich am 15. 300 zahlen?", 300, LocalDate(2027, 1, 15))
        check("Can I pay 15 euro?", 15, today)
        check("Dau 15 euro pe 20 ianuarie?", 15, LocalDate(2027, 1, 20))
    }

    /** The accounts of the demo were renamed. What was saved before opens under the new names, and own accounts keep theirs. */
    @Test fun anOlderDemoGetsTheNewNames() {
        val texts = mutableMapOf<String, String>()
        val state = BankState(today, Vault.InMemory(texts))
        state.select(Demo.GrandTour)
        state.setBalance(777.euros)
        fun old(text: String) = text.replace("\"Principal\"", "\"Everyday\"").replace("\"Grand Tour\"", "\"Travel\"")
        texts[Vault.BANK] = old(texts.getValue(Vault.BANK))
        val opened = BankState(today, Vault.InMemory(texts))
        assertEquals(null, opened.notice)
        assertEquals(state.bank, opened.bank)
        assertEquals(Demo.GrandTour, opened.selected)
        assertEquals(777.euros, opened.balance)

        opened.showOwn()
        opened.setBalance(500.euros)
        texts[Vault.BANK] = old(texts.getValue(Vault.BANK))
        val own = BankState(today, Vault.InMemory(texts))
        assertEquals("Everyday", own.selected.name, "an own account keeps its name")
        assertEquals(500.euros, own.balance)
        own.showDemo()
        assertEquals(state.bank.accounts, own.bank.accounts)
    }

    /** Someone who opened an account under a new name before it was given keeps both accounts apart. */
    @Test fun anOlderDemoWithATakenNameStaysAsItIs() {
        val texts = mutableMapOf<String, String>()
        BankState(today, Vault.InMemory(texts)).open("Extra", 50.euros)
        texts[Vault.BANK] = texts.getValue(Vault.BANK).replace("\"Principal\"", "\"Everyday\"").replace("\"Extra\"", "\"Principal\"")
        val opened = BankState(today, Vault.InMemory(texts))
        assertEquals(null, opened.notice)
        assertEquals(listOf("Everyday", "Reserve", "Grand Tour", "Principal"), opened.bank.accounts.map { it.name })
    }
}
