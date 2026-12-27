package com.cucer.bank.engine

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/** Importing a statement, learning from it, and grading the forecasts against it. */
class HabitsTest {
    private val everyday = Account("Everyday", own = true)
    private val start = LocalDate(2026, 1, 1)
    private val today = LocalDate(2026, 12, 26)
    private val bank = Bank(today, listOf(Holding(everyday))).setBalance(everyday, 1000.euros)

    private fun day(month: Int, day: Int) = LocalDate(2026, month, day)

    /** A year of an invented person: a salary, a rent, a subscription that got dearer, and shopping. */
    private val year: List<StatementLine> = buildList {
        val random = Random(7)
        for (month in 1..12) {
            add(StatementLine(day(month, 15), "Example Works", 2500.euros))
            add(StatementLine(day(month, 1), "Rent", -(900.euros)))
            add(StatementLine(day(month, 7), "Music", if (month < 10) Cents(-999) else Cents(-1299)))
        }
        for (offset in 0 until start.daysUntil(today)) {
            val date = start.plus(offset, DateTimeUnit.DAY)
            if (random.nextInt(3) > 0) add(StatementLine(date, "Market ${1000 + random.nextInt(9000)}", Cents(-(1000L + random.nextInt(8000)))))
        }
    }.filter { it.date <= today }

    /** After an import the balance is the one the bank shows, today and on every day in the past. */
    @Test fun importingKeepsTheBalanceThePersonConfirmed() {
        val after = bank.import(everyday, year, 1234.euros)
        assertEquals(1234.euros, after.balance(everyday))
        assertEquals(Cents.Zero, after.ledger.total())
        assertEquals(year.size, after.ledger.entries.count { it.origin == Origin.Imported })
        // The balance set today stood for all these payments. Every day in the past must show its own balance.
        assertEquals(1234.euros - year.filter { it.date > day(6, 30) }.map { it.amount }.sum(), after.ledger.balance(everyday, day(6, 30)))
        val onRentDay = after.ledger.balance(everyday, day(3, 1)) - after.ledger.balance(everyday, day(2, 28))
        assertEquals(year.filter { it.date == day(3, 1) }.map { it.amount }.sum(), onRentDay)
    }

    /** People download March, and later March and April. No payment may count twice, and no real one may vanish. */
    @Test fun overlappingStatementsCountOnce() {
        val coffee = StatementLine(day(5, 2), "Coffee", Cents(-300))
        val once = bank.import(everyday, listOf(coffee, coffee), 500.euros)
        assertEquals(2, once.ledger.entries.count { it.origin == Origin.Imported }, "two equal coffees are two payments")
        assertEquals(once, once.import(everyday, listOf(coffee), 500.euros))
        assertEquals(listOf(coffee), once.newLines(everyday, listOf(coffee, coffee, coffee)))
    }

    /**
     * A planned rent and a typed purchase give way to the lines that prove them. A different purchase stays its
     * own.
     */
    @Test fun aStatementReplacesWhatWasOnlyAssumed() {
        val planned = Bank(day(3, 30), listOf(Holding(everyday, recurring = listOf(Recurring(1, "Rent", -(900.euros))))))
            .setBalance(everyday, 2000.euros).settle(day(4, 5)).pay(everyday, "Shoes", Bank.Merchant, 80.euros)
        val real = listOf(StatementLine(day(4, 2), "Landlord", -(910.euros)), StatementLine(day(4, 5), "Shoe shop", -(80.euros)), StatementLine(day(4, 5), "Hats", -(81.euros)))
        val after = planned.import(everyday, real, 1000.euros)
        val names = after.ledger.entries.map { it.label }
        assertTrue("Rent" !in names && "Shoes" !in names, "$names")
        assertTrue("Landlord" in names && "Shoe shop" in names && "Hats" in names)
        assertEquals(1000.euros, after.balance(everyday))
    }

    /** What the bank announces for tomorrow has not happened yet. */
    @Test fun aStatementFromTheFutureIsNotBooked() {
        assertTrue(bank.newLines(everyday, listOf(StatementLine(LocalDate(2027, 1, 1), "Later", 1.euros))).isEmpty())
    }

    /** Bills and salary are found with their day and present price, and a recent change of price is reported. */
    @Test fun findsWhatComesBackEveryMonth() {
        val habits = assertNotNull(Habits.learn(everyday, bank.import(everyday, year, 1000.euros).ledger))
        assertEquals(
            listOf(Recurring(1, "Rent", -(900.euros)), Recurring(7, "Music", Cents(-1299)), Recurring(15, "Example Works", 2500.euros)),
            habits.regular,
        )
        assertEquals(listOf(PriceChange("Music", Cents(999), Cents(1299), day(10, 7))), Habits.learn(everyday, bank.import(everyday, year.filter { it.date <= day(10, 31) }, 0.euros).ledger)?.priceChanges)
        assertTrue(habits.priceChanges.isEmpty(), "an old change is not news")
        assertEquals(3, habits.payees.size, "the rent, the music, and all the markets as one name")
        assertEquals(-year.filter { it.amount < Cents.Zero }.map { it.amount }.sum(), habits.payees.map { it.total }.sum())
    }

    /** The 30th, the 28th and the 1st are all the end of a month, not its middle. */
    @Test fun aSalaryAtTheEndOfTheMonthStaysThere() {
        val pay = listOf(day(1, 30), day(2, 28), day(4, 1), day(4, 30)).map { StatementLine(it, "Pay", 2000.euros) }
        val found = assertNotNull(Habits.learn(everyday, bank.import(everyday, pay, 0.euros).ledger)).regular.single()
        assertTrue(found.dayOfMonth >= 29, "day ${found.dayOfMonth}")
    }

    /** What the simulation spends must match what the person really spent, within a few percent. */
    @Test fun learnedSpendingRepeatsTheRealAverage() {
        val habits = assertNotNull(Habits.learn(everyday, bank.import(everyday, year, 1000.euros).ledger))
        val spending = assertNotNull(habits.spending)
        val real = -year.filter { it.label.startsWith("Market") }.map { it.amount }.sum().value / habits.days.toDouble()
        assertTrue(abs(spending.daily.value - real) < real * 0.05, "$real, learned ${spending.daily}")
        val luck = Luck.draw(days = 120, count = 1500, seed = 3)
        val walks = Walks.simulate(today, emptyList(), spending, luck)
        val simulated = -(0 until luck.count).sumOf { walks[it, 120] } / luck.count / 120.0
        val expected = spending.perMonth.value / Spending.DAYS_PER_MONTH
        assertTrue(abs(simulated - expected) < expected * 0.04, "simulated $simulated, expected $expected")
    }

    /** Six weeks are not enough to know a person, and nothing imported teaches nothing. */
    @Test fun tooFewDaysTeachNothingAboutSpending() {
        val short = year.filter { it.date < day(2, 15) }
        assertNull(assertNotNull(Habits.learn(everyday, bank.import(everyday, short, 0.euros).ledger)).spending)
        assertNull(Habits.learn(everyday, bank.ledger), "nothing was imported")
    }

    /** The person lives the same way all year, so an honest 9 in 10 must come out near 9 in 10. */
    @Test fun forecastsHoldAboutAsOftenAsTheyClaim() {
        val checks = Check.all(everyday, bank.import(everyday, year, 1000.euros).ledger)
        assertEquals(26, checks.size)
        assertTrue(checks.count { it.held } >= checks.size * 0.75, "${checks.count { it.held }} of ${checks.size}")
        val last = checks.last()
        assertEquals(31, last.bands.size)
        assertEquals(31, last.actual.size)
        assertEquals(last.actual.first(), last.bands.first().middle, "both start from the same balance")
    }

    /** One person proves little, so forty different ones are graded. The promise is 90 in 100, and a little more is on the careful side. */
    @Test fun theClaimHoldsAcrossManyPeople() {
        val checks = (1..40).flatMap { seed ->
            val random = Random(seed)
            val often = random.nextInt(2, 9)
            val dearest = random.nextInt(2000, 9000)
            val lines = (0..300).map { start.plus(it, DateTimeUnit.DAY) }.flatMap { date ->
                listOfNotNull(
                    StatementLine(date, "Work", 2600.euros).takeIf { date.day == 27 },
                    StatementLine(date, "Rent", -(800.euros)).takeIf { date.day == 1 },
                    StatementLine(date, "Shop", Cents(-random.nextLong(300, dearest.toLong()))).takeIf { random.nextInt(10) < often },
                    StatementLine(date, "Repair", Cents(-random.nextLong(8000, 30000))).takeIf { random.nextInt(90) == 0 },
                )
            }
            Check.all(everyday, bank.import(everyday, lines, 1000.euros).ledger)
        }
        val share = checks.count { it.held } / checks.size.toDouble()
        println("Tidy lives: ${checks.count { it.held }} of ${checks.size} forecasts held")
        assertTrue(share in 0.88..0.97, "$share of ${checks.size}")
    }

    /**
     * Real lives are less tidy: a fee every three months, an insurance once a year, a week away, and a December
     * in which everything costs more. The promise must hold for these people too, and not only for tidy ones.
     */
    @Test fun theClaimHoldsForMessyLives() {
        val checks = (1..60).flatMap { seed ->
            val random = Random(seed)
            val often = random.nextInt(2, 9)
            val dearest = random.nextInt(2000, 9000)
            val trip = random.nextInt(365)
            val insured = LocalDate(2026, 1, 1).plus(random.nextInt(365), DateTimeUnit.DAY)
            val end = LocalDate(2026, 1, 15).plus(seed * 37 % 365, DateTimeUnit.DAY)
            val lines = (-330..0).map { end.plus(it, DateTimeUnit.DAY) }.flatMap { date ->
                val dear = if (date.month == Month.DECEMBER) 18 else 10
                listOfNotNull(
                    StatementLine(date, "Work", 2600.euros).takeIf { date.day == 27 },
                    StatementLine(date, "Rent", -(800.euros)).takeIf { date.day == 1 },
                    StatementLine(date, "Shop", Cents(-random.nextLong(300, dearest.toLong()) * dear / 10)).takeIf { random.nextInt(10) < often },
                    StatementLine(date, "Repair", Cents(-random.nextLong(8000, 30000))).takeIf { random.nextInt(90) == 0 },
                    StatementLine(date, "Broadcast fee", Cents(-5508)).takeIf { date.day == 15 && date.month.ordinal % 3 == seed % 3 },
                    StatementLine(date, "Car insurance", -(520.euros)).takeIf { date.day == insured.day && date.month == insured.month },
                    StatementLine(date, "Trip", Cents(-random.nextLong(6000, 16000))).takeIf { (date.dayOfYear - trip + 366) % 366 < 8 },
                )
            }
            Check.all(everyday, Bank(end, listOf(Holding(everyday))).import(everyday, lines, 1000.euros).ledger)
        }
        val share = checks.count { it.held } / checks.size.toDouble()
        println("Messy lives: ${checks.count { it.held }} of ${checks.size} forecasts held")
        assertTrue(share in 0.86..0.96, "$share of ${checks.size}")
    }

    /** Learns from these payments and nothing else, on the last day of 2026. */
    private fun learned(vararg lines: StatementLine, known: List<Recurring> = emptyList()): Habits {
        val end = LocalDate(2026, 12, 31)
        val ledger = Bank(end, listOf(Holding(everyday))).import(everyday, lines.toList(), 0.euros).ledger
        return assertNotNull(Habits.learn(everyday, ledger, until = end, known = known))
    }

    /** Bills that come less often than every month are found too, each with the month it belongs to. */
    @Test fun findsRarerBills() {
        val fee = listOf(2, 5, 8, 11).map { StatementLine(day(it, 15), "Broadcast fee", Cents(-5508)) }
        val tax = listOf(LocalDate(2025, 9, 1), day(3, 1), day(8, 31)).map { StatementLine(it, "Car tax", -(90.euros)) }
        val insurance = listOf(StatementLine(LocalDate(2025, 1, 2), "Insurance", -(500.euros)), StatementLine(day(1, 2), "Insurance", -(520.euros)))
        val habits = learned(*(fee + tax + insurance).toTypedArray())
        val found = habits.regular.associateBy { it.label }
        assertEquals(mapOf("Insurance" to (12 to 1), "Car tax" to (6 to 9), "Broadcast fee" to (3 to 11)), found.mapValues { (_, it) -> it.every to it.month })
        assertEquals(-(520.euros), found.getValue("Insurance").amount, "a bill is what it costs now")
        assertEquals(LocalDate(2027, 1, 2), found.getValue("Insurance").next(LocalDate(2026, 12, 31)))
    }

    /** One payment cannot show a rhythm, so the app asks. The answer takes it out of the daily spending. */
    @Test fun asksAboutALargePaymentSeenOnce() {
        val daily = (0 until 300).map { StatementLine(day(1, 1).plus(it, DateTimeUnit.DAY), "Shop", -(20.euros)) }.toTypedArray()
        val insurance = StatementLine(day(6, 10), "Insurance", -(520.euros))
        val before = learned(*daily, insurance)
        val asked = before.seenOnce.single()
        assertEquals(Recurring(10, "Insurance", -(520.euros), every = 12, month = 6), asked)
        val after = learned(*daily, insurance, known = listOf(asked))
        assertTrue(after.seenOnce.isEmpty())
        assertTrue(assertNotNull(after.spending).daily < assertNotNull(before.spending).daily)
        val plan = after.applyTo(Holding(everyday, recurring = listOf(asked, Recurring(1, "Guess", -(5.euros)))))
        assertTrue(asked in plan.recurring, "learning must not remove what the person said")
    }

    /** The less of a year was seen, the more room is left for bills that nobody has seen yet. */
    @Test fun aShortHistoryLeavesRoomForYearlyBills() {
        fun unseen(days: Int) = learned(*(1..days).map { StatementLine(LocalDate(2026, 12, 31).plus(-it, DateTimeUnit.DAY), "Shop", -(20.euros)) }.toTypedArray()).spending?.rhythm?.unseen
        assertTrue(assertNotNull(unseen(80)) > assertNotNull(unseen(200)))
        assertEquals(0.0, unseen(400))
    }

    /** Two equal rents a month apart are a bill. Two dinners of different price are not. */
    @Test fun twoEqualPaymentsAreAPlanAndTwoDinnersAreNot() {
        val lines = listOf(StatementLine(day(1, 1), "Rent", -(900.euros)), StatementLine(day(2, 1), "Rent", -(900.euros)), StatementLine(day(1, 5), "Osteria", -(40.euros)), StatementLine(day(2, 6), "Osteria", -(55.euros)))
        assertEquals(listOf("Rent"), assertNotNull(Habits.learn(everyday, bank.import(everyday, lines, 0.euros).ledger)).regular.map { it.label })
    }

    /**
     * A later repair must not change an earlier forecast, or the app would be grading itself with the answers
     * at hand.
     */
    @Test fun aForecastKnowsNothingOfWhatCameAfterIt() {
        val checks = Check.all(everyday, bank.import(everyday, year, 1000.euros).ledger)
        val at = checks.indexOfLast { it.held }
        val shock = StatementLine(checks[at].start.plus(10, DateTimeUnit.DAY), "Roof repair", -(5000.euros))
        val again = Check.all(everyday, bank.import(everyday, year + shock, 1000.euros).ledger)[at]
        fun Check.shape() = bands.map { it.high - it.low }
        assertEquals(checks[at].shape(), again.shape())
        assertTrue(!again.held, "a repair nobody could foresee breaks the forecast")
    }
}
