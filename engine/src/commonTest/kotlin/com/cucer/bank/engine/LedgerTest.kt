package com.cucer.bank.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.datetime.LocalDate

/** Money itself: whole cents, two-sided entries, and reading what a person typed. */
class LedgerTest {
    private val day = LocalDate(2026, 12, 26)
    private val world = Account("World")
    private val shop = Account("Shop")

    /** An entry that moves nothing, or moves it nowhere, cannot exist. */
    @Test fun entriesNeedTwoSidesAndAnAmount() {
        assertFailsWith<IllegalArgumentException> { Entry(day, "Loop", shop, shop, 1.euros) }
        assertFailsWith<IllegalArgumentException> { Entry(day, "Nothing", shop, world, Cents.Zero) }
        assertFailsWith<IllegalArgumentException> { Entry(day, "Backwards", shop, world, Cents(-1)) }
    }

    /** A customer may name an account after a shop. Their money stays apart. */
    @Test fun anOwnAccountNeverMixesWithAShopOfTheSameName() {
        val mine = Account("Shop", own = true)
        val ledger = Ledger() + Entry(day, "In", world, mine, 10.euros) + Entry(day, "Lunch", mine, shop, 4.euros)
        assertEquals(6.euros, ledger.balance(mine))
        assertEquals(4.euros, ledger.balance(shop))
        assertEquals(Cents.Zero, ledger.total())
    }

    /** Cents are dropped in the short form and never rounded up, so the app never shows more than there is. */
    @Test fun formatsMoney() {
        assertEquals("€1,234,567.05", Cents(123456705).format())
        assertEquals("−€0.50", Cents(-50).format())
        assertEquals("€999", Cents(99999).format(decimals = false))
        assertEquals("€0.00", Cents.Zero.format())
    }

    /** European and American ways of writing the same amount give the same cents. */
    @Test fun readsAmountsTheWayPeopleTypeThem() {
        val expected = mapOf(
            "0" to 0L, "12" to 1200L, "12.5" to 1250L, "12,50" to 1250L, " €3 002,03 " to 300203L,
            "1.234,56" to 123456L, "1,234.56" to 123456L, "1.234" to 123400L, "1,234,567" to 123456700L,
            "10000000" to 1_000_000_000L,
        )
        for ((typed, cents) in expected) assertEquals(Cents(cents), Cents.parse(typed), "“$typed”")
    }

    /** When an amount could mean two things, the app asks instead of choosing. */
    @Test fun refusesAmountsItWouldHaveToGuess() {
        val unclear = listOf(
            "", " ", "€", "abc", "-5", "1e3", ".", ".5", "5.", "12.3456", "1.23.45", "1.234.56", "1,234.567,89",
            "1234.567", "10000000.01", "99999999999999999999",
        )
        for (typed in unclear) assertNull(Cents.parse(typed), "“$typed”")
    }

    /** Copying a figure from the screen into a field must not change it. */
    @Test fun whatIsShownCanBeTypedBack() {
        for (cents in listOf(0L, 5L, 99L, 100L, 123456L, 99_999_999L)) assertEquals(Cents(cents), Cents.parse(Cents(cents).format()))
    }
}
