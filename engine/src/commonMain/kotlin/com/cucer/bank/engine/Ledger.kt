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

/** One movement of money. It is a fact about the past, so it is added and never edited. */
@Serializable
data class Entry(val date: LocalDate, val label: String, val from: Account, val to: Account, val amount: Cents) {
    init {
        require(amount > Cents.Zero) { "An entry moves a positive amount, got $amount" }
        require(from != to) { "An entry moves money between two accounts" }
    }
}

/**
 * A double-entry ledger that only grows. A balance is never stored, only added up from the entries,
 * so the history and the balance cannot disagree.
 */
@Serializable
data class Ledger(val entries: List<Entry> = emptyList()) {
    val accounts: Set<Account> get() = entries.flatMapTo(linkedSetOf()) { listOf(it.from, it.to) }

    operator fun plus(entry: Entry) = Ledger(entries + entry)

    fun balance(account: Account): Cents = entries.fold(Cents.Zero) { sum, entry ->
        when (account) {
            entry.to -> sum + entry.amount
            entry.from -> sum - entry.amount
            else -> sum
        }
    }

    /** Always zero: money moves, it never appears. */
    fun total(): Cents = accounts.map(::balance).sum()
}
