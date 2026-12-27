package com.cucer.bank.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

class LedgerTest {
    private val day = LocalDate(2026, 12, 26)
    private val world = Account("World")
    private val everyday = Account("Everyday")
    private val reserve = Account("Reserve")
    private val shop = Account("Shop")
    private val bank = Bank(
        everyday,
        Ledger() + Entry(day, "Opening", world, everyday, 100.euros) + Entry(day, "Opening", world, reserve, 50.euros),
        emptyList(),
    )

    @Test fun moneyOnlyMoves() {
        val after = bank.pay(day, "Lunch", shop, Cents(1234)).transfer(day, reserve, 20.euros)
        assertEquals(Cents(10766), after.balance)
        assertEquals(30.euros, after.ledger.balance(reserve))
        assertEquals(Cents.Zero, after.ledger.total())
    }

    @Test fun cannotPayMoreThanThereIs() {
        assertTrue(bank.canPay(100.euros))
        assertFalse(bank.canPay(Cents(10001)))
        assertFalse(bank.canPay(Cents.Zero))
        assertFailsWith<IllegalArgumentException> { bank.pay(day, "Car", shop, 101.euros) }
        assertFailsWith<IllegalArgumentException> { bank.transfer(day, reserve, 51.euros) }
    }

    @Test fun entriesNeedTwoSidesAndAnAmount() {
        assertFailsWith<IllegalArgumentException> { Entry(day, "Loop", shop, shop, 1.euros) }
        assertFailsWith<IllegalArgumentException> { Entry(day, "Nothing", shop, world, Cents.Zero) }
    }

    @Test fun schedulingDoesNotTouchTheLedger() {
        val after = bank.schedule(Scheduled(LocalDate(2027, 2, 1), "B", 5.euros)).schedule(Scheduled(day, "A", 5.euros))
        assertEquals(bank.ledger, after.ledger)
        assertEquals(listOf("A", "B"), after.scheduled.map { it.label })
    }

    @Test fun formatsMoney() {
        assertEquals("€1,234,567.05", Cents(123456705).format())
        assertEquals("−€0.50", Cents(-50).format())
        assertEquals("€999", Cents(99999).format(decimals = false))
        assertEquals("€0.00", Cents.Zero.format())
    }
}
