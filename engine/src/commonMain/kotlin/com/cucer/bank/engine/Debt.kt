/*
 * Loans and instalments: bills that end one day, what is still owed on them, and what the interest costs.
 */
package com.cucer.bank.engine

import kotlin.math.pow
import kotlin.math.roundToLong
import kotlinx.datetime.LocalDate

/** A loan as it stands on one day. All amounts are positive. */
data class Debt(
    val item: Recurring,
    /** How many payments are left. */
    val payments: Int,
    /** All of them added up. */
    val toPay: Cents,
    /**
     * What the loan is worth today: the payments that are left without the interest they contain. A bank works to the
     * day and may ask a fee, so its own figure can differ a little.
     */
    val owed: Cents,
) {
    /** What the loan still costs on top of what is owed. Paying it off today saves about this much. */
    val interest: Cents get() = toPay - owed
    val ends: LocalDate get() = item.until!!

    companion object {
        /** More payments than this are a mistake in typing: it is fifty years. */
        const val MOST_PAYMENTS = 600

        /** How [item] stands on [today], or null when it is no loan or is paid off. */
        fun of(item: Recurring, today: LocalDate): Debt? {
            if (item.until == null || item.amount >= Cents.Zero || item.isOver(today)) return null
            var payments = 0
            var day = item.next(today)
            while (day <= item.until) { payments++; day = item.next(day) }
            val each = -item.amount.value
            val rate = item.interest / 100 / 12 * item.every
            val owed = if (rate == 0.0) each * payments else (each * (1 - (1 + rate).pow(-payments)) / rate).roundToLong()
            return Debt(item, payments, Cents(each * payments), Cents(owed))
        }
    }
}

/** This item with [payments] more after [today], the last of which ends it. */
fun Recurring.endingAfter(payments: Int, today: LocalDate): Recurring {
    require(payments in 1..Debt.MOST_PAYMENTS) { "A loan has 1 to ${Debt.MOST_PAYMENTS} payments left, not $payments" }
    val open = copy(until = null, notBefore = null)
    return copy(until = (1..payments).fold(today) { day, _ -> open.next(day) })
}

/** Something the customer would like to buy. [since] is the day on which the wish was written down. */
@kotlinx.serialization.Serializable
data class Wish(val label: String, val price: Cents, val since: LocalDate) {
    init { require(price > Cents.Zero) { "A wish has a price, got $price" } }
}
