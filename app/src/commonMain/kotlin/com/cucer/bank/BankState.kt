package com.cucer.bank

import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cucer.bank.engine.Account
import com.cucer.bank.engine.Bank
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Holding
import com.cucer.bank.engine.Outlook
import com.cucer.bank.engine.Recurring
import com.cucer.bank.engine.Scheduled
import com.cucer.bank.engine.Spending
import com.cucer.bank.engine.Walks
import com.cucer.bank.engine.WhatIf
import com.cucer.bank.engine.euros
import kotlinx.datetime.LocalDate

/**
 * What the screens show and what a person can do: the bank, the selected account, and the decision that is
 * being tried but not yet made.
 *
 * The rules of money live in the engine. This class connects them to the screen, remembers earlier banks for
 * undo, and saves to the [vault] after every change.
 */
@Stable
class BankState(clock: LocalDate, private val vault: Vault = Vault.InMemory()) {
    /** Something the person should know about saving, or null when all is well. */
    var notice by mutableStateOf<String?>(null)
        private set

    private val start = load() ?: Saved(demo = Demo.bank(clock), selected = Demo.Everyday.name)
    private var demo by mutableStateOf(start.demo)
    private var own by mutableStateOf(start.own)

    /** False while the invented demo customer is shown, true for the person's own figures. */
    var showsOwn by mutableStateOf(start.showsOwn)
        private set
    val hasOwn get() = own != null
    val bank: Bank get() = own.takeIf { showsOwn } ?: demo
    val today: LocalDate get() = bank.asOf

    /** The account that the header, the sky and every tab are about. */
    var selected by mutableStateOf(bank.accounts.find { it.name == start.selected } ?: bank.accounts.first())
        private set
    val holding: Holding get() = bank.holding(selected)
    val balance: Cents get() = bank.balance(selected)

    private data class Step(val bank: Bank, val selected: Account)
    private var history by mutableStateOf(emptyList<Step>())
    val canUndo get() = history.isNotEmpty()

    // The decision being tried. None of this is saved: it is a thought, not a fact.
    var amount by mutableStateOf(if (showsOwn) Cents.Zero else 890.euros)
        private set
    var day by mutableIntStateOf(0)
        private set
    var label by mutableStateOf(if (showsOwn) "" else "Camera lens")
        private set
    var whatIf by mutableStateOf(WhatIf.None)
        private set

    /** True after a first press on a risky payment, until the person confirms it or changes anything. */
    var asksToConfirm by mutableStateOf(false)
        private set

    // Two steps, because a payment changes the balance but not the walks, and simulating is the larger part.
    private val realWalks by derivedStateOf { simulate(today, holding.recurring, holding.spending) }
    private val realOutlook by derivedStateOf { Outlook(realWalks, balance, holding.scheduled) }

    /** The futures as the plan stands, without any what-if. */
    val outlookNow: Outlook get() = realOutlook

    /** The futures on the screen: the plan as it stands, seen through the what-if when there is one. */
    val outlook by derivedStateOf {
        if (!whatIf.isOn) realOutlook
        else whatIf.applyTo(holding).let { Outlook(simulate(today, it.recurring, it.spending), balance, it.scheduled) }
    }
    val free by derivedStateOf { outlook.freeToSpend() }
    val risk by derivedStateOf { outlook.risk(amount, day) }

    /** A day that makes this payment fine, when the chosen one does not. */
    val betterDay by derivedStateOf {
        if (amount == Cents.Zero || risk <= Outlook.ACCEPTED_RISK) null else outlook.firstGoodDay(amount)
    }
    val canCommit by derivedStateOf { if (day == 0) bank.canPay(selected, amount) else amount > Cents.Zero }

    /** The fullest other account, when it can spare [TopUp]. */
    val helper: Account? by derivedStateOf {
        bank.accounts.filter { it != selected }.maxByOrNull(bank::balance)?.takeIf { bank.balance(it) >= TopUp }
    }

    init { turnTo(clock) }

    fun select(account: Account) {
        if (account == selected || account !in bank.accounts) return
        selected = account
        forgetTrial()
        save()
    }

    fun tryAmount(value: Cents, name: String = label) { amount = value; label = name; asksToConfirm = false }
    fun tryDay(value: Int) { day = value.coerceIn(0, outlook.lastDay); asksToConfirm = false }
    fun tryWhatIf(value: WhatIf) { whatIf = value; asksToConfirm = false }
    fun name(value: String) { label = value }
    fun cancelConfirm() { asksToConfirm = false }

    /**
     * Makes the payment, or schedules it for the chosen day.
     *
     * A payment that sinks more futures than [Outlook.ACCEPTED_RISK] takes two presses. The app does not
     * forbid it, since it is the person's money, but it does not let it happen by accident either.
     */
    fun commit() {
        if (!canCommit) return
        if (risk > Outlook.ACCEPTED_RISK && !asksToConfirm) { asksToConfirm = true; return }
        val name = label.trim().ifEmpty { "Payment" }
        change(
            if (day == 0) bank.pay(selected, name, Bank.Merchant, amount)
            else bank.schedule(selected, Scheduled(outlook.date(day), name, amount)),
        )
        tryAmount(Cents.Zero, "")
    }

    fun cancel(payment: Scheduled) = change(bank.cancel(selected, payment))

    fun topUp() { helper?.let { move(it, selected, TopUp) } }

    fun canMove(from: Account, to: Account, amount: Cents) = from != to && bank.canPay(from, amount)
    fun move(from: Account, to: Account, amount: Cents) { if (canMove(from, to, amount)) change(bank.transfer(from, to, amount)) }

    fun setBalance(target: Cents) = change(bank.setBalance(selected, target))

    /** Opens an account and shows it, since the next thing a person wants is to fill it in. */
    fun open(name: String, opening: Cents) {
        if (!bank.canOpen(name)) return
        change(bank.open(name, opening))
        selected = bank.accounts.last()
        forgetTrial()
        save()
    }

    fun setSpending(spending: Spending) = change(bank.plan(selected) { it.copy(spending = spending) }, together = true)

    /** Puts [item] in the place of [old], or adds it when there is no old one. */
    fun putRecurring(old: Recurring?, item: Recurring) = change(bank.plan(selected) { holding ->
        val at = holding.recurring.indexOf(old)
        holding.copy(
            recurring = if (at < 0) holding.recurring + item
            else holding.recurring.toMutableList().apply { set(at, item) },
        )
    })

    fun removeRecurring(item: Recurring) = change(bank.plan(selected) { it.copy(recurring = it.recurring - item) })

    fun undo() {
        val step = history.lastOrNull() ?: return
        history = history.dropLast(1)
        lastSpendingChange = null
        // Undo takes back a decision, not the calendar: what fell due since then is booked again.
        replace(step.bank.settle(today))
        if (selected != step.selected) { selected = step.selected; forgetTrial() }
        asksToConfirm = false
        save()
    }

    /** Shows the person's own figures. The first time, that is one empty account. */
    fun showOwn() {
        if (own == null) own = Bank(today, listOf(Holding(Account("Everyday", own = true))))
        show(own = true)
    }

    fun showDemo() = show(own = false)

    /** Starts the open bank afresh: the demo as it was invented, or the person's own as one empty account. */
    fun startOver() {
        val now = today
        if (showsOwn) own = Bank(now, listOf(Holding(Account("Everyday", own = true)))) else demo = Demo.bank(now)
        show(showsOwn)
    }

    /** Moves both banks to the day on the clock and books what fell due since they were last open. */
    fun turnTo(clock: LocalDate) {
        val before = demo to own
        demo = demo.settle(clock)
        own = own?.settle(clock)
        if (before != demo to own) { asksToConfirm = false; save() }
    }

    private fun show(own: Boolean) {
        showsOwn = own
        selected = bank.accounts.first()
        history = emptyList()
        lastSpendingChange = null
        forgetTrial()
        save()
    }

    private fun forgetTrial() {
        tryAmount(Cents.Zero, "")
        day = 0
        whatIf = WhatIf.None
    }

    private var lastSpendingChange: Account? = null

    /** Applies a change and remembers the bank before it. Changes made [together], as by one slider, undo as one. */
    private fun change(next: Bank, together: Boolean = false) {
        if (next == bank) return
        if (!together || lastSpendingChange != selected) history = history + Step(bank, selected)
        lastSpendingChange = selected.takeIf { together }
        replace(next)
        asksToConfirm = false
        save()
    }

    private fun replace(next: Bank) { if (showsOwn) own = next else demo = next }

    private fun simulate(today: LocalDate, recurring: List<Recurring>, spending: Spending) = Walks.simulate(today, recurring, spending)

    /** What was saved last time. Text that cannot be read is set aside and never thrown away. */
    private fun load(): Saved? {
        val text = try {
            vault.read(Vault.BANK) ?: return null
        } catch (_: Exception) {
            notice = CANNOT_SAVE
            return null
        }
        return try {
            Saved.fromText(text)
        } catch (_: IllegalArgumentException) {
            notice = "The saved figures could not be read. They were set aside, and the demo starts fresh."
            try { vault.write(Vault.UNREADABLE, text) } catch (_: Exception) { notice = CANNOT_SAVE }
            null
        }
    }

    private fun save() {
        try {
            vault.write(Vault.BANK, Saved(demo = demo, own = own, showsOwn = showsOwn, selected = selected.name).toText())
            if (notice == CANNOT_SAVE) notice = null
        } catch (_: Exception) {
            notice = CANNOT_SAVE
        }
    }

    companion object {
        val TopUp = 500.euros
        const val CANNOT_SAVE = "This device does not let the app save. Your changes last until you close it."
    }
}
