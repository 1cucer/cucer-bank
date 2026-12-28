package com.cucer.bank.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.datetime.LocalDate

/** One movement of money must count once, whichever way the app hears about it: plan, transfer or statement. */
class CountedOnceTest {
    private val everyday = Account("Everyday", own = true)
    private val reserve = Account("Reserve", own = true)
    private fun december(day: Int) = LocalDate(2026, 12, day)
    private fun bank(day: Int, vararg items: Recurring) = Bank(december(day), listOf(Holding(everyday, recurring = items.toList()), Holding(reserve)))
    private fun Bank.imports(line: StatementLine, balance: Cents) = import(everyday, listOf(line), balance)
    /** What the forecast books on the coming days, without any chance in it. */
    private fun Bank.ahead(days: Int) = Outlook(Walks.simulate(asOf, expected(everyday).recurring, Spending()), balance(everyday)).band(days).middle

    @Test fun aSalaryThatCameEarlyDoesNotComeAgain() {
        for (name in listOf("ACME GmbH", "Salary")) {
            val bank = bank(29, Recurring(30, name, 2500.euros)).imports(StatementLine(december(28), "ACME GmbH", 2480.euros), 2600.euros)
            assertEquals(2600.euros, bank.ahead(3), "forecast for $name")
            assertEquals(2600.euros, bank.settle(december(31)).balance(everyday), "ledger for $name")
            assertEquals(5100.euros, bank.settle(LocalDate(2027, 1, 30)).balance(everyday), "the next one comes for $name")
        }
    }

    @Test fun aPurchaseIsNotTakenForABill() {
        val phone = Recurring(30, "Phone", -(40.euros))
        // About as much as the bill, but not the bill.
        assertEquals(60.euros, bank(29, phone).imports(StatementLine(december(28), "Market", -(39.euros)), 100.euros).settle(december(30)).balance(everyday))
        // Exactly as much, but another bill was due nearer to it.
        val films = Recurring(28, "Films", -(40.euros))
        assertEquals(60.euros, bank(29, films, phone).imports(StatementLine(december(28), "Streaming Ltd", -(40.euros)), 100.euros).settle(december(30)).balance(everyday))
    }

    @Test fun aStatementThatShowsATransferDoesNotRepeatIt() {
        val start = bank(9).setBalance(everyday, 1000.euros).repeat(Standing(10, "Saving", everyday, reserve, 150.euros)).settle(december(12))
        val line = StatementLine(december(11), "Sparen", -(150.euros))
        assertEquals(emptyList(), start.newLines(everyday, listOf(line)))
        assertEquals(listOf(line), start.newLines(everyday, listOf(line, line)), "a second one is a payment of its own")
        assertEquals(1, start.newLines(reserve, listOf(line)).size, "money that left is not money that came")
        assertEquals(emptyList(), start.newLines(reserve, listOf(line.copy(amount = 150.euros))))
    }

    @Test fun aTransferShownEarlyStillReachesTheOtherAccount() {
        val bank = bank(9).repeat(Standing(10, "Saving", everyday, reserve, 150.euros)).imports(StatementLine(december(8), "Sparen", -(150.euros)), 850.euros)
        assertEquals(850.euros, bank.ahead(2))
        val later = bank.settle(december(10))
        assertEquals(850.euros, later.balance(everyday))
        assertEquals(150.euros, later.balance(reserve))
        assertEquals(Cents.Zero, later.ledger.total())
    }

    @Test fun learningLeavesOutWhatATransferAlreadyMoves() {
        val lines = (1..11).flatMap { month -> listOf(StatementLine(LocalDate(2026, month, 10), "Sparen", -(150.euros)), StatementLine(LocalDate(2026, month, 1), "Rent", -(800.euros))) }
        val bank = bank(1).import(everyday, lines, 1000.euros)
        assertEquals(setOf("Rent", "Sparen"), assertNotNull(bank.learn(everyday)).regular.map { it.label }.toSet())
        val moving = bank.repeat(Standing(10, "Saving", everyday, reserve, 150.euros))
        assertEquals(listOf("Rent"), assertNotNull(moving.learn(everyday)).regular.map { it.label })
    }

    @Test fun aPendingPaymentOfASparkasseIsNotBooked() {
        val file = "Buchungstag;Beguenstigter/Zahlungspflichtiger;Betrag;Waehrung;Info\n28.12.26;Kino;-12,00;EUR;Umsatz vorgemerkt\n27.12.26;Markt;-30,00;EUR;Umsatz gebucht\n"
        val statement = Statement.read(file)
        assertEquals(listOf("Markt"), statement.lines.map { it.label })
        assertEquals(mapOf("not completed" to 1), statement.skipped)
    }

    @Test fun aFileOfOneDayNamesTheLatestBalance() {
        fun balance(vararg rows: String) = Statement.read("Date;Name;Amount;Balance\n" + rows.joinToString("\n") { "2026-12-28;Shop;$it" }).balance
        assertEquals(700.euros, balance("-100;700", "-200;800", "-50;1000"), "newest first")
        assertEquals(700.euros, balance("-50;1000", "-200;800", "-100;700"), "newest last")
        assertEquals(700.euros, balance("-100;700"))
        assertNull(balance("-100;700", "-5;800", "-50;1000"), "the balances do not follow from each other")
    }
}
