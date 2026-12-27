/*
 * The demo: an invented customer whose money lets anybody try the app without showing their own.
 */
package com.cucer.bank

import kotlinx.datetime.DayOfWeek
import kotlin.math.abs
import kotlin.random.Random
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
    /** The account for salary, bills and daily spending. */
    val Everyday = Account("Everyday", own = true)
    /** Money put aside. Nothing regular happens on it. */
    val Reserve = Account("Reserve", own = true)
    /** A second small account, so that transfers have somewhere to go. */
    val Travel = Account("Travel", own = true)

    /** A purchase that can be tried with one press. */
    data class Idea(val label: String, val amount: Cents)
    /** Three purchases of different size, from one that is a little too much to one that clearly is. */
    val ideas = listOf(
        Idea("Weekend in Lisbon", 420.euros),
        Idea("Camera lens", 890.euros),
        Idea("Course fee", 1500.euros),
    )

    /** About 43 euros a day, with a rare larger cost now and then. The figure is invented. */
    private val spending = Spending(43.euros, surprises = true)
    /** One salary and four bills. All of them are invented. */
    private val recurring = listOf(
        Recurring(15, "Salary", 3500.euros),
        Recurring(1, "Rent", -(1150.euros)),
        Recurring(5, "Car loan", -(240.euros)),
        Recurring(12, "Phone and streaming", -(32.euros)),
        Recurring(20, "Energy", -(140.euros)),
    )

    /**
     * Seven months of an invented bank statement that fits this customer, in the shape a real bank exports.
     * It lets anybody try the import without showing the app their own money.
     */
    fun statement(today: LocalDate): String = buildString {
        val random = Random(4)
        appendLine("Invented statement for the demo")
        appendLine("Date;Name;Amount;Currency")
        fun line(date: LocalDate, name: String, cents: Int) =
            appendLine("$date;$name;${if (cents < 0) "-" else ""}${abs(cents) / 100}.${(abs(cents) % 100).toString().padStart(2, '0')};EUR")
        for (ago in STATEMENT_DAYS downTo 1) {
            val date = today.minus(ago, DateTimeUnit.DAY)
            when (date.day) {
                1 -> line(date, "Rent", -115_000)
                5 -> line(date, "Car loan", -24_000)
                // The price rises near the end, so that the demo has some news to tell.
                12 -> line(date, "Phone and streaming", if (ago > 32) -3200 else -3690)
                15 -> line(date, "Salary", 350_000)
                20 -> line(date, "Energy", -14_000)
            }
            val weekend = date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY
            if (random.nextInt(10) < 6) line(date, "Corner Market ${100 + random.nextInt(900)}", -random.nextInt(1500, 7500))
            if (random.nextInt(10) < if (weekend) 7 else 2) line(date, listOf("Osteria", "Cafe Lumen", "City Cinema")[random.nextInt(3)], -random.nextInt(900, 6500))
            if (random.nextInt(10) < 1) line(date, "City transport", -3900)
            if (random.nextInt(120) == 0) line(date, "Bike repair", -random.nextInt(9000, 30000))
        }
    }

    /** How many days the invented statement covers: about seven months. */
    private const val STATEMENT_DAYS = 210

    /**
     * The bank of the invented customer as it stands on [today]: three accounts, and a few purchases from the
     * days before.
     */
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
