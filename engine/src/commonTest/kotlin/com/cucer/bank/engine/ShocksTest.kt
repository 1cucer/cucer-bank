package com.cucer.bank.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/** What goes wrong, checked first on lives without luck, where the answer can be worked out by hand. */
class ShocksTest {
    private val today = LocalDate(2026, 12, 28)
    private val luck = Luck.draw(count = 300)
    private val pay = Recurring(1, "Pay", 1500.euros)
    private val rent = Recurring(10, "Rent", -(1000.euros))

    private fun shocks(balance: Int, spending: Spending = Spending(), vararg items: Recurring): Shocks {
        val holding = Holding(Account("Everyday", own = true), spending, items.toList())
        val now = Outlook(Walks.simulate(today, holding.recurring, holding.spending, luck), balance.euros)
        return Shocks.of(holding, balance.euros, now, luck)
    }

    /** On 10 January 1,000 are due. Whoever has them gets over a late pay and even over a lost one, since each pay brings 500 more. */
    @Test fun onlyWhatIsMissingOnTheDayCounts() {
        assertEquals(Shock.entries.toSet(), shocks(1000, items = arrayOf(pay, rent)).withstood)
        // One euro less is not enough. The dearer rent is still paid, because the pay comes before it.
        assertEquals(setOf(Shock.DearerLife), shocks(999, items = arrayOf(pay, rent)).withstood)
    }

    /** The bills are a little larger than the pay. A lost pay is missing in March, while a late one is back by then. */
    @Test fun lateIsNotLost() {
        val shocks = shocks(1700, items = arrayOf(pay, rent.copy(amount = -(1600.euros))))
        assertEquals(0.0, shocks.risks[Shock.LatePay])
        assertEquals(1.0, shocks.risks[Shock.LostPay])
    }

    /** Without income the account pays two rents and fails at the third, on 10 March. */
    @Test fun theLastDayIsTheOneOnWhichTheMoneyIsMissing() {
        assertEquals(72, shocks(2500, items = arrayOf(pay, rent)).lastsUntil)
        assertNull(shocks(9000, items = arrayOf(pay, rent)).lastsUntil, "longer than the app looks ahead")
        assertEquals(13, shocks(0, items = arrayOf(rent)).lastsUntil, "at the first bill")
    }

    /** Nothing can be late that never comes, nor something that comes in half a year. */
    @Test fun withoutPayThereIsNoneToLose() {
        val none = setOf(Shock.SuddenBill, Shock.DearerLife)
        assertEquals(none, shocks(5000, items = arrayOf(rent)).risks.keys)
        assertEquals(none, shocks(5000, items = arrayOf(rent, Recurring(1, "Bonus", 900.euros, every = 12, month = 6))).risks.keys)
    }

    /** With luck in play, no shock makes an account safer, a late pay is never worse than a lost one, and more money never hurts. */
    @Test fun shocksOnlyEverHurt() {
        val life = Spending(12.euros, surprises = true)
        var before: Shocks? = null
        for (balance in listOf(100, 500, 1000, 2000, 4000)) {
            val shocks = shocks(balance, life, pay, rent)
            val calm = Outlook(Walks.simulate(today, listOf(pay, rent), life, luck), balance.euros).risk()
            assertTrue(shocks.risks.values.all { it >= calm }, "$balance: $shocks")
            assertTrue(shocks.risks.getValue(Shock.LatePay) <= shocks.risks.getValue(Shock.LostPay), "$balance: $shocks")
            before?.let { poorer -> for ((shock, risk) in shocks.risks) assertTrue(risk <= poorer.risks.getValue(shock), "$shock at $balance") }
            before = shocks
        }
    }
}
