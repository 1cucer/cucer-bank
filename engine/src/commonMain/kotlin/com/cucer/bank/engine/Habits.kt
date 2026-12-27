package com.cucer.bank.engine

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.DateTimeUnit

/** Everything paid to one name. */
data class Payee(val label: String, val total: Cents, val times: Int)

/** A monthly bill whose latest payment differs from the one before it. */
data class PriceChange(val label: String, val before: Cents, val now: Cents, val since: LocalDate)

/**
 * What the bank statements say about a person: what comes back every month, what the days cost, and where
 * the money goes. Only imported entries count, because everything else is a plan or a guess.
 */
class Habits private constructor(
    // The first and the last day that the statements cover.
    val from: LocalDate,
    val to: LocalDate,
    /** Income and bills that came every month. */
    val monthly: List<Recurring>,
    /** All other spending, day by day, or null when the statements cover too few days to know. */
    val spending: Spending?,
    /** Where the money went, the largest first. */
    val payees: List<Payee>,
    // Bills that cost something else than the time before.
    val priceChanges: List<PriceChange>,
) {
    /** How many days that is, both ends included. */
    val days: Int get() = from.daysUntil(to) + 1

    /** The plan of [holding] with everything that was learned put in the place of what was guessed. */
    fun applyTo(holding: Holding): Holding = holding.copy(
        recurring = monthly.ifEmpty { holding.recurring },
        spending = spending ?: holding.spending,
    )

    companion object {
        /** Eight weeks: every weekday and weekend day was seen several times, and a monthly bill twice. */
        const val ENOUGH_DAYS = 56

        /** Learns from what was known on the day [until], or from everything. Null when nothing was imported. */
        fun learn(account: Account, ledger: Ledger, until: LocalDate? = null): Habits? {
            val seen = ledger.entries.filter {
                it.origin == Origin.Imported && it.changeOf(account) != Cents.Zero && (until == null || it.date <= until)
            }.sortedBy { it.date }
            if (seen.isEmpty()) return null
            val from = seen.first().date
            val to = until ?: seen.last().date

            val series = seen.groupBy { it.otherSide(account).name.familiar() to (it.to == account) }.values
            val (regular, irregular) = series.partition { isMonthly(it, to) }
            val monthly = regular.map { entries ->
                val last = entries.last()
                // A bill is what it costs now. Income varies with bonuses, so its middle value is the careful one.
                val amount = if (last.to == account) entries.map { it.amount }.sorted()[(entries.size - 1) / 2] else -last.amount
                Recurring(usualDay(entries.map { it.date.day }), last.label, amount)
            }.sortedBy { it.dayOfMonth }

            val out = irregular.flatten().filter { it.from == account }
            return Habits(
                from, to, monthly, spending(out, from, to),
                seen.filter { it.from == account }.groupBy { it.otherSide(account).name.familiar() }.values
                    .map { Payee(it.last().label.withoutNumbers(), it.map(Entry::amount).sum(), it.size) }.sortedByDescending { it.total },
                regular.filter { it.last().from == account }.mapNotNull { entries ->
                    val (before, now) = entries.takeLast(2)
                    if (before.amount == now.amount) null else PriceChange(now.label, before.amount, now.amount, now.date)
                },
            )
        }

        /** "Market 0412" and "MARKET 0977" are two receipts of one shop, so neither numbers nor case tell names apart. */
        private fun String.familiar(): String = withoutNumbers().lowercase()
        private fun String.withoutNumbers(): String = split(' ').filter { word -> word.none(Char::isDigit) }.joinToString(" ").ifBlank { this }

        /**
         * Payments about a month apart, of about the same size, and not ended yet. Three of them are enough.
         * Two are enough only when they are nearly equal, as a rent is; two dinners a month apart are not a plan.
         */
        private fun isMonthly(entries: List<Entry>, to: LocalDate): Boolean {
            if (entries.size < 2 || entries.last().date.daysUntil(to) > 40) return false
            if (entries.zipWithNext().any { (one, next) -> one.date.daysUntil(next.date) !in 24..38 }) return false
            val middle = entries.map { it.amount.value }.sorted()[entries.size / 2]
            val (least, most) = if (entries.size == 2) 95 to 105 else 60 to 160
            return entries.all { it.amount.value * 100 in (middle * least)..(middle * most) }
        }

        /**
         * The usual day of the month. The month is treated as a circle, because a salary paid on the 30th,
         * the 31st and the 1st comes at the end of the month, while a plain average would say the 21st.
         */
        private fun usualDay(days: List<Int>): Int {
            val turn = 2 * PI / 31
            val angle = atan2(days.sumOf { sin(it * turn) }, days.sumOf { cos(it * turn) })
            return ((angle / turn).roundToInt() + 31 - 1) % 31 + 1
        }

        private fun spending(out: List<Entry>, from: LocalDate, to: LocalDate): Spending? {
            val length = from.daysUntil(to) + 1
            if (length < ENOUGH_DAYS || out.isEmpty()) return null
            val perDay = out.groupBy { it.date }.mapValues { (_, entries) -> entries.map(Entry::amount).sum().value }
            // Days without spending count too. Leaving them out would make every day look like a shopping day.
            val (weekends, weekdays) = (0 until length).map { from.plus(it, DateTimeUnit.DAY) }.partition { it.isWeekend() }
            fun amounts(dates: List<LocalDate>) = dates.map { perDay[it] ?: 0L }.sorted()
            val rhythm = Rhythm(amounts(weekdays), amounts(weekends))
            return Spending(Cents(rhythm.average.roundToLong()), rhythm = rhythm)
        }
    }
}

/**
 * One forecast checked against what really happened: made on [start] with nothing but what was known then,
 * and followed for as many days as [actual] has.
 */
class Check(val start: LocalDate, val bands: List<Band>, val actual: List<Cents>) {
    /** The day on which the forecast is graded. */
    val end: LocalDate get() = start.plus(actual.lastIndex, DateTimeUnit.DAY)

    /** Did the balance on the last day end up between the low and the high line? It should in 9 of 10 checks. */
    val held: Boolean get() = actual.last() in bands.last().low..bands.last().high

    companion object {
        /** How far each forecast looks ahead. A month contains every bill and one salary. */
        const val DAYS = 30

        /** Three months of history before the first forecast, so that every monthly bill was seen three times. */
        private const val KNOWN_DAYS = 92
        private const val EVERY = 7
        private const val MOST = 26

        /**
         * Goes back in time, once for every week of the statements, and grades the app on each.
         *
         * Every forecast learns only from the entries before its [start]. Corrections of the balance are left
         * out on both sides, since they are not something that happened to the money.
         */
        fun all(account: Account, ledger: Ledger, luck: Luck = luck()): List<Check> {
            val seen = ledger.entries.filter { it.origin == Origin.Imported && it.changeOf(account) != Cents.Zero }
            val first = seen.minOfOrNull { it.date } ?: return emptyList()
            val last = seen.maxOf { it.date }
            val changes = seen.groupBy { it.date }.mapValues { (_, entries) -> entries.map { it.changeOf(account) }.sum() }
            val starts = generateSequence(last.minus(DAYS)) { it.minus(EVERY) }
                .takeWhile { first.daysUntil(it) + 1 >= KNOWN_DAYS }.take(MOST).toList().reversed()
            return starts.mapNotNull { start ->
                val habits = Habits.learn(account, ledger, until = start) ?: return@mapNotNull null
                val spending = habits.spending ?: return@mapNotNull null
                val walks = Walks.simulate(start, habits.monthly, spending, luck)
                val balance = ledger.balance(account, on = start)
                Check(
                    start,
                    (0..DAYS).map { Band.of(walks.sorted(it), balance) },
                    (0..DAYS).runningFold(balance) { sum, day ->
                        if (day == 0) sum else sum + (changes[start.plus(day, DateTimeUnit.DAY)] ?: Cents.Zero)
                    }.drop(1),
                )
            }
        }

        private fun luck() = Luck.draw(days = DAYS, count = 400)
        private fun LocalDate.minus(days: Int) = plus(-days, DateTimeUnit.DAY)
    }
}
