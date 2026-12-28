package com.cucer.bank.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.json.Json

class CategoryTest {
    private val everyday = Account("Everyday", own = true)
    private val reserve = Account("Reserve", own = true)
    private val today = LocalDate(2026, 12, 26)

    @Test fun namesInThreeLanguagesAreRecognised() {
        val expected = mapOf(
            "Miete Dezember" to Category.Home, "CHIRIE 12/2026" to Category.Home, "REWE 0412 Berlin" to Category.Food,
            "Mega Image 77" to Category.Food, "Bäckerei Example" to Category.Food, "Apotheke am Markt" to Category.Health,
            "Kfz-Versicherungen" to Category.Transport, "Sparplan ETF" to Category.Savings, "Economii vacanță" to Category.Savings,
            "Cafe Lumen" to Category.GoingOut, "Somebody" to Category.Other,
        )
        assertEquals(expected, expected.mapValues { Category.of(it.key) })
    }

    /** A short clue inside a longer word means nothing. */
    @Test fun aBarberIsNotABar() = assertEquals(Category.Other, Category.of("Barber Example"))

    /** Money put aside leaves the account, but it is neither a bill nor spending. */
    @Test fun savingsAreNotSpending() {
        val holding = Holding(everyday, Spending(30.euros, aside = 0.5), listOf(Recurring(1, "Salary", 3000.euros), Recurring(2, "Rent", -(900.euros)), Recurring(3, "Sparplan", -(200.euros))))
        val month = holding.month
        assertEquals(900.euros, month.bills)
        assertEquals(200.euros + holding.spending.asidePerMonth, month.saved)
        assertEquals(holding.spending.perMonth, month.spending + holding.spending.asidePerMonth)
        assertEquals(1100.euros, holding.copy(categories = mapOf("sparplan" to Category.Contracts)).month.bills, "what the person says wins")
    }

    @Test fun aTransferToAnOwnAccountIsPutAside() {
        val bank = Bank(today, listOf(Holding(everyday), Holding(reserve))).repeat(Standing(1, "For a bike", everyday, reserve, 100.euros))
        assertEquals(100.euros, bank.expected(everyday).month.saved)
        assertEquals(Cents.Zero, bank.expected(everyday).month.bills)
    }

    /** Savings now and then keep their place in the forecast, since the account feels them like any other payment. */
    @Test fun irregularSavingsStayInTheForecast() {
        val lines = (0 until 120).map { StatementLine(LocalDate(2026, 8, 20).plus(it, DateTimeUnit.DAY), if (it % 17 == 0) "Tagesgeld" else "Shop", if (it % 17 == 0) -(150.euros) else -(10.euros)) }
        val ledger = Bank(today, listOf(Holding(everyday))).import(everyday, lines, 0.euros).ledger
        val known = Habits.learn(everyday, ledger)!!
        val blind = Habits.learn(everyday, ledger, category = { Category.Other })!!
        assertEquals(blind.spending!!.daily, known.spending!!.daily)
        assertTrue(known.spending.aside in 0.4..0.6, "${known.spending.aside}")
        assertTrue(known.seenOnce.isEmpty())
        assertEquals(Category.Savings, known.payees.single { it.label == "Tagesgeld" }.category)
    }

    /** What was saved before there were categories must still open. */
    @Test fun olderFiguresCanBeRead() {
        val old = """{"account":{"name":"Everyday","own":true},"spending":{"daily":4300,"surprises":true}}"""
        assertEquals(Holding(everyday, Spending(43.euros, surprises = true)), Json.decodeFromString(Holding.serializer(), old))
    }
}
