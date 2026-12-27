/*
 * Money that moves on its own rhythm, such as a salary or a rent.
 */
package com.cucer.bank.engine

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable

/** Money that comes (positive) or goes (negative) every month. Day 31 means the last day of a shorter month. */
@Serializable
data class Recurring(val dayOfMonth: Int, val label: String, val amount: Cents) {
    init {
        require(dayOfMonth in 1..31) { "No month has a day $dayOfMonth" }
        require(amount != Cents.Zero) { "A monthly item moves some money" }
    }

    /** Whether the money moves on [date]. */
    fun fallsOn(date: LocalDate): Boolean = date.day == minOf(dayOfMonth, date.lastDayOfMonth())
}

/** 28 to 31, worked out as the day before the first of the next month. */
private fun LocalDate.lastDayOfMonth(): Int =
    LocalDate(year, month, 1).plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY).day
