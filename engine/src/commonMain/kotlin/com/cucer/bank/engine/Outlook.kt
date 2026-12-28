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
            return Band(at(LOW), at(MIDDLE), at(HIGH))
        }

        /**
         * The same band for amounts in any order, which are put in a new order on the way. Only three places of the
         * order are needed, and finding those is several times faster than sorting everything.
         */
        internal fun ofUnsorted(amounts: LongArray): Band {
            fun place(share: Double) = (share * (amounts.size - 1)).toInt()
            val middle = Cents(amounts.select(place(MIDDLE)))
            // Everything before the middle is now smaller and everything after it larger, so half is left to search.
            val low = Cents(amounts.select(place(LOW), to = place(MIDDLE)))
            return Band(low, middle, Cents(amounts.select(place(HIGH), from = place(MIDDLE))))
        }

        // The places of the three lines in the order of all futures, as shares from 0 to 1.
        private const val LOW = 0.05
        private const val MIDDLE = 0.5
        private const val HIGH = 0.95
    }
}

/**
 * The value that would stand at [place] if this array were sorted, found without sorting it (Hoare's quickselect).
 * Afterwards everything before [place] is no larger and everything after it no smaller. Only the places [from]..[to]
 * are looked at.
 */
internal fun LongArray.select(place: Int, from: Int = 0, to: Int = lastIndex): Long {
    var low = from
    var high = to
    while (low < high) {
        val pivot = this[(low + high) / 2]
        var left = low
        var right = high
        while (left <= right) {
            while (this[left] < pivot) left++
            while (this[right] > pivot) right--
            if (left <= right) {
                val held = this[left]
                this[left++] = this[right]
                this[right--] = held
            }
        }
        // Go on only in the part that holds the place. Between the two parts everything equals the pivot.
        if (place <= right) high = right else if (place >= left) low = left else break
    }
    return this[place]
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
    /** The usual range of every day, worked out once and only when it is drawn. A question about risk does not need it. */
    private val bands: List<Band> by lazy {
        val column = LongArray(count)
        List(width) { day ->
            for (future in 0 until count) column[future] = balances[future * width + day]
            Band.ofUnsorted(column)
        }
    }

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
    fun missing(): Cents = Cents((-acceptedLow()).coerceAtLeast(0))

    /** The largest payment today that leaves the risk at or under [ACCEPTED_RISK]. */
    fun freeToSpend(): Cents = Cents(acceptedLow().coerceAtLeast(0))

    /** The lowest point ahead that is left when the worst futures, as many as [ACCEPTED_RISK] allows, are set aside. */
    private fun acceptedLow(): Long = LongArray(count) { lowFrom[it * width] }.select((ACCEPTED_RISK * count).toInt())

    /** The first day on which [amount] can be paid within [ACCEPTED_RISK], or null if there is none in sight. */
    fun firstGoodDay(amount: Cents): Int? = (0..lastDay).firstOrNull { risk(amount, it) <= ACCEPTED_RISK }

    companion object {
        /**
         * What the app promises about a payment it calls fine: at least 95 times in 100 the balance really stays above
         * zero. The tests hold it to that with invented people whose lives it does not know.
         */
        const val PROMISE = 0.95
        /**
         * The risk the app calls fine: 3 of 100 simulated futures below zero. That is stricter than the [PROMISE],
         * because real lives are rougher than simulated ones. Allowing 5 broke the promise for some people.
         */
        const val ACCEPTED_RISK = 0.03
        /** A month and a few days, so that every monthly bill falls into it at least once. */
        const val PAY_CYCLE = 35
    }
}
