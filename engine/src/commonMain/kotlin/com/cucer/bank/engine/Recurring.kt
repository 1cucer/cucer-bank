/*
 * Money that moves on its own rhythm, such as a salary or a rent.
 */
package com.cucer.bank.engine

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Money that comes (positive) or goes (negative) again and again: every month, or every 3, 6 or 12 months.
 *
 * Day 31 means the last day of a shorter month. [month], 1 to 12, is one of the months in which the money moves.
 * It only matters when that is not every month, and the other months follow from it: a fee paid every 3 months
 * and once in February is also paid in May, August and November.
 */
@Serializable
data class Recurring(
    val dayOfMonth: Int,
    val label: String,
    val amount: Cents,
    val every: Int = 1,
    val month: Int = 1,
    /** The day of the last payment, or null when it goes on. A loan ends, and the forecast knows when. */
    val until: LocalDate? = null,
    /** The yearly interest of a loan, in percent. It changes no payment, and says what the loan costs. */
    val interest: Double = 0.0,
    /**
     * Before this day the money does not move, because the bank already booked this turn ahead of time. The bank works
     * it out from the ledger whenever it is asked for a forecast, so it is never saved.
     */
    @Transient val notBefore: LocalDate? = null,
) {
    init {
        require(dayOfMonth in 1..31) { "No month has a day $dayOfMonth" }
        require(amount != Cents.Zero) { "A regular item moves some money" }
        require(every in RHYTHMS) { "No item comes every $every months" }
        require(month in 1..12) { "No year has a month $month" }
        require(interest in 0.0..100.0) { "No loan costs $interest percent" }
    }

    /** Whether the money moves on [date]. */
    fun fallsOn(date: LocalDate): Boolean =
        date.day == minOf(dayOfMonth, date.lastDayOfMonth()) && (date.month.number - month) % every == 0 && (notBefore == null || date >= notBefore) && (until == null || date <= until)

    /** Whether nothing moves any more after [date]. */
    fun isOver(date: LocalDate): Boolean = until != null && (date >= until || notBefore != null && notBefore > until)

    /** The same item on another day of the month. The last payment moves with it and stays in its month. */
    fun onDay(day: Int): Recurring = copy(
        dayOfMonth = day, until = until?.let { LocalDate(it.year, it.month, minOf(day, it.lastDayOfMonth())) },
    )

    /**
     * The first day after [date] on which the money moves. It is a year away at most, or two when a yearly item came
     * early. For an item that [isOver], it is a day after its end.
     */
    fun next(date: LocalDate): LocalDate = generateSequence(date.plus(1, DateTimeUnit.DAY)) { it.plus(1, DateTimeUnit.DAY) }.first { fallsOn(it) || until != null && it > until }

    companion object {
        /** The rhythms the app knows, in months. Each divides a year, so the same months return every year. */
        val RHYTHMS = listOf(1, 3, 6, 12)
    }
}

/** 28 to 31, worked out as the day before the first of the next month. */
private fun LocalDate.lastDayOfMonth(): Int =
    LocalDate(year, month, 1).plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY).day
