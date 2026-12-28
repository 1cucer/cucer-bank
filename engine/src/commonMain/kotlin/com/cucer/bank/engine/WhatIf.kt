/*
 * Questions about a different life, asked without changing the real plan.
 */
package com.cucer.bank.engine

import kotlin.math.roundToLong

/**
 * A question about a different life: what if income, bills or daily spending changed by some percent?
 *
 * It is a lens over a [Holding] and never touches the real one. Zero means "as it is now" and -100 means
 * "gone". What is put aside is neither a bill nor spending, so it stays as it is. Monthly items keep their day, because the day a salary arrives matters as much as its size.
 */
data class WhatIf(val income: Int = 0, val bills: Int = 0, val spending: Int = 0) {
    init {
        require(income >= -100 && bills >= -100 && spending >= -100) { "Nothing can shrink by more than all of it" }
    }

    /** False when nothing is different from now. */
    val isOn: Boolean get() = this != None

    /** The plan of [holding] as it would be in that life. An item that shrinks to nothing is left out. */
    fun applyTo(holding: Holding): Holding = if (!isOn) holding else holding.copy(
        recurring = holding.recurring.mapNotNull { item ->
            val percent = when {
                item.amount > Cents.Zero -> income
                holding.category(item.label) == Category.Savings -> 0
                else -> bills
            }
            val amount = item.amount.changedBy(percent)
            if (amount == Cents.Zero) null else item.copy(amount = amount)
        },
        spending = holding.spending.copy(daily = holding.spending.daily.changedBy(spending)),
    )

    /** An amount made larger or smaller by some percent, rounded to the cent. */
    private fun Cents.changedBy(percent: Int) = Cents((value * (100 + percent) / 100.0).roundToLong())

    companion object {
        /** Life as it is now. */
        val None = WhatIf()
    }
}
