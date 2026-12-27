package com.cucer.bank

import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Outlook
import kotlin.math.roundToInt
import kotlinx.datetime.LocalDate

/** The sentence under the sky. [strong] is the part to stress. */
data class Verdict(val before: String, val strong: String, val after: String) {
    override fun toString() = before + strong + after
}

fun LocalDate.spoken() = "$day ${month.name.lowercase().replaceFirstChar { it.uppercase() }}"

/** A risk as a count of futures. A small risk is never rounded down to none. */
fun outOf100(risk: Double): String = when {
    risk == 0.0 -> "none"
    risk < 0.01 -> "fewer than 1"
    risk > 0.99 && risk < 1.0 -> "more than 99"
    else -> (risk * 100).roundToInt().toString()
}

private fun falls(count: String) = if (count == "1" || count == "fewer than 1") "falls" else "fall"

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

/** The day of a monthly item, as people say it. The 29th to the 31st mean the last day of a shorter month. */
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

/** A percentage of change, such as `+10%`, `−20%` or `as now`. */
fun change(percent: Int): String = when {
    percent == 0 -> "as now"
    percent > 0 -> "+$percent%"
    else -> "−${-percent}%"
}
