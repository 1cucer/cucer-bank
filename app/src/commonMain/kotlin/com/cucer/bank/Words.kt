/*
 * How the app puts figures into words. It is kept apart from the drawing, so that tests can check what is said.
 */
package com.cucer.bank

import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Outlook
import com.cucer.bank.engine.Recurring
import kotlin.math.roundToInt
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month

/** The sentence under the sky. [strong] is the part to stress. */
data class Verdict(val before: String, val strong: String, val after: String) {
    override fun toString() = before + strong + after
}

/** A date as people say it, such as "5 January". */
fun LocalDate.spoken() = "$day ${month.name.lowercase().replaceFirstChar { it.uppercase() }}"

/** A risk as a count of futures. A small risk is never rounded down to none. */
fun outOf100(risk: Double): String = when {
    risk == 0.0 -> "none"
    risk < 0.01 -> "fewer than 1"
    risk > 0.99 && risk < 1.0 -> "more than 99"
    else -> (risk * 100).roundToInt().toString()
}

/** "1 future falls", but "2 futures fall". */
private fun falls(count: String) = if (count == "1" || count == "fewer than 1") "falls" else "fall"

/**
 * The answer to the payment being tried, in one sentence: how many of 100 futures go below zero, and which day
 * would be better.
 *
 * Without an amount it describes the plan as it stands: the risk today, or the likely balance on the chosen
 * day. [risk] is the share that belongs to exactly this payment, and [betterDay] is null when no other day is
 * needed or none is in sight.
 */
fun verdict(outlook: Outlook, amount: Cents, day: Int, risk: Double, betterDay: Int?, parts: Int = 1): Verdict {
    val on = if (day == 0) "today" else "on ${outlook.date(day).spoken()}"
    val end = outlook.date(outlook.days).spoken()
    if (amount == Cents.Zero) {
        val band = outlook.band(day)
        fun Cents.short() = format(decimals = false)
        return if (day == 0) {
            val count = outOf100(risk)
            Verdict("With no new payment, ", "$count of 100 futures", " ${falls(count)} below zero before $end.")
        } else Verdict(
            "${on.replaceFirstChar { it.uppercase() }} you will most likely have ", band.middle.short(),
            if (band.low == band.high) "." else ", and between ${band.low.short()} and ${band.high.short()} in 9 of 10 futures.",
        )
    }
    val count = outOf100(risk)
    val advice = when {
        risk <= Outlook.ACCEPTED_RISK || parts > 1 -> ""
        betterDay == null -> " No day in sight makes it safe."
        else -> {
            val then = outOf100(outlook.risk(amount, betterDay))
            // "Wait" only makes sense for a later day; an earlier one can be better too, before a bigger bill.
            (if (betterDay > day) " Wait until " else " Do it on ") + "${outlook.date(betterDay).spoken()} and it is $then."
        }
    }
    return Verdict(
        "Pay ${amount.format(decimals = false)} ${if (parts > 1) "in $parts monthly parts" else on} and ", "$count of 100 futures",
        " ${falls(count)} below zero before $end.$advice",
    )
}

/**
 * The day of a monthly item, such as "1st of the month". On a shorter month, the 29th to the 31st fall on its
 * last day.
 */
fun monthDay(day: Int): String {
    val ending = when {
        day in 11..13 -> "th"
        day % 10 == 1 -> "st"
        day % 10 == 2 -> "nd"
        day % 10 == 3 -> "rd"
        else -> "th"
    }
    return "$day$ending of the month"
}

/** The day of the year on which a yearly item comes, such as "2 January". */
fun monthAndDay(item: Recurring): String = "${item.dayOfMonth} ${Month(item.month).name.lowercase().replaceFirstChar { it.uppercase() }}"

/** How often something comes back. */
fun rhythm(every: Int): String = when (every) {
    1 -> "Every month"
    12 -> "Every year"
    else -> "Every $every months"
}

/** When a regular item moves: "1st of the month", or for a rarer one "Every year, next on 2 January". */
fun Recurring.spoken(today: LocalDate): String =
    if (every == 1) monthDay(dayOfMonth) else "${rhythm(every)}, next on ${next(today).spoken()}"

/** A percentage of change, such as `+10%`, `−20%` or `as now`. */
fun change(percent: Int): String = when {
    percent == 0 -> "as now"
    percent > 0 -> "+$percent%"
    else -> "−${-percent}%"
}
