package com.cucer.bank.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** One test for every fault that the second review of the calculations found. Each of them failed before its repair. */
class ReviewTest {
    private val today = LocalDate(2026, 12, 28)
    private val main = Account("Main", own = true)

    /** From 1 July to 31 August are 61 days, but only one first of the month lies between them. */
    @Test fun aGoalCountsTheMonthsInWhichMoneyCanReallyBePutAside() {
        val start = LocalDate(2026, 7, 1)
        for (by in listOf(LocalDate(2026, 8, 31), LocalDate(2026, 9, 30), LocalDate(2027, 1, 31))) for (day in 1..28) {
            val goal = Goal("Bike", 900.euros, by)
            val each = Reach.of(goal, Holding(main), Cents.Zero, start).perMonth
            val saved = Reach.of(goal, Holding(main, recurring = listOf(Recurring(day, "Saving", each))), Cents.Zero, start)
            assertEquals(1.0, saved.odds, "$each on day $day must be enough by $by")
        }
    }

    /** The fullest account may need its money itself. Another one that can spare some must still be found. */
    @Test fun helpComesFromAnAccountThatCanSpareIt() {
        val luck = Luck.draw(count = 300)
        val bank = Bank(today, listOf(Holding(main, recurring = listOf(Recurring(5, "Rent", -(500.euros)), Recurring(20, "Pay", 600.euros)))))
            .setBalance(main, 100.euros).open("Full", 5000.euros).open("Spare", 2000.euros)
            .let { bank -> bank.plan(bank.accounts[1]) { it.copy(recurring = listOf(Recurring(3, "Tax", -(4900.euros)))) } }
        val danger = assertNotNull(Danger.of(bank, main, luck))
        val move = danger.remedies.filterIsInstance<Remedy.Move>().single()
        assertEquals("Spare", move.from.name)
    }

    /** What is put aside is not a bill, so dearer bills do not make anybody save more. */
    @Test fun dearerBillsLeaveSavingsAlone() {
        val holding = Holding(main, recurring = listOf(Recurring(1, "Rent", -(1000.euros)), Recurring(2, "Sparplan", -(200.euros))))
        assertEquals(listOf(-(1100.euros), -(200.euros)), WhatIf(bills = 10).applyTo(holding).recurring.map { it.amount })
    }

    /** Some banks write a fee as what it takes away. It never makes a payment cheaper. */
    @Test fun aFeeWithAMinusIsStillPaid() {
        for (fee in listOf("1.50", "-1.50")) {
            val line = Statement.read("Date,Description,Amount,Fee\n2026-12-01,Hotel,-100.00,$fee\n").lines.single()
            assertEquals(Cents(-10_150), line.amount)
        }
    }

    /** An export that is read again must not count one payment twice because its name begins like a formula. */
    @Test fun aNameThatLooksLikeAFormulaSurvivesTheWayOutAndBack() {
        val lines = listOf("+Shop", "-Bar", "=Cafe", "@Home", "'Quoted").mapIndexed { at, name -> StatementLine(LocalDate(2026, 12, 1 + at), name, -(10.euros)) }
        val bank = Bank(today, listOf(Holding(main))).import(main, lines, 50.euros)
        val again = Statement.read(bank.ledger.toCsv(main)).lines
        assertEquals(lines, bank.newLines(main, lines).ifEmpty { lines })
        assertTrue(bank.newLines(main, again).none { line -> line.amount == -(10.euros) }, "${bank.newLines(main, again)}")
    }

    /** A landlord who collects rent and garage on two days of the month has two bills, and neither is a daily expense. */
    @Test fun twoBillsToOnePayeeAreBothFound() {
        val lines = (0..5).flatMap { month ->
            val first = LocalDate(2026, 7, 1).plus(month, DateTimeUnit.MONTH)
            listOf(StatementLine(first, "Landlord", -(900.euros)), StatementLine(first.plus(14, DateTimeUnit.DAY), "Landlord", -(80.euros)),
                StatementLine(first.plus(6, DateTimeUnit.DAY), "Market", -((31 + 7 * month).euros)), StatementLine(first.plus(20, DateTimeUnit.DAY), "Market", -((85 - 9 * month).euros)))
        }
        val bank = Bank(today, listOf(Holding(main))).import(main, lines, 3000.euros)
        val habits = assertNotNull(bank.learn(main))
        assertEquals(listOf(1 to -(900.euros), 15 to -(80.euros)), habits.regular.map { it.dayOfMonth to it.amount })
        assertEquals(1, habits.payees.count { it.label == "Landlord" })
        assertTrue(habits.spending!!.daily < 10.euros, "${habits.spending!!.daily}")
    }

    /** An employer who pays twice a month pays two regular incomes. Without them the forecast would show no income at all. */
    @Test fun payThatComesTwiceAMonthIsFound() {
        val lines = (0..4).flatMap { month ->
            val first = LocalDate(2026, 7, 5).plus(month, DateTimeUnit.MONTH)
            listOf(StatementLine(first, "Employer", 1200.euros), StatementLine(first.plus(15, DateTimeUnit.DAY), "Employer", 1200.euros))
        } + StatementLine(LocalDate(2026, 12, 5), "Employer", 1200.euros) + StatementLine(LocalDate(2026, 12, 20), "Employer", 1200.euros)
        val habits = assertNotNull(Bank(today, listOf(Holding(main))).import(main, lines, 3000.euros).learn(main))
        assertEquals(listOf(5 to 1200.euros, 20 to 1200.euros), habits.regular.map { it.dayOfMonth to it.amount })
    }
}
