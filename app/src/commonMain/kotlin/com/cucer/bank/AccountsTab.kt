/*
 * The Accounts tab: every account with its balance, whose figures are shown, transfers, and new accounts.
 */
package com.cucer.bank

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import com.cucer.bank.engine.Standing
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cucer.bank.engine.Account
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.sum

/** How many accounts stand next to each other. */
private const val DOORS_PER_ROW = 3

/** All accounts next to each other, the balance of the selected one, and whose money is shown. */
@Composable
fun Accounts(state: BankState) {
    val balances = state.bank.accounts.associateWith(state.bank::balance)
    val most = balances.values.max()
    Title(say("Holdings"))
    Small(say("Together {0}. Choose one to simulate it.", balances.values.sum().format()), Modifier.padding(top = 6.dp))
    for (row in balances.entries.chunked(DOORS_PER_ROW)) {
        Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(14.dp)) {
            for ((account, balance) in row) {
                Doorway(account, balance, most, account == state.selected, { state.select(account) }, Modifier.weight(1f).height(190.dp))
            }
            repeat(DOORS_PER_ROW - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    // The balance is part of the key, so that the field follows it after an undo or a transfer.
    key(state.selected, state.showsOwn, state.balance) {
        var target by remember { mutableStateOf<Cents?>(state.balance) }
        fun set() { target?.let(state::setBalance) }
        MoneyField(say("Balance of {0}", state.selected.name), target, { target = it }, Modifier.padding(top = 22.dp), canBeOverdrawn = true, onDone = { set() })
        Buttons {
            Pill(say("Set balance"), { set() }, primary = true, enabled = target != null && target != state.balance)
            Pill(say("Undo"), state::undo, enabled = state.canUndo)
        }
        Small(say("The difference is added to the ledger as a correction. Nothing in the history is changed."), Modifier.padding(top = 10.dp))
    }
    WhoseMoney(state)
}

/** An account as an arched door, filled in red as high as its share of the fullest one. */
@Composable
private fun Doorway(account: Account, balance: Cents, most: Cents, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val type = LocalType.current
    val shape = RoundedCornerShape(topStart = 400.dp, topEnd = 400.dp)
    val share = if (most > Cents.Zero) balance.value.toFloat() / most.value * 0.82f else 0f
    // Never lower than the words, which need one plain colour behind them.
    val level by animateFloatAsState(if (balance > Cents.Zero) share.coerceAtLeast(0.36f) else 0f, tween(600))
    Box(
        modifier.clip(shape).background(Palette.Door)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .border(if (selected) 3.dp else 0.dp, if (selected) Palette.Cream else Palette.Door, shape),
        Alignment.BottomCenter,
    ) {
        Box(Modifier.padding(if (selected) 3.dp else 0.dp).fillMaxWidth().fillMaxHeight(level).background(Palette.Red))
        Column(Modifier.padding(start = 6.dp, end = 6.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(account.name, style = type.body(), maxLines = 1)
            BasicText(type.money(balance), style = type.title(22.sp), maxLines = 1)
        }
    }
}

/** Switches between the invented customer and the person's own figures. Each keeps its own accounts. */
@Composable
private fun WhoseMoney(state: BankState) {
    var sure by remember(state.showsOwn) { mutableStateOf(false) }
    Heading(say("Mandate"), say("Whose money is shown."), Modifier.padding(top = 36.dp))
    Choices(listOf(false, true), state.showsOwn, { if (it) say("My own figures") else say("The demo") }, { if (it) state.showOwn() else state.showDemo() })
    Small(
        if (state.showsOwn) say("You type the figures yourself or open a statement. Nothing here is connected to a real bank account.")
        else say("The demo is an invented customer. Choose “My own figures” to start with an empty account of your own."),
        Modifier.padding(top = 10.dp),
    )
    Buttons {
        if (!sure) Pill(if (state.showsOwn) say("Erase my figures") else say("Restart the demo"), { sure = true })
        else {
            Pill(if (state.showsOwn) say("Erase them for good") else say("Restart it"), { state.startOver(); sure = false }, primary = true)
            Pill(say("Keep everything"), { sure = false })
        }
    }
}

/** A copy of the own figures as a file, and the way back from it. */
@Composable
fun Backup(state: BankState, files: Files) {
    /** The text of a chosen backup, until the person has decided. */
    var chosen by remember(state.showsOwn) { mutableStateOf<String?>(null) }
    Heading(say("Safe Deposit"), say("Your figures as a file, for a new device or for bad days."), Modifier.padding(top = 36.dp))
    Small(say("The app keeps everything on this device alone. If the device is lost, so are your figures, unless you have this file. It is not encrypted, so keep it where nobody else looks."), Modifier.padding(top = 10.dp))
    Buttons {
        val text = chosen
        if (text == null) {
            Pill(say("Save a backup"), { files.backUp(state) }, primary = state.showsOwn, enabled = state.hasOwn)
            Pill(say("Open a backup"), { files.openBackup(state) { chosen = it } })
        } else {
            Pill(if (state.hasOwn) say("Replace my figures with it") else say("Use these figures"), { state.restore(text); chosen = null }, primary = true)
            Pill(say("Cancel"), { chosen = null })
        }
    }
    state.fileNews?.let { BasicText(it, Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, LocalType.current.body()) }
}

/** Moves money between two own accounts, and opens new ones. */
@Composable
fun MoveAndOpen(state: BankState) {
    val others = state.bank.accounts.filter { it != state.selected }
    if (others.isNotEmpty()) key(state.selected, state.showsOwn) {
        var to by remember { mutableStateOf(others.first()) }
        var amount by remember { mutableStateOf<Cents?>(Cents.Zero) }
        var monthly by remember { mutableStateOf(false) }
        var day by remember { mutableStateOf("1") }
        val dayOfMonth = day.toIntOrNull()?.takeIf { it in 1..31 }
        // A monthly transfer is a plan for later, so it does not need the money to be there today.
        fun ready() = amount?.let { if (monthly) it > Cents.Zero && dayOfMonth != null else state.canMove(state.selected, to, it) } == true
        fun move() {
            val money = amount
            if (money == null || !ready()) return
            if (monthly) state.repeat(Standing(dayOfMonth ?: return, say("To {0}", to.name), state.selected, to, money)) else state.move(state.selected, to, money)
            amount = Cents.Zero
        }
        Title(say("Internal Transfers"))
        Small(say("From {0} to", state.selected.name), Modifier.padding(top = 6.dp))
        Choices(others, to, Account::name, { to = it })
        Choices(listOf(false, true), monthly, { if (it) say("Every month") else say("Once") }, { monthly = it })
        Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(12.dp)) {
            MoneyField(say("Amount"), amount, { amount = it }, Modifier.weight(1.4f), onDone = { move() })
            if (monthly) Field(say("Day, 1 to 31"), day, { day = it.filter(Char::isDigit).take(2) }, Modifier.weight(1f), keyboard = KeyboardType.Number, onDone = { move() })
        }
        val short = !monthly && (amount ?: Cents.Zero) > state.balance
        Buttons { Pill(if (short) say("Not enough on {0}", state.selected.name) else say("Move to {0}", to.name), { move() }, primary = true, enabled = ready()) }
        for (transfer in state.bank.standing) {
            Line(say("{0} to {1}", transfer.from.name, transfer.to.name), "${transfer.label}, ${monthDay(transfer.dayOfMonth)}", transfer.amount.format()) {
                Pill(say("Stop"), { state.stop(transfer) })
            }
        }
    }
    key(state.bank.accounts.size, state.showsOwn) {
        var name by remember { mutableStateOf("") }
        var opening by remember { mutableStateOf<Cents?>(Cents.Zero) }
        val taken = name.isNotBlank() && !state.bank.canOpen(name)
        val ready = state.bank.canOpen(name) && opening != null
        fun open() { opening?.let { state.open(name, it) } }
        Title(say("New account"), Modifier.padding(top = if (others.isEmpty()) 0.dp else 36.dp))
        Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(12.dp)) {
            Field(say("Name"), name, { name = it.take(18) }, Modifier.weight(1f), hint = say("e.g. Savings"), onDone = { open() })
            MoneyField(say("Balance"), opening, { opening = it }, Modifier.weight(1.5f), canBeOverdrawn = true, onDone = { open() })
        }
        Buttons { Pill(if (taken) say("That name is taken") else say("Open account"), { open() }, primary = true, enabled = ready) }
    }
}
