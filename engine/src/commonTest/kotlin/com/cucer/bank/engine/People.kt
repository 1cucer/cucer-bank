/*
 * Invented people with bank statements, for grading the forecasts. Nobody here is real.
 *
 * The first three kinds were at hand while the forecast was being built, and its constants were chosen with them.
 * The kinds in [strangers] were set aside for judging the result. Whoever changes a constant of the forecast should
 * look at [familiar] while doing so and at [strangers] only at the end, or the grade means nothing.
 */
package com.cucer.bank.engine

import kotlin.random.Random
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number
import kotlinx.datetime.plus

/** One kind of life. [day] gives what happens to a person on one date. */
class Kind(val name: String, private val life: (Random) -> (LocalDate) -> List<StatementLine>) {
    /** Everything that happens to one invented person between two days. The same [seed] is always the same person. */
    fun lines(seed: Int, from: LocalDate, to: LocalDate): List<StatementLine> {
        val day = life(Random(seed * 7919 + name.length))
        return (0..from.daysUntil(to)).flatMap { day(from.plus(it, DateTimeUnit.DAY)) }
    }
}

/** A payment out of the account, in whole cents. */
private fun out(date: LocalDate, label: String, cents: Long) = StatementLine(date, label, Cents(-cents))
private fun into(date: LocalDate, label: String, cents: Long) = StatementLine(date, label, Cents(cents))

/** Is [date] one of [length] days that begin on day [start] of the year? */
private fun within(date: LocalDate, start: Int, length: Int) = (date.dayOfYear - start + 366) % 366 < length

private val tidy = Kind("tidy") { random ->
    val often = random.nextInt(2, 9)
    val dearest = random.nextLong(2000, 9000);
    { date ->
        listOfNotNull(
            into(date, "Work", 260_000).takeIf { date.day == 27 },
            out(date, "Rent", 80_000).takeIf { date.day == 1 },
            out(date, "Shop", random.nextLong(300, dearest)).takeIf { random.nextInt(10) < often },
            out(date, "Repair", random.nextLong(8000, 30_000)).takeIf { random.nextInt(90) == 0 },
        )
    }
}

private val messy = Kind("messy") { random ->
    val often = random.nextInt(2, 9)
    val dearest = random.nextLong(2000, 9000)
    val trip = random.nextInt(365)
    val insuredDay = random.nextInt(1, 29)
    val insuredMonth = random.nextInt(1, 13)
    val fee = random.nextInt(3);
    { date ->
        val dear = if (date.month == Month.DECEMBER) 18 else 10
        listOfNotNull(
            into(date, "Work", 260_000).takeIf { date.day == 27 },
            out(date, "Rent", 80_000).takeIf { date.day == 1 },
            out(date, "Shop", random.nextLong(300, dearest) * dear / 10).takeIf { random.nextInt(10) < often },
            out(date, "Repair", random.nextLong(8000, 30_000)).takeIf { random.nextInt(90) == 0 },
            out(date, "Broadcast fee", 5508).takeIf { date.day == 15 && date.month.number % 3 == fee },
            out(date, "Car insurance", 52_000).takeIf { date.day == insuredDay && date.month.number == insuredMonth },
            out(date, "Trip", random.nextLong(6000, 16_000)).takeIf { within(date, trip, 8) },
        )
    }
}

/** Costs that creep up over the years, and a few weeks now and then in which everything goes wrong. */
private val drifting = Kind("drifting") { random ->
    val usual = random.nextLong(1500, 6000)
    val perYear = random.nextDouble(-0.05, 0.2)
    var badDays = 0
    val origin = LocalDate(2025, 1, 1);
    { date ->
        if (random.nextInt(150) == 0) badDays = random.nextInt(10, 30)
        if (badDays > 0) badDays--
        val pace = (1 + perYear * origin.daysUntil(date) / 365.0) * if (badDays > 0) 1.7 else 1.0
        listOfNotNull(
            into(date, "Work", 310_000).takeIf { date.day == 1 },
            out(date, "Rent", 95_000).takeIf { date.day == 3 },
            out(date, "Gym", 3990).takeIf { date.day == 10 },
            out(date, "Shop", (random.nextLong(usual / 3, usual * 2) * pace).toLong()).takeIf { random.nextInt(10) < 7 },
            out(date, "Car tax", 18_000).takeIf { date.day == 12 && date.month.number in listOf(2, 8) },
        )
    }
}

/** Two incomes, children, a cold winter, a long summer holiday, school in September and presents in December. */
private val family = Kind("family") { random ->
    val food = random.nextLong(4000, 9000)
    val holiday = random.nextInt(180, 225)
    val inspection = random.nextInt(365);
    { date ->
        val winter = date.month.number !in 4..9
        listOfNotNull(
            into(date, "Work A", 290_000).takeIf { date.day == 25 },
            into(date, "Work B", 160_000).takeIf { date.day == 30 },
            out(date, "Loan", 120_000).takeIf { date.day == 1 },
            out(date, "Heating", random.nextLong(16_000, 28_000)).takeIf { winter && date.day == 8 },
            out(date, "Supermarket", random.nextLong(food / 2, food * 2)).takeIf { date.dayOfWeek in listOf(DayOfWeek.TUESDAY, DayOfWeek.SATURDAY) },
            out(date, "Bakery", random.nextLong(300, 1800)).takeIf { random.nextInt(3) == 0 },
            out(date, "School things", random.nextLong(4000, 15_000)).takeIf { date.month == Month.SEPTEMBER && random.nextInt(5) == 0 },
            out(date, "Presents", random.nextLong(2000, 12_000)).takeIf { date.month == Month.DECEMBER && random.nextInt(3) == 0 },
            out(date, "Holiday", random.nextLong(7000, 22_000)).takeIf { within(date, holiday, 12) },
            out(date, "Garage", random.nextLong(20_000, 70_000)).takeIf { date.dayOfYear == inspection + 1 },
        )
    }
}

/** A little money, a semester fee twice a year, and weekends that cost more than the week. */
private val student = Kind("student") { random ->
    val night = random.nextLong(1500, 5000);
    { date ->
        val weekend = date.dayOfWeek.ordinal >= 4
        listOfNotNull(
            into(date, "Parents", 45_000).takeIf { date.day == 1 },
            into(date, "Bar job", random.nextLong(42_000, 60_000)).takeIf { date.day == 10 },
            out(date, "Room", 42_000).takeIf { date.day == 2 },
            out(date, "Semester fee", 31_000).takeIf { date.day == 14 && date.month.number in listOf(1, 7) },
            out(date, "Cafe", random.nextLong(250, 1200)).takeIf { random.nextInt(10) < 6 },
            out(date, "Night out", random.nextLong(night / 2, night * 2)).takeIf { weekend && random.nextInt(10) < 5 },
            out(date, "Train home", random.nextLong(4000, 9000)).takeIf { random.nextInt(45) == 0 },
        )
    }
}

/** A quiet life with a pension, in which health costs come in clusters. */
private val retired = Kind("retired") { random ->
    val usual = random.nextLong(1200, 3500)
    var ill = 0;
    { date ->
        if (random.nextInt(120) == 0) ill = random.nextInt(7, 40)
        if (ill > 0) ill--
        listOfNotNull(
            into(date, "Pension", 185_000).takeIf { date.day == 28 },
            out(date, "Rent", 62_000).takeIf { date.day == 1 },
            out(date, "Power", 7400).takeIf { date.day == 16 },
            out(date, "House insurance", 24_000).takeIf { date.day == 2 && date.month == Month.JANUARY },
            out(date, "Market", random.nextLong(usual / 2, usual * 2)).takeIf { random.nextInt(10) < 5 },
            out(date, "Pharmacy", random.nextLong(1000, 9000)).takeIf { ill > 0 && random.nextInt(4) == 0 },
        )
    }
}

/** Rare and dear purchases, on instinct, between long quiet stretches. */
private val impulsive = Kind("impulsive") { random ->
    val urge = random.nextInt(18, 40)
    val dear = random.nextLong(15_000, 45_000);
    { date ->
        listOfNotNull(
            into(date, "Work", 340_000).takeIf { date.day == 15 },
            out(date, "Rent", 110_000).takeIf { date.day == 1 },
            out(date, "Delivery", random.nextLong(1200, 4500)).takeIf { random.nextInt(10) < 4 },
            out(date, "Shopping", random.nextLong(dear / 4, dear * 2)).takeIf { random.nextInt(urge) == 0 },
            out(date, "Flight", random.nextLong(9000, 60_000)).takeIf { random.nextInt(130) == 0 },
        )
    }
}

val familiar = listOf(tidy, messy, drifting)
val strangers = listOf(family, student, retired, impulsive)

/**
 * How often "Free to spend" broke its promise, from 0 to 1, for [count] people of one kind.
 *
 * Each person is met once, on some day of the year, with as many days of statements as [history] allows. The app
 * learns from those, and then the following days really happen. The promise is broken when somebody who spent the
 * whole free amount at once would have gone below zero on any of them. The balance does not matter, because it moves
 * the promise and the outcome alike.
 */
fun Kind.brokenPromises(count: Int, history: IntRange = 92..490, luck: Luck = Luck.Standard, free: (Holding, LocalDate) -> Cents = { holding, today ->
    Outlook(Walks.simulate(today, holding.recurring, holding.spending, luck), RICH).freeToSpend()
}): Double {
    val account = Account("Everyday", own = true)
    val broken = (1..count).count { seed ->
        val random = Random(seed)
        val today = LocalDate(2026, 6, 1).plus(random.nextInt(365), DateTimeUnit.DAY)
        val lines = lines(seed, today.plus(-random.nextInt(history.first, history.last + 1), DateTimeUnit.DAY), today.plus(luck.days, DateTimeUnit.DAY))
        val (known, ahead) = lines.partition { it.date <= today }
        val ledger = Bank(today, listOf(Holding(account))).import(account, known, RICH).ledger
        val plan = Habits.learn(account, ledger, until = today)!!.applyTo(Holding(account))
        val changes = ahead.groupBy { it.date }.mapValues { (_, lines) -> lines.sumOf { it.amount.value } }
        val low = (0..luck.days).runningFold(0L) { sum, day -> sum + if (day == 0) 0L else changes[today.plus(day, DateTimeUnit.DAY)] ?: 0L }.min()
        RICH.value + low < free(plan, today).value
    }
    return broken / count.toDouble()
}

/** So much that every free amount is above zero and can be judged. */
private val RICH = Cents(100_000_000)
