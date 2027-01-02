/*
 * The bank as a whole: its accounts, what is planned on them, and every operation that is allowed on money.
 */
package com.cucer.bank.engine

import kotlin.math.abs
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable

/** A one-off payment that has been promised but not made yet. */
@Serializable
data class Scheduled(val date: LocalDate, val label: String, val amount: Cents) {
    init {
        require(amount > Cents.Zero) { "Cannot schedule $amount" }
    }
}

/** Money that moves between two of the customer's own accounts every month, on its own. */
@Serializable
data class Standing(val dayOfMonth: Int, val label: String, val from: Account, val to: Account, val amount: Cents) {
    init {
        require(dayOfMonth in 1..31) { "No month has a day $dayOfMonth" }
        require(amount > Cents.Zero) { "A standing transfer moves a positive amount, got $amount" }
        require(from != to) { "A standing transfer needs two accounts" }
    }

    /** The transfer as [account] feels it: a bill for one side and an income for the other, or nothing. */
    fun seenFrom(account: Account): Recurring? = when (account) {
        from -> Recurring(dayOfMonth, label, -amount)
        to -> Recurring(dayOfMonth, label, amount)
        else -> null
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
    val goals: List<Goal> = emptyList(),
    /** What the person said a payee is for, by its [familiar] name. It wins over the guess of the app. */
    val categories: Map<String, Category> = emptyMap(),
    /** What the person would like to buy. */
    val wishes: List<Wish> = emptyList(),
    /** The most the person wants to spend on a category in one month. */
    val limits: Map<Category, Cents> = emptyMap(),
    /** The day on which the person last confirmed the balance, or null when they never did. */
    val checkedOn: LocalDate? = null,
) {
    init {
        require(account.own) { "${account.name} does not belong to the customer" }
    }

    /** An average month, weighed: what comes in against what goes out. */
    val month: MonthlyBalance get() = MonthlyBalance(
        income = perMonth { it.amount > Cents.Zero },
        bills = -perMonth { it.amount < Cents.Zero && category(it.label) != Category.Savings },
        spending = spending.perMonth - spending.asidePerMonth,
        saved = spending.asidePerMonth - perMonth { it.amount < Cents.Zero && category(it.label) == Category.Savings },
    )

    /** What payments to [name] are for: what the person said, or else what the name suggests. */
    fun category(name: String): Category = categories[name.familiar()] ?: Category.of(name)

    /** What the chosen regular items come to in an average month. A yearly bill counts with a twelfth. */
    private fun perMonth(chosen: (Recurring) -> Boolean) = Cents(recurring.filter(chosen).sumOf { it.amount.value * 12 / it.every } / 12)
}

/**
 * Income on one side of the scale, bills and daily spending on the other. All amounts are positive.
 *
 * What is put aside every month is [saved]. It is on neither side: it leaves the account, but nobody spent it.
 */
data class MonthlyBalance(val income: Cents, val bills: Cents, val spending: Cents, val saved: Cents = Cents.Zero) {
    /** Everything that goes out in an average month. */
    val out: Cents get() = bills + spending
    /** What stays at the end of an average month, the part that is put aside included. Negative when more goes out than comes in. */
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
    val standing: List<Standing> = emptyList(),
) {
    init {
        require(holdings.isNotEmpty()) { "A bank has at least one account" }
        require(holdings.distinctBy { it.account.name.lowercase() }.size == holdings.size) { "Two accounts share a name" }
        require(standing.all { it.from in accounts && it.to in accounts }) { "A standing transfer leaves the bank" }
    }

    /** The customer's own accounts, in the order they were opened. */
    val accounts: List<Account> get() = holdings.map { it.account }

    /** True while nobody has told the bank anything: no money moved, and none is planned. */
    val isEmpty: Boolean get() = ledger.entries.isEmpty() && holdings.all { it.recurring.isEmpty() && it.spending.daily == Cents.Zero }

    /** The plan of one account, without its standing transfers. See [expected]. */
    fun holding(account: Account): Holding = holdings.first { it.account == account }

    /**
     * The holding with its standing transfers among the regular items. This is what the account will really
     * go through, so every simulation starts from here; [holding] is only what was planned on the account itself.
     */
    fun expected(account: Account): Holding = holding(account).let { holding ->
        val early = bookedEarly(account)
        holding.copy(
            recurring = movesOf(account).mapIndexed { index, item -> early[index]?.let { item.copy(notBefore = it.due.plus(1, DateTimeUnit.DAY)) } ?: item }.filterNot { it.isOver(asOf) },
            // Money that moves to another own account is put aside, whatever the transfer is called.
            categories = holding.categories + standing.filter { it.from == account }.associate { it.label.familiar() to Category.Savings },
        )
    }

    /** Everything that moves regularly on [account]: its own items first, then its standing transfers. */
    private fun movesOf(account: Account): List<Recurring> = holding(account).recurring + standing.mapNotNull { it.seenFrom(account) }

    /** A turn of a regular item that falls on [due] and that the bank already booked as [line]. */
    private class Early(val due: LocalDate, val line: Entry)

    /**
     * Which of the [movesOf] an account the bank booked some days ahead, by their place in that list. A salary for the
     * 30th often comes on the Friday before. Without this it would come a second time on the 30th.
     *
     * The name decides. A name that the person made up never appears in a statement, so there the amount must do: about
     * the same for an income, and exactly the same for a bill, because many purchases cost about as much as some bill.
     */
    private fun bookedEarly(account: Account): Map<Int, Early> {
        val items = movesOf(account)
        val due = items.map { item -> (1..PROOF_DAYS).map { asOf.plus(it, DateTimeUnit.DAY) }.firstOrNull(item::fallsOn) }
        if (due.all { it == null }) return emptyMap()
        val imported = ledger.entries.filter { it.origin == Origin.Imported && it.changeOf(account) != Cents.Zero }
        val lines = imported.filter { it.date.daysUntil(asOf) in 0 until PROOF_DAYS }.toMutableList()
        if (lines.isEmpty()) return emptyMap()
        val own = holding(account).recurring.size
        val names = imported.mapTo(HashSet()) { it.otherSide(account).name.familiar() }
        fun Entry.name() = otherSide(account).name.familiar()
        /** How many days lie between [line] and the nearest day on which [item] falls, or null when none is near. */
        fun distance(item: Recurring, line: Entry) = (0..PROOF_DAYS).firstOrNull {
            item.fallsOn(line.date.plus(it, DateTimeUnit.DAY)) || item.fallsOn(line.date.minus(it, DateTimeUnit.DAY))
        }
        fun fits(index: Int, line: Entry, tolerance: Boolean): Boolean {
            val planned = items[index].amount.value
            val change = line.changeOf(account).value
            return (planned > 0) == (change > 0) && line.date.daysUntil(due[index]!!) <= PROOF_DAYS &&
                abs(planned - change) <= if (tolerance && index < own) abs(planned) / 10 else 0
        }
        val found = mutableMapOf<Int, Early>()
        fun take(index: Int, line: Entry?) { if (line != null) { found[index] = Early(due[index]!!, line); lines -= line } }
        val open = items.indices.filter { due[it] != null }
        for (index in open) take(index, lines.lastOrNull { it.name() == items[index].label.familiar() && fits(index, it, tolerance = true) })
        for (index in open) if (index !in found && items[index].label.familiar() !in names) {
            take(index, lines.lastOrNull { line ->
                fits(index, line, tolerance = items[index].amount > Cents.Zero) && items.indices.none { other ->
                    // The line belongs to another item that has its name, or that costs the same and is due nearer to it.
                    other != index && (line.name() == items[other].label.familiar() || items[other].amount == line.changeOf(account) &&
                        (distance(items[other], line) ?: Int.MAX_VALUE) < line.date.daysUntil(due[index]!!))
                }
            })
        }
        return found
    }

    /** What the statements teach about [account], with the plan of [holding] taken as known. Null when none was imported. */
    fun learn(account: Account, holding: Holding = holding(account)): Habits? = Habits.learn(
        account, ledger, known = holding.recurring, transfers = standing.mapNotNull { it.seenFrom(account) }, category = holding::category,
    )

    /** What [account] holds, added up from the ledger. */
    fun balance(account: Account): Cents = ledger.balance(account)

    /**
     * What [account] probably holds by now. Nobody tells the app about daily spending, so the balance in the ledger
     * is too high by the usual spending of every day since it was last confirmed. Every forecast starts from here.
     */
    fun likelyBalance(account: Account): Cents {
        val holding = holding(account)
        val days = holding.checkedOn?.daysUntil(asOf)?.coerceAtLeast(0) ?: 0
        return balance(account) - Cents(holding.spending.daily.value * days)
    }

    /**
     * What was spent from [account] in the month of [day], up to and including that day, by category. It counts what the
     * statements show, what was paid in the app and the bills that fell due. Corrections and own transfers are no spending.
     */
    fun spentInMonth(account: Account, day: LocalDate): Map<Category, Cents> {
        val holding = holding(account)
        return ledger.entries
            .filter { it.from == account && !it.to.own && it.to != World && it.date <= day && it.date.year == day.year && it.date.month == day.month }
            .groupBy { holding.category(if (it.to == Merchant) it.label else it.to.name) }.mapValues { (_, entries) -> entries.map(Entry::amount).sum() }
    }

    /** Only money that is there can be paid. An own account is never overdrawn by a payment made in the app. */
    fun canPay(from: Account, amount: Cents) = amount > Cents.Zero && amount <= balance(from)

    /** Pays [amount] today. The money leaves one side and arrives on the other in a single entry. */
    fun pay(from: Account, label: String, to: Account, amount: Cents): Bank {
        require(from in accounts) { "${from.name} is not an account of this bank" }
        require(canPay(from, amount)) { "Cannot pay $amount from ${balance(from)}" }
        return copy(ledger = ledger + Entry(asOf, label, from, to, amount))
    }

    /** Moves [amount] today between two of the customer's own accounts. */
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
        return correct(account, target - balance(account), label, asOf).plan(account) { it.copy(checkedOn = asOf) }
    }

    /**
     * Books [gap] as money from or to the outside world. A gap of zero changes nothing, because an entry must
     * move money.
     */
    private fun correct(account: Account, gap: Cents, label: String, date: LocalDate): Bank = when {
        gap > Cents.Zero -> copy(ledger = ledger + Entry(date, label, World, account, gap))
        gap < Cents.Zero -> copy(ledger = ledger + Entry(date, label, account, World, -gap))
        else -> this
    }

    /**
     * The [lines] that are not in the ledger yet. Statements overlap, and the same payment must not count twice.
     *
     * A line that shows a transfer to or from another own account is not new either. The transfer stands in the ledger
     * with both of its sides, which is more than the line knows.
     */
    fun newLines(account: Account, lines: List<StatementLine>): List<StatementLine> {
        val known = ledger.entries.filter { it.origin == Origin.Imported }
            .map { StatementLine(it.date, it.label, it.changeOf(account)) }.groupingBy { it }.eachCount().toMutableMap()
        val transfers = ledger.entries.filterTo(mutableListOf()) { it.origin != Origin.Imported && it.changeOf(account) != Cents.Zero && it.otherSide(account).own }
        // Counted and not just looked up: two equal coffees on one day are two payments.
        return lines.filter { it.date <= asOf }.sortedBy { it.date }.filter { line ->
            val left = known[line] ?: 0
            if (left > 0) known[line] = left - 1
            left == 0
        }.filter { line ->
            val transfer = transfers.filter { it.changeOf(account) == line.amount && abs(it.date.daysUntil(line.date)) <= PROOF_DAYS }
                .minByOrNull { abs(it.date.daysUntil(line.date)) }
            transfer == null || !transfers.remove(transfer)
        }
    }

    /**
     * Adds the [lines] of a bank statement that are new, and makes the balance equal to [balanceNow].
     *
     * The statement is the better witness. An entry that the app assumed, or that the person typed ahead of
     * the bank, is replaced by the line that proves it; anything else would count one payment twice.
     *
     * Money from before the statement is unknown, so whatever is missing to [balanceNow] is booked openly on
     * the day before the first new line. It also takes the place of corrections made since that day: they
     * stood for the very payments that are now known. Every day in between then shows its real balance.
     */
    fun import(account: Account, lines: List<StatementLine>, balanceNow: Cents): Bank {
        require(account in accounts) { "${account.name} is not an account of this bank" }
        val fresh = newLines(account, lines)
        if (fresh.isEmpty()) return setBalance(account, balanceNow, MATCHED)
        val start = fresh.first().date
        val kept = ledger.entries.filterNot { it.date >= start && it.changeOf(account) != Cents.Zero && it.otherSide(account) == World }.toMutableList()
        for (line in fresh) {
            kept.filter { it.isProvedBy(line, account) }.minByOrNull { abs(it.date.daysUntil(line.date)) }?.let(kept::remove)
        }
        for (line in fresh) {
            val outside = Account(line.label)
            kept += if (line.amount > Cents.Zero) Entry(line.date, line.label, outside, account, line.amount, Origin.Imported)
            else Entry(line.date, line.label, account, outside, -line.amount, Origin.Imported)
        }
        val booked = copy(ledger = Ledger(kept))
        return booked.correct(account, balanceNow - booked.balance(account), MATCHED, start.minus(1, DateTimeUnit.DAY))
            .plan(account) { it.copy(checkedOn = asOf) }
    }

    /**
     * Whether [line] of a statement is the same payment as this entry, which was so far only planned or typed.
     * Direction, day and amount must fit. The names may differ, since a bank rarely calls a payment what the
     * person calls it.
     */
    private fun Entry.isProvedBy(line: StatementLine, account: Account): Boolean {
        val outside = otherSide(account)
        val change = changeOf(account)
        if (origin == Origin.Imported || change == Cents.Zero || outside == World || outside.own) return false
        if ((change > Cents.Zero) != (line.amount > Cents.Zero) || abs(date.daysUntil(line.date)) > PROOF_DAYS) return false
        // A bill may differ a little from the plan. What the person typed is exact.
        val tolerance = if (origin == Origin.Expected) abs(change.value) / 10 else 0
        return abs(change.value - line.amount.value) <= tolerance
    }

    /** A new account needs a name that no other account has. Capital letters make no difference. */
    fun canOpen(name: String) = name.isNotBlank() && accounts.none { it.name.equals(name.trim(), ignoreCase = true) }

    /** Opens an account. One that starts empty has no entry yet, because an entry must move money. */
    fun open(name: String, opening: Cents = Cents.Zero): Bank {
        require(canOpen(name)) { "Cannot open an account named “$name”" }
        val account = Account(name.trim(), own = true)
        return copy(holdings = holdings + Holding(account)).setBalance(account, opening, "Opening balance")
    }

    /** Changes the plan of one account: its regular items, its spending or its scheduled payments. */
    fun plan(account: Account, change: (Holding) -> Holding): Bank {
        require(account in accounts) { "${account.name} is not an account of this bank" }
        return copy(holdings = holdings.map { if (it.account == account) change(it) else it })
    }

    /** Promises a payment for a later day. The ledger stays as it is until [settle] reaches that day. */
    fun schedule(from: Account, payment: Scheduled): Bank {
        require(payment.date > asOf) { "A payment for ${payment.date} cannot be scheduled on $asOf" }
        return plan(from) { it.copy(scheduled = (it.scheduled + payment).sortedBy(Scheduled::date)) }
    }

    /** Starts moving money every month. From the next time its day comes round, [settle] books it. */
    fun repeat(transfer: Standing): Bank = copy(standing = standing + transfer)

    /** Ends a monthly transfer. What it has already moved stays moved. */
    fun stop(transfer: Standing): Bank = copy(standing = standing - transfer)

    /** Drops one scheduled payment. Only one, even when the same payment was scheduled twice. */
    fun cancel(from: Account, payment: Scheduled): Bank = plan(from) { it.copy(scheduled = it.scheduled - payment) }

    /**
     * Brings the bank up to [today]: every regular item and scheduled payment that has fallen due since
     * [asOf] becomes a ledger entry, dated on its own day.
     *
     * A due payment is booked even when the money is missing, and the balance then goes below zero. Hiding
     * it would hide the very thing this app exists to show. Daily spending is not booked, since nobody told
     * the bank about it; the customer sets the balance instead. A clock that runs backwards changes nothing.
     *
     * What a statement already showed some days early is not booked again. A standing transfer still is, because only
     * it reaches the other account, and it takes the place of the line that showed it.
     */
    fun settle(today: LocalDate): Bank {
        if (today <= asOf) return this
        val due = mutableListOf<Entry>()
        val plans = holdings.map { holding ->
            val early = bookedEarly(holding.account)
            holding.recurring.mapIndexed { index, item -> early[index]?.let { item.copy(notBefore = it.due.plus(1, DateTimeUnit.DAY)) } ?: item }
        }
        val shown = holdings.flatMap { holding ->
            bookedEarly(holding.account).filter { (index, early) -> index >= holding.recurring.size && early.due <= today }.values.map { it.line }
        }
        var date = asOf
        while (date < today) {
            date = date.plus(1, DateTimeUnit.DAY)
            for (transfer in standing) if (Recurring(transfer.dayOfMonth, transfer.label, transfer.amount).fallsOn(date)) {
                due += Entry(date, transfer.label, transfer.from, transfer.to, transfer.amount, Origin.Expected)
            }
            for ((holding, plan) in holdings.zip(plans)) {
                for (item in plan) if (item.fallsOn(date)) {
                    val outside = Account(item.label)
                    due += if (item.amount > Cents.Zero) Entry(date, item.label, outside, holding.account, item.amount, Origin.Expected)
                    else Entry(date, item.label, holding.account, outside, -item.amount, Origin.Expected)
                }
                for (payment in holding.scheduled) if (payment.date == date) {
                    due += Entry(date, payment.label, holding.account, Merchant, payment.amount, Origin.Expected)
                }
            }
        }
        return copy(
            asOf = today,
            holdings = holdings.map { holding -> holding.copy(scheduled = holding.scheduled.filter { it.date > today }, recurring = holding.recurring.filterNot { it.isOver(today) }) },
            ledger = Ledger(shown.fold(ledger.entries) { entries, line -> entries - line } + due),
        )
    }

    companion object {
        /** Where money comes from when it enters the bank for the first time. */
        val World = Account("World")

        /** The other side of a payment when the customer did not name one. */
        val Merchant = Account("Merchant")

        /** The name of a correction that makes the balance agree with the bank's own figure. */
        private const val MATCHED = "Matched to your bank"

        /** Banks book a payment some days after it was made, and a bill can slip over a weekend. */
        internal const val PROOF_DAYS = 5
    }
}
