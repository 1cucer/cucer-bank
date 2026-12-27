package com.cucer.bank.engine

import kotlinx.datetime.LocalDate

/** A one-off payment that has been promised but not made yet. */
data class Scheduled(val date: LocalDate, val label: String, val amount: Cents)

/** Everything the bank knows about its customer. Each operation returns a new bank, which makes undo free. */
data class Bank(
    val everyday: Account,
    val ledger: Ledger,
    val recurring: List<Recurring>,
    val scheduled: List<Scheduled> = emptyList(),
) {
    val balance: Cents get() = ledger.balance(everyday)

    fun canPay(amount: Cents) = amount > Cents.Zero && amount <= balance

    fun pay(on: LocalDate, label: String, to: Account, amount: Cents): Bank {
        require(canPay(amount)) { "Cannot pay $amount from $balance" }
        return copy(ledger = ledger + Entry(on, label, everyday, to, amount))
    }

    fun schedule(payment: Scheduled): Bank {
        require(payment.amount > Cents.Zero) { "Cannot schedule ${payment.amount}" }
        return copy(scheduled = (scheduled + payment).sortedBy { it.date })
    }

    fun transfer(on: LocalDate, from: Account, amount: Cents): Bank {
        require(amount <= ledger.balance(from)) { "${from.name} does not hold $amount" }
        return copy(ledger = ledger + Entry(on, "Own transfer", from, everyday, amount))
    }
}
