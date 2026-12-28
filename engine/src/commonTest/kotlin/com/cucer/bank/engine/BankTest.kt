package com.cucer.bank.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.serialization.json.Json

/** The rules of the bank: what may be done with accounts, and what each operation leaves behind. */
class BankTest {
    private val today = LocalDate(2026, 12, 26)
    private val everyday = Account("Everyday", own = true)
    private val reserve = Account("Reserve", own = true)
    private val shop = Account("Shop")
    private val bank = Bank(today, listOf(Holding(everyday)))
        .setBalance(everyday, 100.euros)
        .open("Reserve", 50.euros)

    /** A payment and a transfer change who holds the money, but never how much there is in the world. */
    @Test fun moneyOnlyMoves() {
        val after = bank.pay(everyday, "Lunch", shop, Cents(1234)).transfer(reserve, everyday, 20.euros)
        assertEquals(Cents(10766), after.balance(everyday))
        assertEquals(30.euros, after.balance(reserve))
        assertEquals(Cents.Zero, after.ledger.total())
    }

    /** The whole balance can be paid, one cent more cannot, and neither can nothing. */
    @Test fun cannotPayMoreThanThereIs() {
        assertTrue(bank.canPay(everyday, 100.euros))
        assertFalse(bank.canPay(everyday, Cents(10001)))
        assertFalse(bank.canPay(everyday, Cents.Zero))
        assertFailsWith<IllegalArgumentException> { bank.pay(everyday, "Car", shop, 101.euros) }
        assertFailsWith<IllegalArgumentException> { bank.transfer(reserve, everyday, 51.euros) }
    }

    /** A shop is not an own account, so money can be paid to it but not moved or corrected there. */
    @Test fun moneyOnlyLeavesAndEntersKnownAccounts() {
        assertFailsWith<IllegalArgumentException> { bank.transfer(everyday, shop, 1.euros) }
        assertFailsWith<IllegalArgumentException> { bank.transfer(everyday, everyday, 1.euros) }
        assertFailsWith<IllegalArgumentException> { bank.setBalance(shop, 1.euros) }
    }

    /** A correction adds one entry at the end and leaves all earlier ones alone. */
    @Test fun settingABalanceCorrectsOpenlyAndKeepsTheHistory() {
        for (target in listOf(Cents(12345), Cents(7), Cents.Zero)) {
            val after = bank.setBalance(everyday, target)
            assertEquals(target, after.balance(everyday))
            assertEquals(bank.ledger.entries, after.ledger.entries.dropLast(1))
            assertEquals(50.euros, after.balance(reserve))
            assertEquals(Cents.Zero, after.ledger.total())
        }
        val confirmed = bank.setBalance(everyday, 100.euros)
        assertEquals(bank.ledger, confirmed.ledger, "a balance that is right needs no entry")
        assertEquals(today, confirmed.holding(everyday).checkedOn)
    }

    /** Two accounts called "Reserve" and "reserve" could not be told apart on the screen. */
    @Test fun accountNamesAreUnique() {
        assertFalse(bank.canOpen("reserve "))
        assertFalse(bank.canOpen("  "))
        assertTrue(bank.canOpen("Holiday"))
        assertFailsWith<IllegalArgumentException> { bank.open("RESERVE") }
        assertEquals(Cents.Zero, bank.open("Holiday").let { it.balance(it.accounts.last()) })
    }

    /** A promise is not a payment. It waits in order of date, and it cannot be made for today. */
    @Test fun schedulingDoesNotTouchTheLedger() {
        val late = Scheduled(LocalDate(2027, 2, 1), "B", 5.euros)
        val early = Scheduled(LocalDate(2027, 1, 1), "A", 5.euros)
        val after = bank.schedule(everyday, late).schedule(everyday, early)
        assertEquals(bank.ledger, after.ledger)
        assertEquals(listOf(early, late), after.holding(everyday).scheduled)
        assertEquals(emptyList(), after.holding(reserve).scheduled)
        assertFailsWith<IllegalArgumentException> { bank.schedule(everyday, Scheduled(today, "Now", 5.euros)) }
    }

    /** Two equal promises are two payments, so cancelling takes back only one. */
    @Test fun cancellingDropsOneOfTwoEqualPayments() {
        val payment = Scheduled(LocalDate(2027, 2, 1), "Twice", 5.euros)
        val twice = bank.schedule(everyday, payment).schedule(everyday, payment)
        assertEquals(listOf(payment), twice.cancel(everyday, payment).holding(everyday).scheduled)
    }

    /** Five weeks pass at once. Every item is booked on its own date, and what lies later stays a promise. */
    @Test fun settlingBooksWhatFellDueOnItsOwnDay() {
        val planned = bank
            .plan(everyday) { it.copy(recurring = listOf(Recurring(1, "Rent", -(30.euros)), Recurring(31, "Salary", 80.euros))) }
            .schedule(everyday, Scheduled(LocalDate(2027, 1, 10), "Lens", 25.euros))
            .schedule(everyday, Scheduled(LocalDate(2027, 3, 10), "Later", 1.euros))
        val after = planned.settle(LocalDate(2027, 2, 1))
        val booked = after.ledger.entries.drop(planned.ledger.entries.size).map { it.date to it.label }
        assertEquals(
            listOf(
                LocalDate(2026, 12, 31) to "Salary", LocalDate(2027, 1, 1) to "Rent", LocalDate(2027, 1, 10) to "Lens",
                LocalDate(2027, 1, 31) to "Salary", LocalDate(2027, 2, 1) to "Rent",
            ),
            booked,
        )
        assertEquals((100 + 80 - 30 - 25 + 80 - 30).euros, after.balance(everyday))
        assertEquals(listOf("Later"), after.holding(everyday).scheduled.map { it.label })
        assertEquals(Cents.Zero, after.ledger.total())
    }

    /** It must not matter how often a person opens the app. */
    @Test fun settlingInStepsEqualsSettlingAtOnce() {
        val planned = bank.plan(everyday) { it.copy(recurring = listOf(Recurring(30, "Rent", -(30.euros)))) }
        val end = LocalDate(2027, 5, 3)
        var stepped = planned
        for (month in 1..5) stepped = stepped.settle(LocalDate(2027, month, 3))
        assertEquals(planned.settle(end), stepped)
        assertSame(stepped, stepped.settle(end))
        assertSame(stepped, stepped.settle(today))
    }

    /** The app shows a balance below zero when that is what the plan leads to. */
    @Test fun aDuePaymentIsBookedEvenWithoutTheMoney() {
        val after = bank.schedule(everyday, Scheduled(LocalDate(2026, 12, 27), "Car", 300.euros)).settle(LocalDate(2026, 12, 27))
        assertEquals(-(200.euros), after.balance(everyday))
    }

    /** Income on one side, bills and spending on the other, and a scale that is even when both are empty. */
    @Test fun theMonthlyBalanceWeighsInAgainstOut() {
        val holding = Holding(everyday, recurring = listOf(
            Recurring(1, "Salary", 3000.euros), Recurring(1, "Rent", -(900.euros)), Recurring(2, "Phone", -(100.euros)),
        ))
        assertEquals(MonthlyBalance(3000.euros, 1000.euros, Cents.Zero), holding.month)
        assertEquals(2000.euros, holding.month.left)
        assertEquals(0.5, holding.month.lean)
        assertEquals(0.0, Holding(everyday).month.lean)
        assertEquals(-1.0, Holding(everyday, Spending(10.euros)).month.lean)
        val yearly = Holding(everyday, recurring = listOf(Recurring(2, "Insurance", -(600.euros), every = 12)))
        assertEquals(50.euros, yearly.month.bills, "a yearly bill weighs a twelfth each month")
    }

    /** Figures saved before the app knew rarer bills are still read, and every item in them is a monthly one. */
    @Test fun olderFilesAreStillRead() {
        assertEquals(Recurring(1, "Rent", -(5.euros)), Json.decodeFromString<Recurring>("""{"dayOfMonth":1,"label":"Rent","amount":-500}"""))
        val rhythm = Json.decodeFromString<Rhythm>("""{"weekdays":[1,2],"weekends":[3]}""")
        assertEquals(Rhythm(listOf(1, 2), listOf(3)), rhythm)
    }

    /** Nothing is lost between closing the app and opening it. */
    @Test fun aSavedBankComesBackTheSame() {
        val full = bank
            .plan(everyday) { it.copy(spending = Spending(43.euros, true), recurring = listOf(Recurring(31, "Rent", -(1.euros)))) }
            .schedule(everyday, Scheduled(LocalDate(2027, 2, 1), "Lens", 5.euros))
        assertEquals(full, Json.decodeFromString<Bank>(Json.encodeToString(full)))
    }

    /** The rules also hold for a file that was damaged or edited by hand. */
    @Test fun aSavedBankThatBreaksTheRulesIsRefused() {
        val text = Json.encodeToString(bank)
        val broken = text.replace("\"amount\":10000", "\"amount\":-10000")
        assertTrue(text != broken)
        assertFailsWith<IllegalArgumentException> { Json.decodeFromString<Bank>(broken) }
    }

    /** Daily spending is never booked, so an old balance must not be taken for today's. */
    @Test fun theForecastDoesNotTrustAnOldBalance() {
        val spender = bank.plan(everyday) { it.copy(spending = Spending(20.euros)) }.setBalance(everyday, 500.euros)
        val later = spender.settle(LocalDate(today.year + 1, 1, 5))
        val days = today.daysUntil(later.asOf)
        assertEquals(500.euros, later.balance(everyday), "the ledger holds only what is known")
        assertEquals(500.euros - (20 * days).euros, later.likelyBalance(everyday))
        assertEquals(400.euros, later.setBalance(everyday, 400.euros).likelyBalance(everyday))
    }
}
