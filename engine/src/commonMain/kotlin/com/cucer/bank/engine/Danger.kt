/*
 * Early warnings: when an account is likely to run dry, and what would help against it.
 */
package com.cucer.bank.engine

import kotlin.math.roundToLong

/** Something the customer can do about a [Danger], with the [risk] that would be left after doing it. */
sealed interface Remedy {
    /** The share of futures, 0 to 1, that would still go below zero. */
    val risk: Double

    /** Move [amount] over from another own account. */
    data class Move(val from: Account, val amount: Cents, override val risk: Double) : Remedy

    /** Spend [percent] less every day, which leaves [daily]. */
    data class SpendLess(val percent: Int, val daily: Cents, override val risk: Double) : Remedy

    /** Have the bill [item] collected on another day of the month. */
    data class Shift(val item: Recurring, val dayOfMonth: Int, override val risk: Double) : Remedy
}

/** An account that is likely to go below zero although nobody is trying a payment. */
data class Danger(
    /** The first day, counted from today, on which more futures than accepted are below zero. */
    val day: Int,
    /** The share of futures that go below zero at any point. */
    val risk: Double,
    /** What helps, each remedy tried on the same futures. The one that leaves the least risk comes first. */
    val remedies: List<Remedy>,
) {
    companion object {
        /** Nobody is asked to spend less than two fifths of what they spend now. */
        private const val LARGEST_CUT = 60
        /** Cuts are proposed in steps of five percent. */
        private const val CUT_STEP = 5
        /** Only the largest bills are tried on another day, since moving a small one changes little. */
        private const val BILLS_TRIED = 3

        /** Looks ahead for [account]. Null when its risk is within [Outlook.ACCEPTED_RISK]. */
        fun of(bank: Bank, account: Account, luck: Luck = Luck.Standard): Danger? {
            // The futures of an account under some plan. Every remedy is tried on the same luck, so the results
            // can be compared.
            fun outlook(of: Account, holding: Holding = bank.expected(of)) =
                Outlook(Walks.simulate(bank.asOf, holding.recurring, holding.spending, luck), bank.likelyBalance(of), holding.scheduled)

            val plan = bank.expected(account)
            val now = outlook(account)
            val risk = now.risk()
            if (risk <= Outlook.ACCEPTED_RISK) return null
            val shares = (0..now.days).map(now::below)
            val day = shares.indexOfFirst { it > Outlook.ACCEPTED_RISK }.takeIf { it >= 0 } ?: shares.indexOf(shares.max())

            val remedies = buildList {
                // Whole tens are easier to move, and rounding up keeps the promise.
                val missing = Cents((now.missing().value + 999) / 1000 * 1000)
                // The other account must be able to spare it, or the danger would only change places.
                bank.accounts.filter { it != account && bank.balance(it) >= missing }
                    .maxByOrNull(bank::balance)?.takeIf { outlook(it).freeToSpend() >= missing }?.let {
                        add(Remedy.Move(it, missing, now.risk(listOf(Part(0, -missing)))))
                    }
                if (plan.spending.daily > Cents.Zero) {
                    fun less(percent: Int) = plan.spending.copy(daily = Cents((plan.spending.daily.value * (100 - percent) / 100.0).roundToLong()))
                    fun riskWith(percent: Int) = outlook(account, plan.copy(spending = less(percent))).risk()
                    // Less spending is never riskier, so the smallest cut that is enough can be found by halving.
                    var low = 1
                    var high = LARGEST_CUT / CUT_STEP
                    if (riskWith(LARGEST_CUT) <= Outlook.ACCEPTED_RISK) {
                        while (low < high) {
                            val middle = (low + high) / 2
                            if (riskWith(middle * CUT_STEP) <= Outlook.ACCEPTED_RISK) high = middle else low = middle + 1
                        }
                    }
                    val percent = high * CUT_STEP
                    add(Remedy.SpendLess(percent, less(percent).daily, riskWith(percent)))
                }
                // A bill that comes just after the largest income finds the most money there.
                val payday = plan.recurring.filter { it.amount > Cents.Zero && it.every == 1 }.maxByOrNull { it.amount }?.dayOfMonth
                if (payday != null) {
                    val after = payday % 28 + 1
                    // The plan lists the account's own items first and its standing transfers after them.
                    plan.recurring.take(bank.holding(account).recurring.size).filter { it.amount < Cents.Zero && it.every == 1 && it.dayOfMonth != after }.sortedBy { it.amount }.take(BILLS_TRIED)
                        .map { bill ->
                            val moved = plan.copy(recurring = plan.recurring - bill + bill.copy(dayOfMonth = after))
                            Remedy.Shift(bill.copy(notBefore = null), after, outlook(account, moved).risk())
                        }
                        .minByOrNull { it.risk }?.let(::add)
                }
            }
            // Something that hardly helps is not a remedy.
            return Danger(day, risk, remedies.filter { it.risk <= risk * 0.75 }.sortedBy { it.risk })
        }
    }
}
