package com.cucer.bank.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

class DebtTest {
    private val today = LocalDate(2027, 1, 2)
    private val account = Account("Main", own = true)
    private fun loan(payments: Int, each: Cents = 100.euros, interest: Double = 0.0, day: Int = 5) =
        Recurring(day, "Loan", -each, interest = interest).endingAfter(payments, today)

    @Test fun aLoanEndsWithItsLastPayment() {
        val loan = loan(3)
        assertEquals(LocalDate(2027, 3, 5), loan.until)
        assertTrue(loan.fallsOn(LocalDate(2027, 3, 5)))
        assertFalse(loan.fallsOn(LocalDate(2027, 4, 5)))
        assertEquals(3, Debt.of(loan, today)!!.payments)
        assertEquals(2, Debt.of(loan, LocalDate(2027, 1, 5))!!.payments)
        assertNull(Debt.of(loan, LocalDate(2027, 3, 5)))
    }

    /** 1,000 at 1 percent a month over 12 months is 88.85 each time, as any loan table says. */
    @Test fun interestIsTakenOutOfWhatIsOwed() {
        val debt = Debt.of(loan(12, Cents(8885), interest = 12.0), today)!!
        assertTrue(debt.owed.value in 99_990..100_010, "${debt.owed}")
        assertEquals(Cents(8885L * 12), debt.toPay)
        assertEquals(Cents.Zero, Debt.of(loan(12), today)!!.interest)
    }

    /** The bank books a loan to its end and then forgets it. */
    @Test fun theBankStopsPaying() {
        val bank = Bank(today, listOf(Holding(account, recurring = listOf(loan(2))))).setBalance(account, 1000.euros)
        val later = bank.settle(LocalDate(2027, 6, 1))
        assertEquals(800.euros, later.balance(account))
        assertTrue(later.holding(account).recurring.isEmpty())
        // And no future pays it a third time.
        val outlook = Outlook(Walks.simulate(today, bank.expected(account).recurring, Spending()), 1000.euros)
        assertEquals(800.euros, outlook.band(outlook.days).middle)
    }

    @Test fun anotherDayKeepsTheNumberOfPayments() {
        val moved = loan(3).onDay(31)
        assertEquals(LocalDate(2027, 3, 31), moved.until)
        assertEquals(3, Debt.of(moved, today)!!.payments)
    }

    @Test fun spendingIsCountedByMonthAndCategory() {
        fun line(month: Int, day: Int, name: String, euros: Int) = StatementLine(LocalDate(2027, month, day), name, -(euros.euros))
        val bank = Bank(LocalDate(2027, 2, 10), listOf(Holding(account)))
            .import(account, listOf(line(1, 30, "Lidl", 90), line(2, 3, "Lidl 12", 20), line(2, 9, "Rewe", 30), line(2, 9, "Osteria Roma", 40)), 500.euros)
            .pay(account, "Cinema", Bank.Merchant, 15.euros)
        assertEquals(mapOf(Category.Food to 50.euros, Category.GoingOut to 55.euros), bank.spentInMonth(account, bank.asOf))
    }
}
