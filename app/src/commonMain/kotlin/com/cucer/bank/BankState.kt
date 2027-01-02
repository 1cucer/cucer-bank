/*
 * The link between the engine and the screens: it holds the bank that is shown, the payment that is being
 * tried, undo, and saving.
 */
package com.cucer.bank

import com.cucer.bank.engine.Demo
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cucer.bank.engine.Account
import com.cucer.bank.engine.Bank
import com.cucer.bank.engine.Category
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Check
import com.cucer.bank.engine.Danger
import com.cucer.bank.engine.Debt
import com.cucer.bank.engine.Goal
import com.cucer.bank.engine.Habits
import com.cucer.bank.engine.Holding
import com.cucer.bank.engine.Outlook
import com.cucer.bank.engine.Part
import com.cucer.bank.engine.Reach
import com.cucer.bank.engine.Recurring
import com.cucer.bank.engine.Remedy
import com.cucer.bank.engine.Scheduled
import com.cucer.bank.engine.Spending
import com.cucer.bank.engine.Shocks
import com.cucer.bank.engine.Standing
import com.cucer.bank.engine.Statement
import com.cucer.bank.engine.StatementLine
import com.cucer.bank.engine.Walks
import com.cucer.bank.engine.Wish
import com.cucer.bank.engine.WhatIf
import com.cucer.bank.engine.euros
import com.cucer.bank.engine.familiar
import com.cucer.bank.engine.instalments
import com.cucer.bank.engine.toCsv
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

/**
 * What the screens show and what a person can do: the bank, the selected account, and the decision that is
 * being tried but not yet made.
 *
 * The rules of money live in the engine. This class connects them to the screen, remembers earlier banks for
 * undo, and saves to the [vault] after every change. The screens read its properties and are drawn again when
 * one of them changes. Figures that take work, such as a simulation, are calculated when first needed and kept
 * until something they depend on changes.
 */
@Stable
class BankState(clock: LocalDate, private val vault: Vault = Vault.InMemory()) {
    /** Something the person should know about saving, or null when all is well. */
    var notice by mutableStateOf<String?>(null)
        private set

    /** True when there are saved figures that could not be decrypted. Nothing is saved until the person decides. */
    var isLocked by mutableStateOf(false)
        private set

    /** True while a slider has changed something that is not written down yet. See [keep]. */
    var unsaved by mutableStateOf(false)
        private set

    /** Where this run begins: with what was saved last time, or with a new demo on the first start. */
    private val start = load() ?: Saved(demo = Demo.bank(clock), selected = Demo.Principal.name)
    // Two separate banks. Only one is shown at a time, and nothing the person does in one can reach the other.
    private var demo by mutableStateOf(start.demo)
    private var own by mutableStateOf(start.own)

    /** False while the invented demo customer is shown, true for the person's own figures. */
    var showsOwn by mutableStateOf(start.showsOwn)
        private set
    /** True once the person has opened their own figures at least once. */
    val hasOwn get() = own != null
    /** The person's own bank, whichever is shown, or null before they opened it. */
    val ownBank: Bank? get() = own
    /** How often a bank was started afresh in this run. */
    var beginnings by mutableIntStateOf(0)
        private set
    /** The bank that is shown: the person's own if they chose it, otherwise the demo. */
    val bank: Bank get() = own.takeIf { showsOwn } ?: demo
    /** The day the shown bank has reached. It follows the clock through [turnTo]. */
    val today: LocalDate get() = bank.asOf

    /** The account that the header, the sky and every tab are about. */
    var selected by mutableStateOf(bank.accounts.find { it.name == start.selected } ?: bank.accounts.first())
        private set
    /** What the person planned on the selected account itself. */
    val holding: Holding get() = bank.holding(selected)

    /** What the account will go through: the plan, and the standing transfers to and from it. */
    val expected: Holding get() = bank.expected(selected)
    /** What the selected account holds. It is added up from the ledger each time and never stored. */
    val balance: Cents get() = bank.balance(selected)
    /** What it probably holds by now, after the usual spending since the balance was last confirmed. */
    val likely: Cents get() = bank.likelyBalance(selected)

    /** True for the person's own bank while it knows nothing yet. */
    val needsFigures: Boolean get() = showsOwn && bank.isEmpty
    /** Whether it is time to ask for the balance again. An invented customer has no bank to look at. */
    val asksForBalance: Boolean get() = showsOwn && (holding.checkedOn?.let { it.daysUntil(today) >= CHECK_AFTER_DAYS } ?: bank.ledger.entries.isNotEmpty())

    /**
     * One point to return to. A bank never changes once it exists, so remembering an old one is enough for
     * undo.
     */
    private data class Step(val bank: Bank, val selected: Account)
    /** The banks before each change, the latest last. It lasts for this run of the app and is not saved. */
    private var history by mutableStateOf(emptyList<Step>())
    /** Whether there is a change to take back. */
    val canUndo get() = history.isNotEmpty()

    // The decision being tried. None of this is saved: it is a thought, not a fact.
    /**
     * The amount that is being tried. The demo opens with a payment already set, so that the first look at
     * Simulate shows something.
     */
    var amount by mutableStateOf(if (showsOwn) Cents.Zero else 890.euros)
        private set
    /** The day it would be paid on, counted from today. */
    var day by mutableIntStateOf(0)
        private set
    /** In how many monthly parts the payment is tried. More than one always starts today. */
    var parts by mutableIntStateOf(1)
        private set
    /** What the payment is for. It becomes the name in the ledger. */
    var label by mutableStateOf(if (showsOwn) "" else "Camera lens")
        private set
    /** The change of life that is being tried, or [WhatIf.None]. */
    var whatIf by mutableStateOf(WhatIf.None)
        private set

    /** True after a first press on a risky payment, until the person confirms it or changes anything. */
    var asksToConfirm by mutableStateOf(false)
        private set

    // Two steps, because a payment changes the balance but not the walks, and simulating is the larger part.
    /** The simulated futures of the real plan, as changes from today's balance. */
    private val realWalks by derivedStateOf { simulate(expected) }
    /** The same futures with the balance and the scheduled payments put in. */
    private val realOutlook by derivedStateOf { Outlook(realWalks, likely, holding.scheduled) }

    /** The futures as the plan stands, without any what-if. */
    val outlookNow: Outlook get() = realOutlook

    /** The futures under the what-if. Without one they are the real futures, and nothing is simulated twice. */
    private val walks by derivedStateOf { if (whatIf.isOn) simulate(whatIf.applyTo(expected)) else realWalks }

    /** The plan seen through the what-if, before the payment that is being tried. */
    val outlookThen: Outlook by derivedStateOf { if (whatIf.isOn) Outlook(walks, likely, holding.scheduled) else realOutlook }

    /** The payment that is being tried, as one part or as several. */
    val trial: List<Part> by derivedStateOf {
        if (amount == Cents.Zero) emptyList() else if (parts == 1) listOf(Part(day, amount)) else split(parts)
    }

    /** The part of the trial that is paid on the chosen day. The later parts are already in [outlook]. */
    val firstPart: Cents get() = trial.firstOrNull()?.amount ?: Cents.Zero

    /** The futures on the screen: [outlookThen], with every part of the payment but the first already promised. */
    val outlook by derivedStateOf {
        if (trial.size < 2) outlookThen
        else Outlook(walks, likely, holding.scheduled + trial.drop(1).map { Scheduled(outlookThen.date(it.day), "Part", it.amount) })
    }
    /**
     * "Free capital": the largest payment today that keeps the risk within the accepted limit. It follows the
     * what-if and ignores the payment being tried.
     */
    val free by derivedStateOf { outlookThen.freeToSpend() }
    /** The share of futures, 0 to 1, that go below zero if the payment being tried is made. */
    val risk by derivedStateOf { outlook.risk(firstPart, day) }

    /** The risk for each number of parts, so that the choice between them can be seen before it is made. */
    val riskByParts: Map<Int, Double> by derivedStateOf {
        if (amount.value < PARTS.last()) emptyMap() else PARTS.associateWith { outlookThen.risk(split(it)) }
    }

    /** A day that makes this payment fine, when the chosen one does not. */
    val betterDay by derivedStateOf {
        if (amount == Cents.Zero || parts > 1 || risk <= Outlook.ACCEPTED_RISK) null else outlook.firstGoodDay(amount)
    }

    /** The amount being tried, divided into this many monthly parts. */
    private fun split(parts: Int) = instalments(amount, parts, today)
    /**
     * Whether the button works. A payment today needs the money today. A later one only needs an amount, since
     * the money may still come in.
     */
    val canCommit by derivedStateOf { if (day == 0) bank.canPay(selected, firstPart) else amount > Cents.Zero }

    /** The fullest other account that can spare [TopUp] without running into danger itself. */
    val helper: Account? by derivedStateOf {
        bank.accounts.filter { it != selected && bank.balance(it) >= TopUp }.sortedByDescending(bank::balance)
            .firstOrNull { other -> Outlook(simulate(bank.expected(other)), bank.likelyBalance(other), bank.holding(other).scheduled).freeToSpend() >= TopUp }
    }

    // What the statements taught. Both are worked out only while a screen shows them.
    val habits: Habits? by derivedStateOf { bank.learn(selected) }
    // How the app would have done in the past, week by week.
    val checks: List<Check> by derivedStateOf { Check.all(selected, bank.ledger) }

    /** True when the statements know something that the plan does not say yet. */
    val canLearn: Boolean by derivedStateOf { habits?.let { it.applyTo(holding) != holding } == true }

    /** The danger of the selected account as its plan stands, or null when there is none. */
    val danger: Danger? by derivedStateOf { Danger.of(bank, selected) }

    /** What the plan withstands as it stands. Neither the payment being tried nor the what-if is part of it. */
    val shocks: Shocks by derivedStateOf { Shocks.of(expected, likely, realOutlook) }

    /** The next day on which money comes in, counted from today. Null when none is planned. */
    val nextIncome: Int? by derivedStateOf {
        (1..NEXT_INCOME_WITHIN).firstOrNull { day -> expected.recurring.any { it.amount > Cents.Zero && it.fallsOn(realOutlook.date(day)) } }
    }

    /** A statement that was read and is waiting for the person to look at it. Nothing is booked yet. */
    var reading by mutableStateOf<Reading?>(null)
        private set

    /** Why the last file could not be used, or what became of the last export. */
    var fileNews by mutableStateOf<String?>(null)
        private set

    init { turnTo(clock) }

    /** Shows another account. What was being tried belonged to the old one, so it is dropped. */
    fun select(account: Account) {
        if (account == selected || account !in bank.accounts) return
        selected = account
        forgetTrial()
        save()
    }

    /** Tries another amount. An amount too small to give every part a cent goes back to a single payment. */
    fun tryAmount(value: Cents, name: String = label) {
        amount = value
        label = name
        if (value.value < parts) parts = 1
        asksToConfirm = false
    }
    /**
     * Tries another day, never later than the last one that can be judged fairly. Parts always start today, so
     * choosing a day means paying at once.
     */
    fun tryDay(value: Int) { day = value.coerceIn(0, outlook.lastDay); parts = 1; asksToConfirm = false }
    /** Tries the payment in this many monthly parts, the first of them today. One part means all of it today. */
    fun tryParts(value: Int) { parts = value; day = 0; asksToConfirm = false }
    /** Tries another income, other bills or other spending. The real plan stays as it is. */
    fun tryWhatIf(value: WhatIf) { whatIf = value; asksToConfirm = false }
    /** Changes what the payment is called. */
    fun name(value: String) { label = value }
    /** Takes back the first press on a risky payment. */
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
        val name = label.trim().ifEmpty { say("Payment") }
        val all = trial
        change(all.foldIndexed(bank) { index, bank, part ->
            val called = if (all.size == 1) name else "$name, part ${index + 1} of ${all.size}"
            if (part.day == 0) bank.pay(selected, called, Bank.Merchant, part.amount)
            else bank.schedule(selected, Scheduled(outlook.date(part.day), called, part.amount))
        })
        tryAmount(Cents.Zero, "")
        parts = 1
    }

    /** Drops a payment that was scheduled for later. */
    fun cancel(payment: Scheduled) = change(bank.cancel(selected, payment))

    /** Moves [TopUp] from the account named by [helper]. Does nothing when no account can spare it. */
    fun topUp() { helper?.let { move(it, selected, TopUp) } }

    /** Whether [from] holds enough to move [amount] to [to]. */
    fun canMove(from: Account, to: Account, amount: Cents) = from != to && bank.canPay(from, amount)
    /**
     * Moves money between two own accounts, today. An impossible move is ignored, because its button is already
     * disabled.
     */
    fun move(from: Account, to: Account, amount: Cents) { if (canMove(from, to, amount)) change(bank.transfer(from, to, amount)) }

    /**
     * Makes the balance equal to what the person sees at their real bank. The difference is booked openly as a
     * correction.
     */
    fun setBalance(target: Cents) = change(bank.setBalance(selected, target))

    /** Sets up the selected account from the few figures of the first screen. It undoes as one step. */
    fun begin(holds: Cents, income: Cents, payday: Int, bills: Cents, daily: Cents) {
        val items = listOfNotNull(
            if (income > Cents.Zero) Recurring(payday, say("Income"), income) else null,
            // Most bills are collected at the start of the month, and assuming so is the careful choice.
            if (bills > Cents.Zero) Recurring(1, say("Rent and bills"), -bills) else null,
        )
        change(bank.setBalance(selected, holds).plan(selected) { it.copy(recurring = items, spending = Spending(daily, surprises = true)) })
    }

    /** Opens an account and shows it, since the next thing a person wants is to fill it in. */
    fun open(name: String, opening: Cents) {
        if (!bank.canOpen(name)) return
        change(bank.open(name, opening))
        selected = bank.accounts.last()
        forgetTrial()
        save()
    }

    /** Changes the daily spending. A whole drag of the slider counts as one step for undo. */
    fun setSpending(spending: Spending) = change(bank.plan(selected) { it.copy(spending = spending) }, together = true)

    /** Puts [item] in the place of [old], or adds it when there is no old one. */
    fun putRecurring(old: Recurring?, item: Recurring) = change(bank.plan(selected) { holding ->
        val at = holding.recurring.indexOf(old)
        holding.copy(
            recurring = if (at < 0) holding.recurring + item
            else holding.recurring.toMutableList().apply { set(at, item) },
        )
    })

    /** Removes an income or a bill that comes regularly. */
    fun removeRecurring(item: Recurring) = change(bank.plan(selected) { it.copy(recurring = it.recurring - item) })

    /** Adds an amount to reach by a certain day. */
    fun addGoal(goal: Goal) = change(bank.plan(selected) { it.copy(goals = it.goals + goal) })
    /** Removes a goal. The money stays where it is, because a goal is only a plan. */
    fun removeGoal(goal: Goal) = change(bank.plan(selected) { it.copy(goals = it.goals - goal) })

    /** The loans of the selected account, as they stand today. */
    val debts: List<Debt> get() = holding.recurring.mapNotNull { Debt.of(it, today) }

    /** Writes down something the person would like to buy. */
    fun addWish(wish: Wish) = change(bank.plan(selected) { it.copy(wishes = it.wishes + wish) })
    /** Takes a wish off the list, bought or not. */
    fun removeWish(wish: Wish) = change(bank.plan(selected) { it.copy(wishes = it.wishes - wish) })

    /** Sets the most to spend on [category] in a month, or takes the limit away. */
    fun setLimit(category: Category, limit: Cents?) =
        change(bank.plan(selected) { it.copy(limits = if (limit == null) it.limits - category else it.limits + (category to limit)) })

    /** How a goal of the selected account stands, or null once its day has come. */
    fun reach(goal: Goal): Reach? = if (goal.by <= today) null else Reach.of(goal, expected, likely, today)

    /** Moves [amount] towards [goal] every month, from [giver] to the selected account. */
    fun saveFor(goal: Goal, giver: Account, amount: Cents) {
        // The day after the giver's own income is the day on which putting some aside hurts least.
        val payday = bank.expected(giver).recurring.filter { it.amount > Cents.Zero && it.every == 1 }.maxByOrNull { it.amount }?.dayOfMonth
        repeat(Standing((payday ?: today.day) % 28 + 1, say("For {0}", goal.label), giver, selected, amount))
    }

    /** Starts moving money every month. */
    fun repeat(transfer: Standing) = change(bank.repeat(transfer))
    /** Stops a monthly transfer. What it moved so far stays moved. */
    fun stop(transfer: Standing) = change(bank.stop(transfer))

    /** Does what a warning proposed. Like any change it can be undone. */
    fun apply(remedy: Remedy) = when (remedy) {
        is Remedy.Move -> move(remedy.from, selected, remedy.amount)
        is Remedy.SpendLess -> change(bank.plan(selected) { it.copy(spending = it.spending.copy(daily = remedy.daily)) })
        is Remedy.Shift -> putRecurring(remedy.item, remedy.item.onDay(remedy.dayOfMonth))
    }

    /** Reads a bank statement and shows what is in it. Nothing is booked before [acceptStatement]. */
    fun read(bytes: ByteArray) {
        fileNews = null
        reading = try {
            val statement = Statement.read(bytes)
            val fresh = bank.newLines(selected, statement.lines)
            // The bank's own figure is the best one, but an older file must not undo what was confirmed or read later.
            val latest = maxOf(lastImport(), holding.checkedOn ?: lastImport())
            val suggested = statement.balance?.takeIf { fresh.isNotEmpty() && statement.lines.last().date >= latest }
            Reading(statement, fresh, suggested ?: balance)
        } catch (reason: Statement.Unreadable) {
            fileNews = reason.message?.let { say(it) }
            null
        }
    }

    /** The last day the statements of this account cover, or a day long ago when none was imported. */
    private fun lastImport(): LocalDate = habits?.to ?: LocalDate(1970, 1, 1)

    /** Books the new lines of [reading]. An account without any plan takes over what they teach at once. */
    fun acceptStatement(balanceNow: Cents) {
        val lines = reading?.fresh ?: return
        val next = bank.import(selected, lines, balanceNow)
        val unplanned = holding.recurring.isEmpty() && holding.spending.daily == Cents.Zero
        val learned = if (unplanned) next.learn(selected) else null
        change(if (learned == null) next else next.plan(selected, learned::applyTo))
        reading = null
    }

    /** Forgets a statement that was read but not accepted. */
    fun dropStatement() { reading = null }

    /** Puts what the statements teach in the place of what the plan assumed. */
    fun learn() { habits?.let { change(bank.plan(selected, it::applyTo)) } }

    /**
     * Plans [item], which the statements showed once, for every year. If the plan already uses what was learned,
     * the payment also leaves the daily spending at once, so that it is not counted twice. Everything else in the plan
     * stays, and so does what the person changed about the daily spending.
     */
    fun comesEveryYear(item: Recurring) {
        val planned = holding.copy(recurring = holding.recurring + item)
        val before = habits?.spending?.takeIf { holding.spending.rhythm != null }
        val after = bank.learn(selected, planned)?.spending
        change(bank.plan(selected) {
            if (before == null || after == null) planned
            else planned.copy(spending = after.copy(daily = maxOf(Cents.Zero, holding.spending.daily - before.daily + after.daily)))
        })
    }

    /**
     * Files everything paid to [name] under [category], also in the future. If the plan already uses what was
     * learned, its share of savings follows at once.
     */
    fun file(name: String, category: Category) {
        val filed = holding.copy(categories = holding.categories + (name.familiar() to category))
        val share = habits?.takeIf { holding.spending.rhythm != null }?.let { bank.learn(selected, filed) }?.spending?.aside
        change(bank.plan(selected) { if (share == null) filed else filed.copy(spending = filed.spending.copy(aside = share)) })
    }

    /** The history of the selected account as the text of a CSV file. */
    fun statementAsCsv(): String = bank.ledger.toCsv(selected)
    /** Shows a message about the last file, or removes it when [news] is null. */
    fun tellAboutFile(news: String?) { fileNews = news }

    /** Goes back to the bank before the last change, and to the account that was selected then. */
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
        if (own == null) own = Bank(today, listOf(Holding(Account(FIRST_ACCOUNT, own = true))))
        show(own = true)
    }

    /** Shows the invented customer. */
    fun showDemo() = show(own = false)

    /**
     * Starts the open bank afresh: the demo as it was invented, or the person's own as one empty account. Erasing the
     * own figures also erases the copies that were once set aside because they could not be read.
     */
    fun startOver() {
        val now = today
        if (showsOwn) own = Bank(now, listOf(Holding(Account(FIRST_ACCOUNT, own = true)))) else demo = Demo.bank(now)
        beginnings++
        show(showsOwn)
        if (showsOwn && !isLocked) try {
            for (copy in listOf(Vault.UNREADABLE, Vault.aside(Vault.BANK))) vault.remove(copy)
        } catch (_: Exception) {
            notice = say(CANNOT_SAVE)
        }
    }

    /** All figures as text, for a copy outside of the app. It is not encrypted. */
    fun backup(): String = Saved(demo = demo, own = own, showsOwn = showsOwn, selected = selected.name).toText()

    /**
     * Puts the own figures of a [backup] in the place of those that are here. The demo stays as it is. Throws
     * [IllegalArgumentException] for a text that is no backup or has no own figures in it, and then nothing changes.
     */
    fun restore(text: String) {
        val found = requireNotNull(Saved.fromText(text).own) { "This backup holds no own figures" }
        val now = today
        own = if (found.asOf > now) found else found.settle(now)
        beginnings++
        show(own = true)
    }

    /**
     * Deletes the person's own figures for good, with every copy of them, and shows the demo. For somebody who forgot
     * the key. False when the device refused, and then they may still be there.
     */
    fun eraseOwn(): Boolean {
        try {
            for (copy in listOf(Vault.BANK, Vault.UNREADABLE, Vault.aside(Vault.BANK))) vault.remove(copy)
        } catch (_: Exception) {
            return false
        }
        own = null
        isLocked = false
        notice = null
        beginnings++
        show(own = false)
        return true
    }

    /** Moves both banks to the day on the clock and books what fell due since they were last open. */
    fun turnTo(clock: LocalDate) {
        val before = demo to own
        demo = demo.settle(clock)
        own = own?.settle(clock)
        if (before != demo to own) { asksToConfirm = false; save() }
    }

    /** Switches between the two banks. Undo starts afresh, since a step back must not land in the other bank. */
    private fun show(own: Boolean) {
        showsOwn = own
        selected = bank.accounts.first()
        history = emptyList()
        lastSpendingChange = null
        forgetTrial()
        save()
    }

    /** Drops everything that is being tried: payment, what-if, and a statement that was read but not booked. */
    private fun forgetTrial() {
        tryAmount(Cents.Zero, "")
        day = 0
        parts = 1
        whatIf = WhatIf.None
        reading = null
        fileNews = null
    }

    /**
     * The account whose spending slider moved last, for as long as nothing else has happened since. See
     * [change].
     */
    private var lastSpendingChange: Account? = null

    /** Applies a change and remembers the bank before it. Changes made [together], as by one slider, undo as one. */
    private fun change(next: Bank, together: Boolean = false) {
        if (next == bank) return
        if (!together || lastSpendingChange != selected) history = history + Step(bank, selected)
        lastSpendingChange = selected.takeIf { together }
        replace(next)
        asksToConfirm = false
        // A slider changes the bank many times a second. Writing the whole history each time would hold it up.
        if (together) unsaved = true else save()
    }

    /** Writes down what a slider changed. The app calls this once the slider rests, and when it leaves the screen. */
    fun keep() { if (unsaved) save() }

    /** Puts [next] in the place of whichever bank is shown. */
    private fun replace(next: Bank) { if (showsOwn) own = next else demo = next }

    /** Simulates a plan from today, with the luck that every simulation shares. */
    private fun simulate(holding: Holding) = Walks.simulate(today, holding.recurring, holding.spending)

    /** What was saved last time. Text that cannot be read is set aside and never thrown away. */
    private fun load(): Saved? {
        val text = try {
            vault.read(Vault.BANK) ?: return null
        } catch (reason: Exception) {
            // Whatever the reason, the figures may still be there, so nothing may be written over them.
            isLocked = true
            notice = say(if (reason is CannotUnseal) CANNOT_UNSEAL else CANNOT_SAVE)
            return null
        }
        return try {
            Saved.fromText(text)
        } catch (_: IllegalArgumentException) {
            notice = say("The saved figures could not be read. They were set aside, and the demo starts fresh.")
            try { vault.write(Vault.UNREADABLE, text) } catch (_: Exception) { isLocked = true; notice = say(CANNOT_UNSEAL) }
            null
        }
    }

    /** Gives up on figures that cannot be decrypted. They are kept aside, and saving works again from here on. */
    fun startAfresh() {
        try {
            vault.setAside(Vault.BANK)
            isLocked = false
            notice = null
            save()
        } catch (_: Exception) {
            notice = say(CANNOT_SAVE)
        }
    }

    /** Saves both banks. If the device refuses, the app goes on working and says that nothing is being kept. */
    private fun save() {
        unsaved = false
        // The saved figures are still there, only out of reach. The demo must not take their place.
        if (isLocked) return
        try {
            vault.write(Vault.BANK, Saved(demo = demo, own = own, showsOwn = showsOwn, selected = selected.name).toText())
            if (notice == say(CANNOT_SAVE)) notice = null
        } catch (_: Exception) {
            notice = say(CANNOT_SAVE)
        }
    }

    /** A statement between being read and being booked. [suggested] is the balance to confirm. */
    data class Reading(val statement: Statement, val fresh: List<StatementLine>, val suggested: Cents)

    companion object {
        /** The name of the first account in a person's own bank. */
        private const val FIRST_ACCOUNT = "Principal"
        /** In how many monthly parts a payment can be split. */
        val PARTS = 1..4
        /**
         * How far ahead the next income is looked for. More than a month, so that a monthly income is always
         * found.
         */
        private const val NEXT_INCOME_WITHIN = 35

        /** After a week the usual spending has moved a balance far enough to look again. */
        const val CHECK_AFTER_DAYS = 7

        /** The amount that one press moves over from another account. */
        val TopUp = 500.euros
        /** What the person reads when the key to their figures is missing. */
        const val CANNOT_UNSEAL = "Your saved figures are encrypted, and this device did not give the key to open them. They are still there and nothing " +
            "replaces them. Close the app and open it again. What you do now is not saved."
        /** What the person reads when the device refuses to save. */
        const val CANNOT_SAVE = "This device does not let the app save. Your changes last until you close it."
    }
}
