package com.cucer.bank.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.DateTimeUnit

/** Everything paid to one name, and what it was for. */
data class Payee(val label: String, val total: Cents, val times: Int, val category: Category = Category.Other)

/** A regular bill whose latest payment differs from the one before it. It is paid [every] so many months. */
data class PriceChange(val label: String, val before: Cents, val now: Cents, val since: LocalDate, val every: Int = 1)

/**
 * What the bank statements say about a person: what comes back every month, what the days cost, and where
 * the money goes. Only imported entries count, because everything else is a plan or a guess.
 */
class Habits private constructor(
    // The first and the last day that the statements cover.
    val from: LocalDate,
    val to: LocalDate,
    /** Income and bills that keep coming back, whether every month or once a year. */
    val regular: List<Recurring>,
    /** All other spending, day by day, or null when the statements cover too few days to know. */
    val spending: Spending?,
    /** Where the money went, the largest first. */
    val payees: List<Payee>,
    // Bills that cost something else than the time before.
    val priceChanges: List<PriceChange>,
    /**
     * Large payments to somebody who was paid only once, the largest first. Each may be a yearly bill. One payment
     * cannot tell, so the app asks. The items say what the bill would be if it were one.
     */
    val seenOnce: List<Recurring>,
) {
    /** How many days that is, both ends included. */
    val days: Int get() = from.daysUntil(to) + 1

    /** The plan of [holding] with everything that was learned put in the place of what was guessed. */
    fun applyTo(holding: Holding): Holding = holding.copy(
        // What the person said about rarer bills stays, unless the statements know the same bill themselves.
        recurring = if (regular.isEmpty()) holding.recurring
        else regular.map { item ->
            // A statement shows that a loan is paid, but not when it ends. That stays as the person said.
            holding.recurring.find { it.until != null && it.isLike(item) && it.every == item.every }?.let { item.copy(until = it.until, interest = it.interest).onDay(item.dayOfMonth) } ?: item
        } + holding.recurring.filter { own -> own.every > 1 && regular.none { it.isLike(own) } },
        spending = spending ?: holding.spending,
    )

    companion object {
        /** Eight weeks: every weekday and weekend day was seen several times, and a monthly bill twice. */
        const val ENOUGH_DAYS = 56

        /** A payment is large when it costs as much as this many average days. */
        private const val LARGE = 5
        private const val ASKED_ABOUT = 3

        /**
         * Learns from what was known on the day [until], or from everything. Null when nothing was imported.
         *
         * [known] is what the person already planned. A rarer bill among it, such as a yearly insurance, is then
         * not counted again as part of the daily spending. [transfers] are the standing transfers of the account as it
         * feels them. They are planned already, so the lines that show them teach nothing. [category] tells what
         * payments to a name are for.
         */
        fun learn(
            account: Account, ledger: Ledger, until: LocalDate? = null, known: List<Recurring> = emptyList(), transfers: List<Recurring> = emptyList(),
            category: (String) -> Category = Category::of,
        ): Habits? = learn(account, ledger, until, known, transfers, Names(), category)

        internal fun learn(
            account: Account, ledger: Ledger, until: LocalDate?, known: List<Recurring>, transfers: List<Recurring>, names: Names, category: (String) -> Category,
        ): Habits? {
            val seen = ledger.entries.filter {
                it.origin == Origin.Imported && it.changeOf(account) != Cents.Zero && (until == null || it.date <= until)
            }.sortedBy { it.date }
            if (seen.isEmpty()) return null
            val from = seen.first().date
            val to = until ?: seen.last().date

            val payees = seen.groupBy { names.familiar(it.otherSide(account).name) to (it.to == account) }.values
                .filterNot { entries -> transfers.any { it.isShownBy(entries.last(), account) } }
            // One name can stand for several bills, each with its own amount or day.
            val series = payees.flatMap { if (rhythmOf(it, to) != null) listOf(it) else severalBills(it, to) }
            val rhythms = series.associateWith { rhythmOf(it, to) }
            val (repeated, irregular) = series.partition { rhythms[it] != null }
            val regular = repeated.map { entries ->
                val last = entries.last()
                // A bill is what it costs now. Income varies with bonuses, so its middle value is the careful one.
                val amount = if (last.to == account) entries.map { it.amount }.sorted()[(entries.size - 1) / 2] else -last.amount
                item(entries, amount, rhythms.getValue(entries)!!)
            }.sortedBy { it.dayOfMonth }

            val rare = known.filter { it.every > 1 }
            val out = irregular.flatten().filter { entry ->
                entry.from == account && rare.none { it.amount < Cents.Zero && it.label.familiar() == names.familiar(entry.to.name) }
            }
            // Money put aside now and then still leaves the account, so it stays in the forecast, but its share is remembered.
            val aside = out.filter { category(it.to.name) == Category.Savings }
            val spending = spending(out, from, to)?.copy(aside = share(aside, out))
            return Habits(
                from, to, regular, spending,
                payees.filter { it.first().from == account }
                    .map { Payee(it.last().label.withoutNumbers(), it.map(Entry::amount).sum(), it.size, category(it.last().otherSide(account).name)) }.sortedByDescending { it.total },
                repeated.filter { it.last().from == account }.mapNotNull { entries ->
                    val (before, now) = entries.takeLast(2)
                    if (before.amount == now.amount) null else PriceChange(now.label, before.amount, now.amount, now.date, rhythms.getValue(entries)!!)
                },
                if (spending == null) emptyList() else payees.filter { it.size == 1 && it in irregular }.map { it.last() }
                    .filter { entry -> entry in out && entry !in aside && entry.amount.value >= LARGE * spending.daily.value }
                    .map { entry -> item(listOf(entry), -entry.amount, every = 12) }.sortedBy { it.amount }.take(ASKED_ABOUT),
            )
        }

        /**
         * Remembers the familiar form of names. A person meets the same few shops thousands of times, and a check of
         * the past learns from the same payments again and again.
         */
        internal class Names {
            private val known = HashMap<String, String>()
            fun familiar(name: String): String = known.getOrPut(name) { name.familiar() }
        }

        /** Whether [entry] looks like this transfer: the same amount, at about the same time of the month. */
        private fun Recurring.isShownBy(entry: Entry, account: Account): Boolean {
            val apart = abs(entry.date.day - dayOfMonth)
            return entry.changeOf(account) == amount && minOf(apart, 31 - apart) <= Bank.PROOF_DAYS
        }

        /** Do both names mean the same payee, and does the money move the same way? */
        private fun Recurring.isLike(other: Recurring) =
            label.familiar() == other.label.familiar() && (amount > Cents.Zero) == (other.amount > Cents.Zero)

        /** How many days may lie between two payments of each rhythm. Weekends and holidays move them a little. */
        private val GAPS = mapOf(1 to 24..38, 3 to 80..103, 6 to 170..195, 12 to 350..380)

        /**
         * How many months lie between these payments, or null when they follow no rhythm the app knows.
         *
         * They must be about equally far apart, of about the same size, and not ended yet. Three of them are
         * enough. Two are enough only when they are nearly equal, as a rent is; two dinners a month apart are not
         * a plan. A yearly bill rises a little every year, so two of those may differ somewhat more.
         */
        private fun rhythmOf(entries: List<Entry>, to: LocalDate): Int? {
            if (entries.size < 2) return null
            val gaps = entries.zipWithNext { one, next -> one.date.daysUntil(next.date) }
            val (every, days) = GAPS.entries.firstOrNull { (_, days) -> gaps.all { it in days } } ?: return null
            if (entries.last().date.daysUntil(to) > days.last + 2) return null
            val middle = entries.map { it.amount.value }.sorted()[entries.size / 2]
            val (least, most) = if (entries.size > 2) 60 to 160 else if (every == 12) 80 to 120 else 95 to 105
            return every.takeIf { entries.all { it.amount.value * 100 in (middle * least)..(middle * most) } }
        }

        /**
         * The payments to one name that follow no rhythm together, taken apart into the bills hidden among them and the
         * rest: a landlord who collects rent and garage, or an employer who pays twice a month.
         *
         * Payments of nearly the same amount belong together, and if those still come too often, the ones at the same time
         * of the month do. Each must have come back three times on about
         * the same day, because in a long list of purchases two alike are chance.
         */
        private fun severalBills(entries: List<Entry>, to: LocalDate): List<List<Entry>> {
            fun isBill(some: List<Entry>): Boolean {
                if (some.size < 3 || rhythmOf(some, to) != 1) return false
                // A bill keeps its day. Something that comes every 34 days wanders through the month.
                val usual = usualDay(some.map { it.date.day })
                return some.all { entry -> abs(entry.date.day - usual).let { minOf(it, 31 - it) } <= Bank.PROOF_DAYS }
            }
            val bills = mutableListOf<List<Entry>>()
            val left = entries.sortedBy { it.amount.value }.toMutableList()
            while (left.isNotEmpty()) {
                val alike = left.takeWhile { it.amount.value * 100 <= left.first().amount.value * 103 }
                left.subList(0, alike.size).clear()
                val inOrder = alike.sortedBy { it.date }
                if (isBill(inOrder)) { bills += inOrder; continue }
                // Two a month at most: a shop where every visit costs the same is no bill.
                if (inOrder.size < 6 || inOrder.zipWithNext().any { (one, next) -> one.date.daysUntil(next.date) !in 10..21 }) continue
                val (even, odd) = inOrder.withIndex().partition { it.index % 2 == 0 }.let { (one, two) -> one.map { it.value } to two.map { it.value } }
                if (isBill(even) && isBill(odd)) { bills += even; bills += odd }
            }
            val billed = bills.flatten().toSet()
            return bills + listOf(entries.filter { it !in billed }).filter { it.isNotEmpty() }
        }

        /** The regular item behind these payments, named after the latest one. */
        private fun item(entries: List<Entry>, amount: Cents, every: Int): Recurring {
            val last = entries.last()
            val day = usualDay(entries.map { it.date.day })
            if (every == 1) return Recurring(day, last.label, amount)
            // A payment due on the 1st may be booked on the 31st, and the other way round. The month is the one it belongs to.
            val slipped = if (day - last.date.day > 15) -1 else if (last.date.day - day > 15) 1 else 0
            return Recurring(day, last.label, amount, every, (last.date.month.number - 1 + slipped + 12) % 12 + 1)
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
            val rhythm = Rhythm(amounts(weekdays), amounts(weekends), swing(List(length) { perDay[from.plus(it, DateTimeUnit.DAY)] ?: 0L }), (1 - length / DAYS_PER_YEAR).coerceAtLeast(0.0))
            return Spending(Cents(rhythm.average.roundToLong()), rhythm = rhythm)
        }

        private const val DAYS_PER_YEAR = 365.0

        /** How much of [all] the payments in [part] are, from 0 to 1. */
        private fun share(part: List<Entry>, all: List<Entry>): Double =
            if (part.isEmpty()) 0.0 else part.sumOf { it.amount.value }.toDouble() / all.sumOf { it.amount.value }

        /** See [Rhythm.swing]. [days] is what each day cost, in order. */
        private fun swing(days: List<Long>): Double {
            // Counted from the latest day backwards, so that an incomplete stretch is an old one.
            val stretches = days.reversed().chunked(Luck.SEASON_DAYS).filter { it.size == Luck.SEASON_DAYS }.map { it.average() }
            if (stretches.size < 3) return Rhythm.LEAST_SWING
            fun List<Double>.variance() = average().let { mean -> sumOf { (it - mean) * (it - mean) } / (size - 1) }
            // Single days alone already make stretches differ. Only what goes beyond that is a swing of its own.
            val beyond = stretches.variance() - days.map(Long::toDouble).variance() / Luck.SEASON_DAYS
            return sqrt(maxOf(0.0, beyond)).div(stretches.average()).coerceIn(Rhythm.LEAST_SWING, 1.0)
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
            // Only what was imported teaches anything, so the rest of the history need not be looked at every time.
            val imported = Ledger(seen)
            val names = Habits.Companion.Names()
            return starts.mapNotNull { start ->
                val habits = Habits.learn(account, imported, until = start, known = emptyList(), transfers = emptyList(), names, noCategories) ?: return@mapNotNull null
                val spending = habits.spending ?: return@mapNotNull null
                val walks = Walks.simulate(start, habits.regular, spending, luck)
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

        /** A forecast does not depend on what money was for, so grading it does not ask. */
        private val noCategories = { _: String -> Category.Other }

        private fun luck() = Luck.draw(days = DAYS, count = 400)
        private fun LocalDate.minus(days: Int) = plus(-days, DateTimeUnit.DAY)
    }
}
