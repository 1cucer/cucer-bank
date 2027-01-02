/*
 * The Activity tab: what is planned for the selected account, and what has already happened on it.
 */
package com.cucer.bank

import com.cucer.bank.engine.Bank
import com.cucer.bank.engine.Entry
import com.cucer.bank.engine.Origin
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Scheduled
import kotlinx.datetime.LocalDate

/**
 * How far ahead regular items are listed. A little over a month, so that every monthly item shows up at least
 * once.
 */
private const val COMING_UP_DAYS = 35
/** How many entries are shown before the person asks for all of them. */
private const val RECENT = 8

/** What will happen to the selected account: a month of regular items, the next of each rarer one, and every payment that was scheduled. */
@Composable
fun ComingUp(state: BankState) {
    data class Item(val date: LocalDate, val label: String, val amount: Cents, val rhythm: String, val promise: Scheduled? = null)
    val outlook = state.outlookNow
    val monthly = (1..COMING_UP_DAYS).flatMap { day ->
        val date = outlook.date(day)
        state.expected.recurring.filter { it.fallsOn(date) }.map { Item(date, it.label, it.amount, rhythm(it.every).replaceFirstChar(Char::lowercase)) }
    }
    // A yearly bill is listed even when it is still far off, so that it does not come as a surprise.
    val rare = state.expected.recurring.filter { it.every > 1 }.map { Item(it.next(state.today), it.label, it.amount, rhythm(it.every).replaceFirstChar(Char::lowercase)) }
        .filter { it.date > outlook.date(COMING_UP_DAYS) }
    val once = state.holding.scheduled.map { Item(it.date, it.label, -it.amount, say("scheduled by you"), it) }
    Heading(say("Payment Calendar"), say("What is coming up."))
    if (monthly.isEmpty() && rare.isEmpty() && once.isEmpty()) Small(say("Nothing is planned on {0}.", state.selected.name), Modifier.padding(top = 10.dp))
    for (item in (monthly + rare + once).sortedBy { it.date }) {
        Line(
            item.label, "${item.date.spoken()}, ${item.rhythm}",
            (if (item.amount > Cents.Zero) "+" else "") + item.amount.format(),
            item.promise?.let { promise -> { Pill(say("Cancel payment"), { state.cancel(promise) }) } },
        )
    }
    Buttons { Pill(say("Undo"), state::undo, enabled = state.canUndo) }
}

/**
 * What has happened to the selected account, the newest first. An entry that the app only assumed, because the
 * plan said so, is marked "as planned".
 */
@Composable
fun History(state: BankState, files: Files? = null) {
    var all by remember(state.selected, state.showsOwn) { mutableStateOf(false) }
    val ledger = state.bank.ledger
    val account = state.selected
    // Entries from missed days can be booked after newer ones, so the dates decide and not the order of arrival.
    val entries = ledger.entries.filter { it.from == account || it.to == account }.reversed().sortedByDescending { it.date }
    Heading(say("Entries"), say("Everything that has happened on this account."))
    if (entries.isEmpty()) Small(say("Nothing has happened on {0} yet.", account.name), Modifier.padding(top = 10.dp))
    for (entry in if (all) entries else entries.take(RECENT)) {
        val date = if (entry.date == state.today) say("Today") else entry.date.spoken()
        val comesIn = entry.to == account
        Line(
            named(entry), listOfNotNull(date, if (entry.origin == Origin.Expected) say("as planned") else null, when {
                // The world and the shop stand for everybody else. They are no names that say anything.
                entry.from == Bank.World || entry.to == Bank.World || entry.to == Bank.Merchant -> null
                comesIn -> say("from {0}", entry.from.name)
                else -> say("to {0}", entry.to.name)
            }).joinToString(", "),
            if (comesIn) "+" + entry.amount.format() else (-entry.amount).format(),
        )
    }
    if (entries.isNotEmpty()) Buttons {
        if (entries.size > RECENT) Pill(if (all) say("Show fewer") else say("Show all {0}", entries.size), { all = !all })
        if (files != null) Pill(say("Save as CSV"), { files.export(state) })
    }
    state.fileNews?.let { Small(it, Modifier.padding(top = 10.dp)) }
    Small(
        say("{0} entries in the whole bank, and the sum of all balances is {1}. Money only ever moves; it never appears.", ledger.entries.size, ledger.total()),
        Modifier.padding(top = 14.dp),
    )
}

/** What an entry is called. The ledger writes its own two names in English, and here they are said in the language of the app. */
private fun named(entry: Entry) = when {
    entry.from != Bank.World && entry.to != Bank.World -> entry.label
    entry.label == "Balance set by you" -> say("Balance set by you")
    entry.label == "Opening balance" -> say("Opening balance")
    else -> entry.label
}
