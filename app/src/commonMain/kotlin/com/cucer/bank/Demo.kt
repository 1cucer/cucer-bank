package com.cucer.bank

import com.cucer.bank.engine.Account
import com.cucer.bank.engine.Bank
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Entry
import com.cucer.bank.engine.Holding
import com.cucer.bank.engine.Ledger
import com.cucer.bank.engine.Outlook
import com.cucer.bank.engine.Recurring
import com.cucer.bank.engine.Spending
import com.cucer.bank.engine.Walks
import com.cucer.bank.engine.euros
import com.cucer.bank.engine.sum
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/** An invented customer. Nobody here is real, and neither is the money. */
object Demo {
    val Everyday = Account("Everyday", own = true)
    val Reserve = Account("Reserve", own = true)
    val Travel = Account("Travel", own = true)

    data class Idea(val label: String, val amount: Cents)
    val ideas = listOf(
        Idea("Weekend in Lisbon", 420.euros),
        Idea("Camera lens", 890.euros),
        Idea("Course fee", 1500.euros),
    )

    private val spending = Spending(43.euros, surprises = true)
    private val recurring = listOf(
        Recurring(15, "Salary", 3500.euros),
        Recurring(1, "Rent", -(1150.euros)),
        Recurring(5, "Car loan", -(240.euros)),
        Recurring(12, "Phone and streaming", -(32.euros)),
        Recurring(20, "Energy", -(140.euros)),
    )

    fun bank(today: LocalDate): Bank {
        fun ago(days: Int) = today.minus(days, DateTimeUnit.DAY)
        val spent = listOf(
            Entry(ago(5), "Pharmacy", Everyday, Account("Pharmacy"), Cents(1890)),
            Entry(ago(3), "Dinner", Everyday, Account("Osteria"), Cents(5250)),
            Entry(ago(2), "Metro pass", Everyday, Account("City transport"), Cents(3900)),
            Entry(ago(1), "Groceries", Everyday, Account("Market"), Cents(6480)),
        )
        // The story should hold on any date the demo is opened, so the balance is chosen to leave about
        // €264 free to spend: some room, but not enough for the lens.
        val rich = 100_000.euros
        val balance = rich - Outlook(Walks.simulate(today, recurring, spending), rich).freeToSpend() + Cents(26437)
        val opening = listOf(
            Entry(ago(30), "Opening balance", Bank.World, Travel, 1240.euros),
            Entry(ago(30), "Opening balance", Bank.World, Reserve, 6000.euros),
            Entry(ago(30), "Opening balance", Bank.World, Everyday, balance + spent.map { it.amount }.sum()),
        )
        return Bank(
            today,
            listOf(Holding(Everyday, spending, recurring), Holding(Reserve), Holding(Travel)),
            Ledger(opening + spent),
        )
    }
}
