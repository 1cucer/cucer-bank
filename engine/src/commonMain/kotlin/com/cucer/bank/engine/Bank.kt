package com.cucer.bank.engine

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable

/** A one-off payment that has been promised but not made yet. */
@Serializable
data class Scheduled(val date: LocalDate, val label: String, val amount: Cents) {
    init {
        require(amount > Cents.Zero) { "Cannot schedule $amount" }
    }
}

/**
 * One of the customer's accounts together with everything expected to happen to it.
 *
 * It deliberately has no balance of its own. The balance comes from the [Ledger] alone.
 */
@Serializable
data class Holding(
    val account: Account,
    val spending: Spending = Spending(),
    val recurring: List<Recurring> = emptyList(),
    val scheduled: List<Scheduled> = emptyList(),
) {
    init {
        require(account.own) { "${account.name} does not belong to the customer" }
    }

    /** An average month, weighed: what comes in against what goes out. */
    val month: MonthlyBalance get() = MonthlyBalance(
        income = recurring.map { it.amount }.filter { it > Cents.Zero }.sum(),
        bills = -recurring.map { it.amount }.filter { it < Cents.Zero }.sum(),
        spending = spending.perMonth,
    )
}

/** Income on one side of the scale, bills and daily spending on the other. All three are positive amounts. */
data class MonthlyBalance(val income: Cents, val bills: Cents, val spending: Cents) {
    val out: Cents get() = bills + spending
    val left: Cents get() = income - out

    /** How far the scale leans, from -1 (money only goes out) through 0 (even) to 1 (money only comes in). */
    val lean: Double get() {
        val both = income + out
        return if (both == Cents.Zero) 0.0 else left.value.toDouble() / both.value
    }
}

/**
 * The customer's whole bank on one day: accounts, plans and history.
 *
 * It never changes. Each operation returns a new bank, which makes undo free and lets a test compare two
 * banks as plain values. Every rule about what may be done lives here, so no screen can bypass it.
 */
@Serializable
data class Bank(
    /** The day up to which the ledger is complete. New entries carry this date. */
    val asOf: LocalDate,
    val holdings: List<Holding>,
    val ledger: Ledger = Ledger(),
) {
    init {
        require(holdings.isNotEmpty()) { "A bank has at least one account" }
        require(holdings.distinctBy { it.account.name.lowercase() }.size == holdings.size) { "Two accounts share a name" }
    }

    val accounts: List<Account> get() = holdings.map { it.account }

    fun holding(account: Account): Holding = holdings.first { it.account == account }

    fun balance(account: Account): Cents = ledger.balance(account)

    fun canPay(from: Account, amount: Cents) = amount > Cents.Zero && amount <= balance(from)

    fun pay(from: Account, label: String, to: Account, amount: Cents): Bank {
        require(from in accounts) { "${from.name} is not an account of this bank" }
        require(canPay(from, amount)) { "Cannot pay $amount from ${balance(from)}" }
        return copy(ledger = ledger + Entry(asOf, label, from, to, amount))
    }

    fun transfer(from: Account, to: Account, amount: Cents): Bank {
        require(to in accounts) { "${to.name} is not an account of this bank" }
        return pay(from, "Own transfer", to, amount)
    }

    /**
     * Makes the balance equal to [target], as when a person copies the figure from their real account.
     *
     * The history is not rewritten to fit. The difference is booked as an entry of its own, so the ledger
     * keeps adding up and shows openly that a correction was made.
     */
    fun setBalance(account: Account, target: Cents, label: String = "Balance set by you"): Bank {
        require(account in accounts) { "${account.name} is not an account of this bank" }
        val gap = target - balance(account)
        return when {
            gap > Cents.Zero -> copy(ledger = ledger + Entry(asOf, label, World, account, gap))
            gap < Cents.Zero -> copy(ledger = ledger + Entry(asOf, label, account, World, -gap))
            else -> this
        }
    }

    fun canOpen(name: String) = name.isNotBlank() && accounts.none { it.name.equals(name.trim(), ignoreCase = true) }

    /** Opens an account. One that starts empty has no entry yet, because an entry must move money. */
    fun open(name: String, opening: Cents = Cents.Zero): Bank {
        require(canOpen(name)) { "Cannot open an account named “$name”" }
        val account = Account(name.trim(), own = true)
        return copy(holdings = holdings + Holding(account)).setBalance(account, opening, "Opening balance")
    }

    /** Changes the plan of one account: its monthly items, its spending or its scheduled payments. */
    fun plan(account: Account, change: (Holding) -> Holding): Bank {
        require(account in accounts) { "${account.name} is not an account of this bank" }
        return copy(holdings = holdings.map { if (it.account == account) change(it) else it })
    }

    fun schedule(from: Account, payment: Scheduled): Bank {
        require(payment.date > asOf) { "A payment for ${payment.date} cannot be scheduled on $asOf" }
        return plan(from) { it.copy(scheduled = (it.scheduled + payment).sortedBy(Scheduled::date)) }
    }

    /** Drops one scheduled payment. Only one, even when the same payment was scheduled twice. */
    fun cancel(from: Account, payment: Scheduled): Bank = plan(from) { it.copy(scheduled = it.scheduled - payment) }

    /**
     * Brings the bank up to [today]: every monthly item and scheduled payment that has fallen due since
     * [asOf] becomes a ledger entry, dated on its own day.
     *
     * A due payment is booked even when the money is missing, and the balance then goes below zero. Hiding
     * it would hide the very thing this app exists to show. Daily spending is not booked, since nobody told
     * the bank about it; the customer sets the balance instead. A clock that runs backwards changes nothing.
     */
    fun settle(today: LocalDate): Bank {
        if (today <= asOf) return this
        val due = mutableListOf<Entry>()
        var date = asOf
        while (date < today) {
            date = date.plus(1, DateTimeUnit.DAY)
            for (holding in holdings) {
                for (item in holding.recurring) if (item.fallsOn(date)) {
                    val outside = Account(item.label)
                    due += if (item.amount > Cents.Zero) Entry(date, item.label, outside, holding.account, item.amount)
                    else Entry(date, item.label, holding.account, outside, -item.amount)
                }
                for (payment in holding.scheduled) if (payment.date == date) {
                    due += Entry(date, payment.label, holding.account, Merchant, payment.amount)
                }
            }
        }
        return copy(
            asOf = today,
            holdings = holdings.map { holding -> holding.copy(scheduled = holding.scheduled.filter { it.date > today }) },
            ledger = Ledger(ledger.entries + due),
        )
    }

    companion object {
        /** Where money comes from when it enters the bank for the first time. */
        val World = Account("World")

        /** The other side of a payment when the customer did not name one. */
        val Merchant = Account("Merchant")
    }
}
