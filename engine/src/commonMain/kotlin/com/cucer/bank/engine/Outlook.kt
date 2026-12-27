/*
 * The questions a person asks about the future of an account, answered from the simulated futures.
 */
package com.cucer.bank.engine

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/** What the balance can look like on one day: 9 futures of 10 are between [low] and [high]. */
data class Band(val low: Cents, val middle: Cents, val high: Cents) {
    companion object {
        /** The band of amounts that are already [sorted], each raised by [base]. */
        fun of(sorted: LongArray, base: Cents = Cents.Zero): Band {
            fun at(share: Double) = base + Cents(sorted[(share * (sorted.size - 1)).toInt()])
            return Band(at(0.05), at(0.5), at(0.95))
        }
    }
}

/** One part of a payment, made [day] days from today. A negative [amount] is money that comes in. */
data class Part(val day: Int, val amount: Cents)

/** Splits [amount] into [count] monthly parts, the first one today. Cents that do not divide go into the first. */
fun instalments(amount: Cents, count: Int, today: LocalDate): List<Part> {
    require(count > 0 && amount.value >= count) { "Cannot split $amount into $count parts" }
    val each = amount.value / count
    return List(count) { part ->
        val day = today.daysUntil(today.plus(part, DateTimeUnit.MONTH))
        Part(day, Cents(if (part == 0) amount.value - each * (count - 1) else each))
    }
}

/**
 * The balance in every simulated future, and what one more payment would do to it.
 *
 * A payment on some day lowers every later balance by the same amount and changes nothing before it.
 * So a future goes below zero if it was already below zero before that day, or if its lowest point from
 * that day on is smaller than the payment. Both lows are worked out once, and any question about a
 * payment is then a single pass over the futures: quick enough to answer while a finger is moving.
 */
class Outlook(private val walks: Walks, balance: Cents, scheduled: List<Scheduled> = emptyList()) {
    /** The day the futures start from. */
    val today: LocalDate get() = walks.today
    /** How many days they cover. */
    val days: Int get() = walks.days
    /** How many futures there are. */
    val count: Int get() = walks.count

    /**
     * The last day a payment can be tried on. A full pay cycle must follow it: a payment made just before
     * the simulation ends would look safe only because its worst day was never simulated.
     */
    val lastDay: Int = days - PAY_CYCLE

    // Every table below holds one row for each future and one column for each day, today included. In a plain
    // array this is far faster than a list of lists.
    private val width = days + 1
    /** The balance of every future at the end of every day. */
    private val balances = LongArray(count * width)
    /** The lowest balance a future reaches before a day. */
    private val lowBefore = LongArray(count * width)
    /** The lowest balance a future reaches on that day or later. */
    private val lowFrom = LongArray(count * width)
    /** The usual range of every day, worked out once. */
    private val bands: List<Band>

    init {
        require(lastDay > 0) { "Simulate more than $PAY_CYCLE days" }
        val base = LongArray(width) { balance.value }
        for (payment in scheduled) {
            for (day in today.daysUntil(payment.date).coerceAtLeast(0)..days) base[day] -= payment.amount.value
        }
        for (future in 0 until count) {
            val row = future * width
            var low = Long.MAX_VALUE
            for (day in 0..days) {
                lowBefore[row + day] = low
                balances[row + day] = base[day] + walks[future, day]
                low = minOf(low, balances[row + day])
            }
            low = Long.MAX_VALUE
            for (day in days downTo 0) {
                low = minOf(low, balances[row + day])
                lowFrom[row + day] = low
            }
        }
        val column = LongArray(count)
        bands = List(width) { day ->
            for (future in 0 until count) column[future] = balances[future * width + day]
            column.sort()
            Band.of(column)
        }
    }

    /** The calendar date that lies [day] days ahead. */
    fun date(day: Int): LocalDate = today.plus(day, DateTimeUnit.DAY)

    /** The balance of one [future] at the end of [day]. */
    fun balance(future: Int, day: Int): Cents = Cents(balances[future * width + day])

    /** Where 9 of 10 futures are on [day]. */
    fun band(day: Int): Band = bands[day]

    /** Does this future go below zero at any point, if [amount] is paid on [day]? */
    fun sinks(future: Int, amount: Cents = Cents.Zero, day: Int = 0): Boolean {
        val at = future * width + day
        return lowBefore[at] < 0 || lowFrom[at] < amount.value
    }

    /** The share of futures, 0 to 1, that go below zero. */
    fun risk(amount: Cents = Cents.Zero, day: Int = 0): Double =
        (0 until count).count { sinks(it, amount, day) } / count.toDouble()

    /** The share of futures below zero at the end of one [day]. */
    fun below(day: Int): Double = (0 until count).count { balances[it * width + day] < 0 } / count.toDouble()

    /** The share of futures that go below zero when several payments are made, each on its own day. */
    fun risk(payments: List<Part>): Double {
        val paid = LongArray(width)
        for (part in payments) for (day in part.day..days) paid[day] += part.amount.value
        return (0 until count).count { future ->
            val row = future * width
            (0..days).any { balances[row + it] < paid[it] }
        } / count.toDouble()
    }

    /** What must be added today for the risk to come down to [ACCEPTED_RISK]. Zero when it already is. */
    fun missing(): Cents {
        val lows = LongArray(count) { lowFrom[it * width] }.apply { sort() }
        return Cents((-lows[(ACCEPTED_RISK * count).toInt()]).coerceAtLeast(0))
    }

    /** The largest payment today that leaves the risk at or under [ACCEPTED_RISK]. */
    fun freeToSpend(): Cents {
        val lows = LongArray(count) { lowFrom[it * width] }.apply { sort() }
        return Cents(lows[(ACCEPTED_RISK * count).toInt()].coerceAtLeast(0))
    }

    /** The first day on which [amount] can be paid within [ACCEPTED_RISK], or null if there is none in sight. */
    fun firstGoodDay(amount: Cents): Int? = (0..lastDay).firstOrNull { risk(amount, it) <= ACCEPTED_RISK }

    companion object {
        /** The risk the app calls fine: 5 of 100 futures below zero. A choice made for the whole app, not a law of nature. */
        const val ACCEPTED_RISK = 0.05
        /** A month and a few days, so that every monthly bill falls into it at least once. */
        const val PAY_CYCLE = 35
    }
}
