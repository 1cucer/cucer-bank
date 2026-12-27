/*
 * The history of all money: who paid whom, when, and how the app knows about it.
 */
package com.cucer.bank.engine

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/**
 * A place money can be. The outside world is made of accounts too, so that every entry has two sides.
 *
 * [own] marks the customer's accounts. It is part of the identity: a customer may name an account after
 * their favourite shop, and its money must still never mix with the shop's.
 */
@Serializable
data class Account(val name: String, val own: Boolean = false)

/** How the ledger came to know about an entry. */
@Serializable
enum class Origin {
    /** The person did it in the app. */
    Typed,

    /** It fell due according to the plan. The app assumes that it happened, and a bank statement can prove it. */
    Expected,

    /** It was read from a bank statement. */
    Imported,
}

/** One movement of money. It is never edited; see [Bank.import] for the one case in which it is replaced. */
@Serializable
data class Entry(
    val date: LocalDate,
    val label: String,
    val from: Account,
    val to: Account,
    val amount: Cents,
    val origin: Origin = Origin.Typed,
) {
    init {
        require(amount > Cents.Zero) { "An entry moves a positive amount, got $amount" }
        require(from != to) { "An entry moves money between two accounts" }
    }

    /** What this entry does to the balance of [account]: positive, negative, or zero when it is not involved. */
    fun changeOf(account: Account): Cents = when (account) {
        to -> amount
        from -> -amount
        else -> Cents.Zero
    }

    /** The side that is not [account]. */
    fun otherSide(account: Account): Account = if (to == account) from else to
}

/**
 * A double-entry ledger that only grows. A balance is never stored, only added up from the entries,
 * so the history and the balance cannot disagree.
 */
@Serializable
data class Ledger(val entries: List<Entry> = emptyList()) {
    /** Every account that ever appeared, the outside world included. */
    val accounts: Set<Account> get() = entries.flatMapTo(linkedSetOf()) { listOf(it.from, it.to) }

    /** A new ledger with one more entry. This one stays as it is. */
    operator fun plus(entry: Entry) = Ledger(entries + entry)

    /** What [account] holds, or held at the end of the day [on] when one is given. */
    fun balance(account: Account, on: LocalDate? = null): Cents = entries.fold(Cents.Zero) { sum, entry ->
        if (on != null && entry.date > on) sum else sum + entry.changeOf(account)
    }

    /** Always zero: money moves, it never appears. */
    fun total(): Cents = accounts.map(::balance).sum()
}
