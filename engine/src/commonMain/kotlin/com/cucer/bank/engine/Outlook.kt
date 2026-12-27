package com.cucer.bank.engine

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/** What the balance can look like on one day: 9 futures of 10 are between [low] and [high]. */
data class Band(val low: Cents, val middle: Cents, val high: Cents)

/**
 * The balance in every simulated future, and what one more payment would do to it.
 *
 * A payment on some day lowers every later balance by the same amount and changes nothing before it.
 * So a future goes below zero if it was already below zero before that day, or if its lowest point from
 * that day on is smaller than the payment. Both lows are worked out once, and any question about a
 * payment is then a single pass over the futures: quick enough to answer while a finger is moving.
 */
class Outlook(private val walks: Walks, balance: Cents, scheduled: List<Scheduled> = emptyList()) {
    val today: LocalDate get() = walks.today
    val days: Int get() = walks.days
    val count: Int get() = walks.count

    /**
     * The last day a payment can be tried on. A full pay cycle must follow it: a payment made just before
     * the simulation ends would look safe only because its worst day was never simulated.
     */
    val lastDay: Int = days - PAY_CYCLE

    private val width = days + 1
    private val balances = IntArray(count * width)
    private val lowBefore = IntArray(count * width)
    private val lowFrom = IntArray(count * width)
    private val bands: List<Band>

    init {
        require(lastDay > 0) { "Simulate more than $PAY_CYCLE days" }
        val base = IntArray(width) { balance.value.toInt() }
        for (payment in scheduled) {
            for (day in today.daysUntil(payment.date).coerceAtLeast(0)..days) base[day] -= payment.amount.value.toInt()
        }
        for (future in 0 until count) {
            val row = future * width
            var low = Int.MAX_VALUE
            for (day in 0..days) {
                lowBefore[row + day] = low
                balances[row + day] = base[day] + walks[future, day]
                low = minOf(low, balances[row + day])
            }
            low = Int.MAX_VALUE
            for (day in days downTo 0) {
                low = minOf(low, balances[row + day])
                lowFrom[row + day] = low
            }
        }
        val column = IntArray(count)
        bands = List(width) { day ->
            for (future in 0 until count) column[future] = balances[future * width + day]
            column.sort()
            fun at(share: Double) = Cents(column[(share * (count - 1)).toInt()].toLong())
            Band(at(0.05), at(0.5), at(0.95))
        }
    }

    fun date(day: Int): LocalDate = today.plus(day, DateTimeUnit.DAY)

    fun balance(future: Int, day: Int): Cents = Cents(balances[future * width + day].toLong())

    fun band(day: Int): Band = bands[day]

    /** Does this future go below zero at any point, if [amount] is paid on [day]? */
    fun sinks(future: Int, amount: Cents = Cents.Zero, day: Int = 0): Boolean {
        val at = future * width + day
        return lowBefore[at] < 0 || lowFrom[at] < amount.value
    }

    /** The share of futures, 0 to 1, that go below zero. */
    fun risk(amount: Cents = Cents.Zero, day: Int = 0): Double =
        (0 until count).count { sinks(it, amount, day) } / count.toDouble()

    /** The largest payment today that leaves the risk at or under [ACCEPTED_RISK]. */
    fun freeToSpend(): Cents {
        val lows = IntArray(count) { lowFrom[it * width] }.apply { sort() }
        return Cents(lows[(ACCEPTED_RISK * count).toInt()].toLong().coerceAtLeast(0))
    }

    /** The first day on which [amount] can be paid within [ACCEPTED_RISK], or null if there is none in sight. */
    fun firstGoodDay(amount: Cents): Int? = (0..lastDay).firstOrNull { risk(amount, it) <= ACCEPTED_RISK }

    companion object {
        const val ACCEPTED_RISK = 0.05
        const val PAY_CYCLE = 35
    }
}
