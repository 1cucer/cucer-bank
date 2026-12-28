/*
 * Goals: an amount to have by a certain day, how likely that is, and what would make it likely enough.
 */
package com.cucer.bank.engine

import kotlin.math.ceil
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.monthsUntil
import kotlinx.serialization.Serializable

/** A balance the customer wants an account to have on the day [by]. */
@Serializable
data class Goal(val label: String, val target: Cents, val by: LocalDate) {
    init {
        require(target > Cents.Zero) { "A goal is a positive amount, got $target" }
    }
}

/** How a goal stands today. */
data class Reach(
    /** The share of futures, 0 to 1, in which the goal is met on its day. */
    val odds: Double,
    /** The middle balance on that day. */
    val likely: Cents,
    /** What must be put aside by then, on top of the plan, to meet the goal in [SURE] of the futures. */
    val missing: Cents,
    val days: Int,
    /** How many full months are left. Whatever day of the month money moves on, it moves at least this often until then. */
    val months: Int,
) {
    /**
     * [missing] spread over the full months that are left, rounded up to a whole euro. A month that has only
     * begun is not counted, so that putting this much aside every month is always enough.
     */
    val perMonth: Cents get() =
        ceil(missing.value / (months.coerceAtLeast(1) * 100.0)).toInt().euros

    companion object {
        /** A goal counts as sure enough when nine of ten futures meet it. */
        const val SURE = 0.9

        /** The furthest day a goal can have. */
        const val FURTHEST = 366

        /** Simulates [holding] from [today] to the day of the [goal], which must lie ahead. */
        fun of(goal: Goal, holding: Holding, balance: Cents, today: LocalDate, luck: Luck = Luck.Long): Reach {
            val days = today.daysUntil(goal.by)
            require(days in 1..luck.days) { "A goal lies 1 to ${luck.days} days ahead, not $days" }
            val promised = holding.scheduled.filter { it.date <= goal.by }.map { it.amount }.sum()
            val base = balance - promised
            val ends = Walks.simulate(today, holding.recurring, holding.spending, luck).sorted(days)
            // The futures are sorted, so the first one kept when the worst tenth is dropped decides what is missing.
            val careful = base + Cents(ends[((1 - SURE) * ends.size).toInt()])
            return Reach(
                odds = ends.count { base.value + it >= goal.target.value } / ends.size.toDouble(),
                likely = base + Cents(ends[ends.size / 2]),
                missing = maxOf(Cents.Zero, goal.target - careful),
                days = days,
                months = today.monthsUntil(goal.by),
            )
        }
    }
}
