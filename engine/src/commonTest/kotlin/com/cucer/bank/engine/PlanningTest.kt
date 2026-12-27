package com.cucer.bank.engine

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/** Goals, warnings with their remedies, standing transfers and instalments. */
class PlanningTest {
    private val today = LocalDate(2026, 12, 26)
    private val everyday = Account("Everyday", own = true)
    private val reserve = Account("Reserve", own = true)
    private val luck = Luck.draw(count = 500)
    private val plan = Holding(
        everyday, Spending(45.euros, surprises = true),
        listOf(Recurring(15, "Salary", 2900.euros), Recurring(1, "Rent", -(1150.euros)), Recurring(5, "Loan", -(240.euros))),
    )
    private fun bank(balance: Cents, saved: Cents = Cents.Zero) =
        Bank(today, listOf(plan)).setBalance(everyday, balance).open("Reserve", saved)

    @Test fun aGoalWithoutLuckIsCertainOneWayOrTheOther() {
        val saver = Holding(reserve, recurring = listOf(Recurring(1, "Saving", 100.euros)))
        fun reach(target: Int) = Reach.of(Goal("Bike", target.euros, LocalDate(2027, 3, 31)), saver, 500.euros, today)
        // The first of January, February and March: three times 100 on top of 500.
        assertEquals(Reach(1.0, 800.euros, Cents.Zero, 95), reach(800))
        val short = reach(900)
        assertEquals(0.0, short.odds)
        assertEquals(100.euros, short.missing)
        assertEquals(33.euros, short.perMonth, "100 over 3.12 months is 32.04, and a goal is not met by rounding down")
    }

    @Test fun puttingAsideWhatIsMissingMakesAGoalSure() {
        val goal = Goal("Trip", 3000.euros, LocalDate(2027, 6, 20))
        val reach = Reach.of(goal, plan, 2000.euros, today)
        assertTrue(reach.odds < Reach.SURE && reach.missing > Cents.Zero, "$reach")
        val after = Reach.of(goal, plan, 2000.euros + reach.missing, today)
        assertTrue(abs(after.odds - Reach.SURE) < 0.005, "$after")
        assertEquals(Cents.Zero, after.missing)
    }

    @Test fun aPaymentAfterTheGoalDoesNotCountAgainstIt() {
        val goal = Goal("Trip", 1000.euros, LocalDate(2027, 2, 1))
        fun likely(date: LocalDate) = Reach.of(goal, plan.copy(scheduled = listOf(Scheduled(date, "Sofa", 700.euros))), 2000.euros, today).likely
        assertEquals(700.euros, likely(LocalDate(2027, 2, 2)) - likely(LocalDate(2027, 2, 1)))
        assertFailsWith<IllegalArgumentException> { Reach.of(goal.copy(by = today), plan, 1.euros, today) }
    }

    @Test fun aSafeAccountHasNoWarning() = assertNull(Danger.of(bank(9000.euros), everyday, luck))

    @Test fun everyRemedyKeepsItsPromise() {
        val bank = bank(2000.euros, saved = 5000.euros)
        val danger = assertNotNull(Danger.of(bank, everyday, luck))
        fun Bank.outlook() = expected(everyday).let { Outlook(Walks.simulate(today, it.recurring, it.spending, luck), balance(everyday), it.scheduled) }
        assertEquals(bank.outlook().risk(), danger.risk)
        assertTrue(bank.outlook().below(danger.day) > Outlook.ACCEPTED_RISK)
        assertTrue((0 until danger.day).all { bank.outlook().below(it) <= Outlook.ACCEPTED_RISK }, "the first such day")
        assertTrue(danger.remedies.any { it is Remedy.Move })
        assertTrue(danger.remedies.any { it is Remedy.SpendLess })
        for (remedy in danger.remedies) {
            val done = when (remedy) {
                is Remedy.Move -> bank.transfer(remedy.from, everyday, remedy.amount)
                is Remedy.SpendLess -> bank.plan(everyday) { it.copy(spending = it.spending.copy(daily = remedy.daily)) }
                is Remedy.Shift -> bank.plan(everyday) { it.copy(recurring = it.recurring - remedy.item + remedy.item.copy(dayOfMonth = remedy.dayOfMonth)) }
            }
            assertEquals(done.outlook().risk(), remedy.risk, "$remedy")
            assertTrue(remedy.risk < danger.risk)
        }
        assertTrue(danger.remedies.first().risk <= Outlook.ACCEPTED_RISK)
    }

    /** Two bills are due before the next salary and cost more than there is. Buying less food cannot change that. */
    @Test fun aRemedyThatCannotHelpIsNotOffered() {
        val danger = assertNotNull(Danger.of(bank(1300.euros), everyday, luck))
        assertTrue(danger.remedies.none { it is Remedy.SpendLess || it is Remedy.Move }, "${danger.remedies}")
    }

    @Test fun moneyIsNotTakenFromAnAccountThatNeedsIt() {
        val bank = bank(1300.euros, saved = 5000.euros).plan(reserve) { it.copy(recurring = listOf(Recurring(3, "Tuition", -(2400.euros)))) }
        assertTrue(assertNotNull(Danger.of(bank, everyday, luck)).remedies.none { it is Remedy.Move })
    }

    @Test fun aStandingTransferIsFeltOnBothSides() {
        val saving = Standing(16, "Saving", everyday, reserve, 200.euros)
        val bank = bank(2000.euros).repeat(saving)
        assertEquals(Recurring(16, "Saving", -(200.euros)), bank.expected(everyday).recurring.last())
        assertEquals(listOf(Recurring(16, "Saving", 200.euros)), bank.expected(reserve).recurring)
        assertEquals(plan.recurring, bank.holding(everyday).recurring, "the account's own plan is not changed")
        val later = bank.settle(LocalDate(2027, 2, 16))
        assertEquals(400.euros, later.balance(reserve))
        assertEquals(Cents.Zero, later.ledger.total())
        assertEquals(400.euros, later.stop(saving).settle(LocalDate(2027, 5, 1)).balance(reserve))
        assertFailsWith<IllegalArgumentException> { bank.repeat(saving.copy(to = Account("Elsewhere"))) }
    }

    @Test fun instalmentsAddUpToTheCent() {
        val parts = instalments(Cents(100_00), 3, LocalDate(2027, 1, 31))
        assertEquals(listOf(Part(0, Cents(3334)), Part(28, Cents(3333)), Part(59, Cents(3333))), parts)
        assertFailsWith<IllegalArgumentException> { instalments(Cents(2), 3, today) }
    }

    @Test fun partsAreJudgedLikeOnePaymentWhenThereIsOnlyOne() {
        val outlook = Outlook(Walks.simulate(today, plan.recurring, plan.spending, luck), 1500.euros)
        for (day in listOf(0, 20, 60)) for (amount in listOf(0, 300, 900)) {
            assertEquals(outlook.risk(amount.euros, day), outlook.risk(listOf(Part(day, amount.euros))))
        }
        assertTrue(outlook.risk(instalments(900.euros, 3, today)) <= outlook.risk(900.euros))
    }

    @Test fun whatIsMissingIsExactlyEnough() {
        val walks = Walks.simulate(today, plan.recurring, plan.spending, luck)
        val missing = Outlook(walks, 800.euros).missing()
        assertTrue(Outlook(walks, 800.euros + missing).risk() <= Outlook.ACCEPTED_RISK)
        assertTrue(Outlook(walks, 800.euros + missing - Cents(1)).risk() > Outlook.ACCEPTED_RISK)
    }
}
