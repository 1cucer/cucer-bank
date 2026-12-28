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
fun LocalDate.spoken() = dayAndMonth(day, month)

private fun dayAndMonth(day: Int, month: Month) = say("{0} {1}", day, say(month.name.lowercase().replaceFirstChar { it.uppercase() }))

/** A risk as a count of futures. A small risk is never rounded down to none. */
fun outOf100(risk: Double): String = when {
    risk == 0.0 -> say("none")
    risk < 0.01 -> say("fewer than 1")
    risk > 0.99 && risk < 1.0 -> say("more than 99")
    else -> (risk * 100).roundToInt().toString()
}

/** Whether a sentence about this risk speaks of one future, as in "1 future falls". */
private fun isOne(risk: Double) = risk > 0.0 && (risk * 100).roundToInt() <= 1

/**
 * The answer to the payment being tried, in one sentence: how many of 100 futures go below zero, and which day
 * would be better.
 *
 * Without an amount it describes the plan as it stands: the risk today, or the likely balance on the chosen
 * day. [risk] is the share that belongs to exactly this payment, and [betterDay] is null when no other day is
 * needed or none is in sight.
 */
fun verdict(outlook: Outlook, amount: Cents, day: Int, risk: Double, betterDay: Int?, parts: Int = 1): Verdict {
    val on = if (day == 0) say("today") else say("on {0}", outlook.date(day).spoken())
    val end = outlook.date(outlook.days).spoken()
    val futures = say("{0} of 100 futures", outOf100(risk))
    val fall = " " + if (isOne(risk)) say("falls below zero before {0}.", end) else say("fall below zero before {0}.", end)
    if (amount == Cents.Zero) {
        val band = outlook.band(day)
        fun Cents.short() = format(decimals = false)
        return if (day == 0) Verdict(say("With no new payment,") + " ", futures, fall)
        else Verdict(
            say("{0} you will most likely have", on.replaceFirstChar { it.uppercase() }) + " ", band.middle.short(),
            if (band.low == band.high) "." else say(", and between {0} and {1} in 9 of 10 futures.", band.low.short(), band.high.short()),
        )
    }
    val advice = when {
        risk <= Outlook.ACCEPTED_RISK || parts > 1 -> ""
        betterDay == null -> " " + say("No day in sight makes it safe.")
        else -> {
            val then = outOf100(outlook.risk(amount, betterDay))
            val better = outlook.date(betterDay).spoken()
            // "Wait" only makes sense for a later day; an earlier one can be better too, before a bigger bill.
            " " + if (betterDay > day) say("Wait until {0} and it is {1}.", better, then) else say("Do it on {0} and it is {1}.", better, then)
        }
    }
    val price = amount.format(decimals = false)
    return Verdict((if (parts > 1) say("Pay {0} in {1} monthly parts and", price, parts) else say("Pay {0} {1} and", price, on)) + " ", futures, fall + advice)
}

/** A day of the month as people count it, such as "1st". */
fun ordinal(day: Int): String = say(
    when {
        day in 11..13 -> "{0}th"
        day % 10 == 1 -> "{0}st"
        day % 10 == 2 -> "{0}nd"
        day % 10 == 3 -> "{0}rd"
        else -> "{0}th"
    },
    day,
)

/**
 * The day of a monthly item, such as "1st of the month". On a shorter month, the 29th to the 31st fall on its
 * last day.
 */
fun monthDay(day: Int): String = say("{0} of the month", ordinal(day))

/** The day of the year on which a yearly item comes, such as "2 January". */
fun monthAndDay(item: Recurring): String = dayAndMonth(item.dayOfMonth, Month(item.month))

/** How often something comes back. */
fun rhythm(every: Int): String = when (every) {
    1 -> say("Every month")
    12 -> say("Every year")
    else -> say("Every {0} months", every)
}

/** When a regular item moves: "1st of the month", or for a rarer one "Every year, next on 2 January". */
fun Recurring.spoken(today: LocalDate): String =
    if (every == 1) monthDay(dayOfMonth) else say("{0}, next on {1}", rhythm(every), next(today).spoken())

/** A percentage of change, such as `+10%`, `−20%` or `as now`. */
fun change(percent: Int): String = when {
    percent == 0 -> say("as now")
    percent > 0 -> "+$percent%"
    else -> "−${-percent}%"
}
