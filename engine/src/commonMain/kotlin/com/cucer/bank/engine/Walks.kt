package com.cucer.bank.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable

/**
 * How money leaves an account between the fixed monthly payments.
 *
 * [daily] is the usual spend on a day. Until the app has seen real spending, the days around it follow an
 * invented pattern, and [surprises] adds the rare large cost, such as a repair. Once a bank statement was
 * read, [rhythm] holds the days this person really had. Large costs are already among those days, so of the
 * invented surprises only as many remain as belong to the part of a year that no statement has shown yet.
 *
 * [aside] is the share of it, from 0 to 1, that is not really spent but put into savings now and then. The money
 * leaves the account all the same, so the simulation treats it like the rest.
 */
@Serializable
data class Spending(val daily: Cents = Cents.Zero, val surprises: Boolean = false, val rhythm: Rhythm? = null, val aside: Double = 0.0) {
    init {
        require(aside in 0.0..1.0) { "A share lies between 0 and 1, got $aside" }
        require(daily >= Cents.Zero) { "Spending cannot be negative, got $daily" }
    }

    /** The part of the invented surprises that the simulation uses, from 0 to 1. */
    internal val surpriseShare: Double get() = rhythm?.unseen?.coerceAtLeast(Rhythm.LEAST_UNSEEN) ?: if (surprises) 1.0 else 0.0

    /** What the simulation takes out in an average month, surprises included. */
    val perMonth: Cents get() {
        val everyday = daily.value * if (rhythm != null) 1.0 else (5 * WEEKDAY + 2 * WEEKEND) / 7
        val surprise = surpriseShare * Luck.SURPRISE_CHANCE * (Luck.SURPRISE_COST.first + Luck.SURPRISE_COST.last) / 2
        return Cents(((everyday + surprise) * DAYS_PER_MONTH).roundToLong())
    }

    /** The part of the daily spending of an average month that goes into savings. */
    val asidePerMonth: Cents get() = Cents((daily.value * DAYS_PER_MONTH * aside).roundToLong())

    companion object {
        /** A weekday costs a little less than the usual day, and a weekend day a good deal more. */
        const val WEEKDAY = 0.8
        const val WEEKEND = 1.55
        const val DAYS_PER_MONTH = 365.25 / 12
    }
}

/**
 * The days a person really had: what was spent on each weekday and each weekend day, in cents, sorted.
 *
 * The simulation draws its days from here, so it repeats the person's own mixture of quiet days, shopping
 * days and expensive ones, without assuming any formula behind them.
 *
 * Two more things keep the forecast from being too sure of itself. [swing] is how much a stretch of four weeks
 * differs from the next, beyond what single days explain: a holiday, or an expensive December. [unseen] is the
 * part of a year, 0 to 1, that the statements do not cover, and in which bills may hide that come once a year.
 */
@Serializable
data class Rhythm(val weekdays: List<Long>, val weekends: List<Long>, val swing: Double = LEAST_SWING, val unseen: Double = 0.0) {
    init {
        require(swing >= 0 && unseen in 0.0..1.0) { "Not a rhythm: swing $swing, unseen $unseen" }
        require(weekdays.isNotEmpty() && weekends.isNotEmpty()) { "A rhythm needs weekdays and weekend days" }
        require(average > 0) { "A rhythm needs some spending" }
    }

    /** The average day, in cents, with five weekdays to two weekend days. */
    val average: Double get() = (5 * weekdays.average() + 2 * weekends.average()) / 7

    /**
     * How far the true average may lie from the observed one, as a share of it (the relative standard error).
     * A person seen for two months is less certain than one seen for a year, and the futures spread accordingly.
     *
     * The dearest day so far is hardly the dearest there will ever be. So one day twice as dear is imagined
     * among the others, here only and not in the average: it makes the forecast wider, not gloomier.
     */
    val doubt: Double get() {
        val days = weekdays + weekends + 2 * maxOf(weekdays.last(), weekends.last())
        val mean = days.average()
        val variance = days.sumOf { (it - mean) * (it - mean) } / days.size
        return sqrt(variance / days.size) / average
    }

    /**
     * The days of one kind, each as a multiple of the average day. A plain array, because the simulation looks into
     * it hundreds of thousands of times.
     */
    internal fun paces(weekend: Boolean): DoubleArray {
        val days = if (weekend) weekends else weekdays
        val average = average
        return DoubleArray(days.size) { days[it] / average }
    }

    companion object {
        // Both limits were chosen with the invented people of the tests, and judged on other ones. They are applied
        // when the days are simulated, so figures that were saved with lower values are forecast carefully too.
        /** Even a person whose months have all been alike so far will have a different one. */
        const val LEAST_SWING = 0.22
        /** One full year does not show everything either. This much room for costs never met before always stays. */
        const val LEAST_UNSEEN = 0.4
    }
}

/**
 * The part of the future nobody controls, drawn once and then reused: how expensive each person's life
 * turns out to be, how uneven the days are, and when a surprise strikes.
 *
 * It knows nothing about salaries, rents or balances. That has two benefits. Any two plans are compared
 * under exactly the same luck, so the difference between them is the plan. And changing a plan needs no
 * new random numbers, which makes a full simulation fast enough to follow a slider.
 *
 * The constants describe an invented person. They are used only until a [Rhythm] has been learned.
 */
class Luck private constructor(
    val days: Int,
    val count: Int,
    /** For every future and day, the factor that multiplies the usual spend. */
    internal val pace: DoubleArray,
    /** For every future and day, the cost of a surprise in cents; almost always zero. */
    internal val surprise: IntArray,
    /** For every future, how much dearer or cheaper this life is than expected, in standard deviations. */
    internal val level: DoubleArray,
    /** For every future and day, which of the person's own days it repeats: 0 is the cheapest, nearly 1 the dearest. */
    internal val rank: FloatArray,
    /** For every future and every four weeks, how dear this stretch is compared with others, in standard deviations. */
    internal val season: DoubleArray,
) {
    /** How many stretches of [SEASON_DAYS] begin within the simulated days. */
    internal val seasons: Int get() = seasonsIn(days)

    companion object {
        /** How uneven the days are (log-normal sigma). */
        private const val DAILY_SPREAD = 0.6

        /** How unsure we are about a person's level: drawn once per future, so its effect grows with time. */
        internal const val LEVEL_SPREAD = 0.07

        /** The chance of a surprise on any day, and the range of its cost in cents. */
        internal const val SURPRISE_CHANCE = 0.009
        internal val SURPRISE_COST = 15_000..50_000

        /** Four whole weeks, so that every stretch has the same number of weekends. */
        internal const val SEASON_DAYS = 28

        private fun seasonsIn(days: Int) = (days - 1) / SEASON_DAYS + 1

        /** The luck used by the app. The fixed seed makes every device show the same picture for the same plan. */
        val Standard: Luck by lazy { draw() }

        /** A longer look ahead for goals, with fewer futures: a goal asks about one day and not about every day. */
        val Long: Luck by lazy { draw(days = 366, count = 1000, seed = 2) }

        fun draw(days: Int = 150, count: Int = 2000, seed: Int = 1): Luck {
            val random = Random(seed)
            // A second source, so that the ranks do not disturb the numbers the first one hands out.
            val ranks = Random(seed + 1)
            val pace = DoubleArray(count * (days + 1))
            val surprise = IntArray(count * (days + 1))
            val levels = DoubleArray(count)
            val rank = FloatArray(count * (days + 1)) { ranks.nextFloat() }
            val seasonal = Random(seed + 2)
            val season = DoubleArray(count * seasonsIn(days)) { seasonal.gaussian() }
            // A log-normal's mean is exp(sigma²/2); taking it out keeps the usual spend the average one.
            val centre = DAILY_SPREAD * DAILY_SPREAD / 2
            for (future in 0 until count) {
                levels[future] = random.gaussian()
                val level = exp(LEVEL_SPREAD * levels[future])
                for (day in 1..days) {
                    val at = future * (days + 1) + day
                    pace[at] = level * exp(DAILY_SPREAD * random.gaussian() - centre)
                    if (random.nextDouble() < SURPRISE_CHANCE) {
                        surprise[at] = random.nextInt(SURPRISE_COST.first, SURPRISE_COST.last + 1)
                    }
                }
            }
            return Luck(days, count, pace, surprise, levels, rank, season)
        }
    }
}

/**
 * [count] simulated ways the next [days] days can go, as changes from today's balance.
 *
 * They do not depend on the balance or on planned one-off payments, so trying a payment never needs a new
 * simulation; see [Outlook].
 */
class Walks private constructor(val today: LocalDate, val days: Int, val count: Int, private val change: LongArray) {
    /** Change in cents between today and [day], in one [future]. */
    operator fun get(future: Int, day: Int): Long = change[future * (days + 1) + day]

    /** Every future's change on [day], from the lowest to the highest. */
    fun sorted(day: Int): LongArray = LongArray(count) { this[it, day] }.apply { sort() }

    companion object {
        fun simulate(today: LocalDate, recurring: List<Recurring>, spending: Spending, luck: Luck = Luck.Standard): Walks {
            val days = luck.days
            // What is the same in every future is worked out once per day, outside the large loop.
            val fixed = LongArray(days + 1)
            val usual = DoubleArray(days + 1)
            val weekends = BooleanArray(days + 1)
            for (day in 1..days) {
                val date = today.plus(day, DateTimeUnit.DAY)
                fixed[day] = recurring.filter { it.fallsOn(date) }.sumOf { it.amount.value }
                val weekend = date.isWeekend()
                weekends[day] = weekend
                usual[day] = spending.daily.value * if (weekend) Spending.WEEKEND else Spending.WEEKDAY
            }
            val change = LongArray(luck.count * (days + 1))
            val rhythm = spending.rhythm
            val weekdayPaces = rhythm?.paces(weekend = false) ?: DoubleArray(0)
            val weekendPaces = rhythm?.paces(weekend = true) ?: DoubleArray(0)
            // The invented spread stays the least there is: even a well-known person may live a little differently.
            val spread = rhythm?.let { maxOf(Luck.LEVEL_SPREAD, it.doubt) } ?: 0.0
            val swing = rhythm?.swing?.coerceAtLeast(Rhythm.LEAST_SWING) ?: 0.0
            // Surprises are thinned by the last digits of their cost, which have nothing to do with day or future.
            val surprising = (spending.surpriseShare * 1000).roundToInt()
            for (future in 0 until luck.count) {
                var sum = 0L
                val level = exp(spread * luck.level[future])
                var stretch = 0.0
                for (day in 1..days) {
                    val at = future * (days + 1) + day
                    sum += fixed[day]
                    val surprise = luck.surprise[at]
                    if (surprise % 1000 < surprising) sum -= surprise
                    if (rhythm != null) {
                        if ((day - 1) % Luck.SEASON_DAYS == 0) {
                            // Without the second term, uneven months would also be dearer ones on average.
                            val season = exp(swing * luck.season[future * luck.seasons + (day - 1) / Luck.SEASON_DAYS] - swing * swing / 2)
                            stretch = spending.daily.value * level * season
                        }
                        // The day of the person's own past that this one repeats.
                        val paces = if (weekends[day]) weekendPaces else weekdayPaces
                        sum -= (stretch * paces[(luck.rank[at] * paces.size).toInt().coerceAtMost(paces.lastIndex)]).roundToLong()
                    } else {
                        sum -= (usual[day] * luck.pace[at]).roundToLong()
                    }
                    change[at] = sum
                }
            }
            return Walks(today, days, luck.count, change)
        }
    }
}

/** Saturdays and Sundays, on which people spend differently. */
internal fun LocalDate.isWeekend() = dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY

/** Box-Muller. The 1 - x keeps the logarithm away from zero. */
private fun Random.gaussian(): Double = sqrt(-2 * ln(1 - nextDouble())) * cos(2 * PI * nextDouble())
