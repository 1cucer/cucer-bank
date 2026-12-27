package com.cucer.bank.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.datetime.LocalDate

/** Files in the shapes that banks use. Every name and amount in them is invented. */
class StatementTest {
    /** Shortens the expected lines below. */
    private fun line(year: Int, month: Int, day: Int, label: String, cents: Long) = StatementLine(LocalDate(year, month, day), label, Cents(cents))

    /** German headings, two-digit years, a comma for decimals, a preface, and a payment that is not booked yet. */
    @Test fun aGermanFileWithLinesAboutTheAccountOnTop() {
        val statement = Statement.read(
            """
            "Konto";"Girokonto"
            "Kontostand vom 10.11.2026:";"1.234,56 €"
            ""
            "Buchungsdatum";"Wertstellung";"Status";"Zahlungspflichtige*r";"Zahlungsempfänger*in";"Verwendungszweck";"Betrag (€)"
            "10.11.26";"10.11.26";"Gebucht";"Me";"Corner Market";"Card 12";"-1.042,10"
            "09.11.26";"09.11.26";"Vorgemerkt";"Me";"Cinema";"";"-12"
            "01.11.26";"01.11.26";"Gebucht";"Example Works";"Me";"Pay";"2.500"
            """.trimIndent(),
        )
        assertEquals(listOf(line(2026, 11, 1, "Example Works", 250_000), line(2026, 11, 10, "Corner Market", -104_210)), statement.lines)
        assertEquals(mapOf("not completed" to 1), statement.skipped)
        assertNull(statement.balance)
    }

    /** Quotes inside quotes, a fee on top of the amount, another currency, and a payment without a final date. */
    @Test fun anInternationalFileWithFeesTimesAndABalance() {
        val statement = Statement.read(
            "Type,Started Date,Completed Date,Description,Amount,Fee,Currency,State,Balance\n" +
                "CARD,2026-11-01 08:10:00,2026-11-02 09:00:00,\"Bakery, \"\"Old Town\"\"\",-4.50,0.00,EUR,COMPLETED,95.50\n" +
                "EXCHANGE,2026-11-03 08:10:00,2026-11-03 09:00:00,To dollars,-20.00,0.30,EUR,COMPLETED,75.20\n" +
                "CARD,2026-11-04 08:10:00,2026-11-04 09:00:00,Diner,-9.00,0.00,USD,COMPLETED,11.00\n" +
                "CARD,2026-11-05 08:10:00,,Hotel,-90.00,0.00,EUR,PENDING,\n",
        )
        assertEquals(listOf(line(2026, 11, 2, "Bakery, \"Old Town\"", -450), line(2026, 11, 3, "To dollars", -2030)), statement.lines)
        assertEquals(Cents(7520), statement.balance)
        assertEquals(mapOf("not in euros" to 1, "no clear date" to 1), statement.skipped)
    }

    /** Some banks have one column for money out and one for money in, and start with the latest payment. */
    @Test fun oneColumnForEachDirectionAndTheNewestFirst() {
        val statement = Statement.read("Date\tDescription\tDebit\tCredit\tBalance\n03/11/2026\tRent\t700.00\t\t300.00\n01/11/2026\tPay\t\t1,000.00\t1,000.00\n")
        assertEquals(listOf(line(2026, 11, 1, "Pay", 100_000), line(2026, 11, 3, "Rent", -70_000)), statement.lines)
        assertEquals(300.euros, statement.balance)
    }

    /** 03/04 is ambiguous. The other dates in the file decide, and otherwise the European reading does. */
    @Test fun monthsComeFirstOnlyWhenTheDatesSaySo() {
        fun dates(vararg text: String) = Statement.read("Date,Name,Amount\n" + text.joinToString("\n") { "$it,x,1" }).lines.map { it.date }
        assertEquals(listOf(LocalDate(2026, 3, 4), LocalDate(2026, 3, 25)), dates("03/04/2026", "03/25/2026"))
        assertEquals(listOf(LocalDate(2026, 4, 3)), dates("03/04/2026"))
        assertEquals(listOf(LocalDate(2026, 4, 3)), dates("03.04.2026"))
    }

    /** Umlauts must survive in both encodings that banks use. */
    @Test fun olderFilesThatAreNotUtf8() {
        val text = "Buchungstag;Beguenstigter/Zahlungspflichtiger;Betrag;Waehrung\n01.02.2026;B\u00e4ckerei M\u00fcller;-3,20;EUR\n"
        val bytes = ByteArray(text.length) { text[it].code.toByte() }
        assertEquals(listOf(line(2026, 2, 1, "B\u00e4ckerei M\u00fcller", -320)), Statement.read(bytes).lines)
        assertEquals("B\u00e4ckerei M\u00fcller", Statement.read(text.encodeToByteArray()).lines.single().label)
    }

    /** Three ways of writing a sign, among them the typographic minus. */
    @Test fun aMinusCanStandBehindTheAmount() {
        assertEquals(listOf(-1250L, -300L, 200L), Statement.read("Date;Amount\n2026-01-01;12,50-\n2026-01-02;\u22123,00\n2026-01-03;+2,00").lines.map { it.amount.value })
    }

    /**
     * 2.500 is two and a half thousand for most of Europe, while 1234.500 can only be a machine's way of
     * writing 1234.50.
     */
    @Test fun threeDigitsAfterADotAreThousandsUnlessTheNumberCannotBe() {
        val read = Statement.read("Date;Amount\n" + listOf("2.500", "1234.500", "12.5000", "12.5").joinToString("\n") { "2026-01-01;$it" })
        assertEquals(listOf(250_000L, 123_450L, 1250L, 1250L), read.lines.map { it.amount.value })
    }

    /** The wrong file must lead to an explanation and never to an empty or invented result. */
    @Test fun filesThatAreNotStatementsAreRefusedWithAReason() {
        for (text in listOf("", "hello", "Name;Colour\nA;red", "Date;Amount\n", "Date;Amount\nsoon;much")) {
            assertFailsWith<Statement.Unreadable>(text) { Statement.read(text) }
        }
    }

    /** What the app writes, the app can read, with the same payments and the same balance. */
    @Test fun theExportCanBeReadAgain() {
        val account = Account("Everyday", own = true)
        val date = LocalDate(2026, 5, 1)
        val ledger = Ledger(
            listOf(
                Entry(date, "Pay; \"big\"", Account("Work"), account, Cents(123_456)),
                Entry(date, "Shop", account, Account("Shop"), Cents(5)),
                Entry(date, "Not mine", Account("A"), Account("B"), 1.euros),
            ),
        )
        val again = Statement.read(ledger.toCsv(account))
        assertEquals(listOf(StatementLine(date, "Pay; \"big\"", Cents(123_456)), StatementLine(date, "Shop", Cents(-5))), again.lines)
        assertEquals(ledger.balance(account), again.balance)
    }

    /** A spreadsheet runs a cell that starts with an equals sign. The name of a payment must stay a name. */
    @Test fun aLabelIsNeverExportedAsAFormula() {
        val account = Account("Everyday", own = true)
        val ledger = Ledger(listOf(Entry(LocalDate(2026, 5, 1), "=1+1", Account("Work"), account, 1.euros)))
        assertEquals("2026-05-01;\"'=1+1\";1.00;1.00", ledger.toCsv(account).lines()[1].trim())
    }
}
