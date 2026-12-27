package com.cucer.bank.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** How a person spends between the fixed payments. The defaults are invented for the demo, not fitted to anyone. */
data class Spending(
    /** Typical spend on a day, in cents. */
    val daily: Int = 4300,
    val weekday: Double = 0.8,
    val weekend: Double = 1.55,
    /** How uneven the days are (log-normal sigma). */
    val dailySpread: Double = 0.6,
    /** How unsure we are about the person's level: drawn once per future, so its effect grows with time. */
    val levelSpread: Double = 0.07,
    /** Chance per day of a surprise, such as a repair, and its cost in cents. */
    val surpriseChance: Double = 0.009,
    val surpriseCost: IntRange = 15_000..50_000,
)

/**
 * [count] simulated ways the next [days] days can go, as changes from today's balance.
 *
 * They do not depend on the balance or on planned payments. Two decisions are therefore always compared
 * against the same futures, and the difference between them is the decision, not luck.
 */
class Walks private constructor(val today: LocalDate, val days: Int, val count: Int, private val change: IntArray) {
    /** Change in cents between today and [day], in one [future]. */
    operator fun get(future: Int, day: Int): Int = change[future * (days + 1) + day]

    companion object {
        fun simulate(
            today: LocalDate,
            recurring: List<Recurring>,
            spending: Spending = Spending(),
            days: Int = 150,
            count: Int = 2000,
            seed: Int = 1,
        ): Walks {
            val random = Random(seed)
            val fixed = IntArray(days + 1)
            val pace = DoubleArray(days + 1)
            for (day in 1..days) {
                val date = today.plus(day, DateTimeUnit.DAY)
                fixed[day] = recurring.filter { it.fallsOn(date) }.sumOf { it.amount.value }.toInt()
                val weekend = date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY
                pace[day] = spending.daily * if (weekend) spending.weekend else spending.weekday
            }
            // A log-normal's mean is exp(sigma²/2); taking it out keeps `daily` the average.
            val centre = spending.dailySpread * spending.dailySpread / 2

            val change = IntArray(count * (days + 1))
            for (future in 0 until count) {
                val level = exp(spending.levelSpread * random.gaussian())
                var sum = 0
                for (day in 1..days) {
                    val spent = pace[day] * level * exp(spending.dailySpread * random.gaussian() - centre)
                    sum += fixed[day] - spent.roundToInt()
                    if (random.nextDouble() < spending.surpriseChance) {
                        sum -= random.nextInt(spending.surpriseCost.first, spending.surpriseCost.last + 1)
                    }
                    change[future * (days + 1) + day] = sum
                }
            }
            return Walks(today, days, count, change)
        }
    }
}

/** Box-Muller. The 1 - x keeps the logarithm away from zero. */
private fun Random.gaussian(): Double = sqrt(-2 * ln(1 - nextDouble())) * cos(2 * PI * nextDouble())
