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

/**
 * Money that comes (positive) or goes (negative) again and again: every month, or every 3, 6 or 12 months.
 *
 * Day 31 means the last day of a shorter month. [month], 1 to 12, is one of the months in which the money moves.
 * It only matters when that is not every month, and the other months follow from it: a fee paid every 3 months
 * and once in February is also paid in May, August and November.
 */
@Serializable
data class Recurring(val dayOfMonth: Int, val label: String, val amount: Cents, val every: Int = 1, val month: Int = 1) {
    init {
        require(dayOfMonth in 1..31) { "No month has a day $dayOfMonth" }
        require(amount != Cents.Zero) { "A regular item moves some money" }
        require(every in RHYTHMS) { "No item comes every $every months" }
        require(month in 1..12) { "No year has a month $month" }
    }

    /** Whether the money moves on [date]. */
    fun fallsOn(date: LocalDate): Boolean =
        date.day == minOf(dayOfMonth, date.lastDayOfMonth()) && (date.month.number - month) % every == 0

    /** The first day after [date] on which the money moves. It is never more than a year away. */
    fun next(date: LocalDate): LocalDate = generateSequence(date.plus(1, DateTimeUnit.DAY)) { it.plus(1, DateTimeUnit.DAY) }.first(::fallsOn)

    companion object {
        /** The rhythms the app knows, in months. Each divides a year, so the same months return every year. */
        val RHYTHMS = listOf(1, 3, 6, 12)
    }
}

/** 28 to 31, worked out as the day before the first of the next month. */
private fun LocalDate.lastDayOfMonth(): Int =
    LocalDate(year, month, 1).plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY).day
