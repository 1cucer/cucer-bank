/*
 * What an account can take: a few things that go wrong in ordinary lives, each tried on the same futures.
 */
package com.cucer.bank.engine

import kotlinx.datetime.daysUntil

/** Something that goes wrong, without the person having planned it. */
enum class Shock {
    /** The largest income of the next month comes a month late. */
    LatePay,
    /** The largest income of the next month never comes. */
    LostPay,
    /** A bill of [Shocks.SUDDEN_BILL] has to be paid today. */
    SuddenBill,
    /** Bills and daily spending cost [Shocks.DEARER] percent more, from today on. */
    DearerLife,
}

/**
 * How an account stands up to every [Shock], and how long it would last on its own.
 *
 * No shock changes the plan. Each is tried alone, on the luck that all simulations share, so the figures can be compared
 * with each other and with everything else the app shows.
 */
data class Shocks(
    /** The share of futures, 0 to 1, that go below zero under each shock. An account without income has no pay to lose. */
    val risks: Map<Shock, Double>,
    /**
     * The day, counted from today, by which half of all futures are below zero if no money comes in any more. Null when
     * that day lies beyond the simulation.
     */
    val lastsUntil: Int?,
) {
    /** The shocks that leave the risk within [Outlook.ACCEPTED_RISK]. */
    val withstood: Set<Shock> get() = risks.filterValues { it <= Outlook.ACCEPTED_RISK }.keys

    companion object {
        /** About what a broken washing machine and the visit of a plumber cost together. */
        val SUDDEN_BILL = 1000.euros
        /** How much dearer life becomes in [Shock.DearerLife], in percent. */
        const val DEARER = 10
        /** How late [Shock.LatePay] is, in days. */
        private const val LATE = 30

        /** Tries every shock on [holding]. [now] holds the futures of that same plan as it stands, with [balance] on the account. */
        fun of(holding: Holding, balance: Cents, now: Outlook, luck: Luck = Luck.Standard): Shocks {
            fun under(whatIf: WhatIf) = whatIf.applyTo(holding).let {
                Outlook(Walks.simulate(now.today, it.recurring, it.spending, luck), balance, holding.scheduled)
            }
            val pay = holding.recurring.filter { it.amount > Cents.Zero }
                .map { it to now.today.daysUntil(it.next(now.today)) }.filter { (_, day) -> day <= Outlook.PAY_CYCLE }
                .maxByOrNull { (item, _) -> item.amount }
            val risks = buildMap {
                if (pay != null) {
                    val (item, day) = pay
                    // Money that does not come is a payment on its day, and money that comes later is one that is given back.
                    put(Shock.LatePay, now.risk(listOf(Part(day, item.amount), Part(day + LATE, -item.amount))))
                    put(Shock.LostPay, now.risk(listOf(Part(day, item.amount))))
                }
                put(Shock.SuddenBill, now.risk(SUDDEN_BILL))
                put(Shock.DearerLife, under(WhatIf(bills = DEARER, spending = DEARER)).risk())
            }
            val alone = under(WhatIf(income = -100))
            return Shocks(risks, (0..alone.days).firstOrNull { alone.below(it) >= 0.5 })
        }
    }
}
