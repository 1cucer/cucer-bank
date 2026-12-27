package com.cucer.bank.engine

import kotlin.math.roundToLong

/**
 * A question about a different life: what if income, bills or daily spending changed by some percent?
 *
 * It is a lens over a [Holding] and never touches the real one. Zero means "as it is now" and -100 means
 * "gone". Monthly items keep their day, because the day a salary arrives matters as much as its size.
 */
data class WhatIf(val income: Int = 0, val bills: Int = 0, val spending: Int = 0) {
    init {
        require(income >= -100 && bills >= -100 && spending >= -100) { "Nothing can shrink by more than all of it" }
    }

    val isOn: Boolean get() = this != None

    fun applyTo(holding: Holding): Holding = if (!isOn) holding else holding.copy(
        recurring = holding.recurring.mapNotNull { item ->
            val amount = item.amount.changedBy(if (item.amount > Cents.Zero) income else bills)
            if (amount == Cents.Zero) null else item.copy(amount = amount)
        },
        spending = holding.spending.copy(daily = holding.spending.daily.changedBy(spending)),
    )

    private fun Cents.changedBy(percent: Int) = Cents((value * (100 + percent) / 100.0).roundToLong())

    companion object {
        val None = WhatIf()
    }
}
