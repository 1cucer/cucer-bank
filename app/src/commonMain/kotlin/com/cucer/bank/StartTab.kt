/*
 * What a person meets first: one question to try, and for their own figures five fields to begin with.
 */
package com.cucer.bank

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.euros

/** The first thing on Today: the way to begin, a balance that needs a look, or simply the question of the app. */
@Composable
fun Start(state: BankState, files: Files?, open: (Tab) -> Unit) {
    if (state.needsFigures) { FirstFigures(state, files, open); return }
    if (state.asksForBalance) BalanceCheck(state)
    CanIPay(state) { open(Tab.Simulate) }
    if (!state.showsOwn) {
        Title(if (state.hasOwn) "Your own figures" else "Now with your money", Modifier.padding(top = 36.dp))
        Small("What you see belongs to an invented customer. Your own figures take a minute, and stay on this device.", Modifier.padding(top = 8.dp))
        Buttons { Pill(if (state.hasOwn) "Back to my figures" else "Use my own figures", { state.showOwn() }) }
    }
}

/** One amount, one answer. Everything else in the app explains this answer or makes it better. */
@Composable
private fun CanIPay(state: BankState, onShow: () -> Unit) = key(state.selected, state.showsOwn) {
    val type = LocalType.current
    var amount by remember { mutableStateOf<Cents?>(if (state.showsOwn) Cents.Zero else 890.euros) }
    Title("Can I pay for it?")
    MoneyField("What it costs", amount, { amount = it }, Modifier.padding(top = 14.dp))
    val asked = amount?.takeIf { it > Cents.Zero }
    if (asked == null) {
        Small("Type a price. The app plays it through ${state.outlookNow.count} possible futures of this account.", Modifier.padding(top = 12.dp))
    } else {
        val tried = remember(asked, state.outlookNow) { state.tryFor(asked, state.today) }
        BasicText(
            if (tried.isFine) "Yes." else if (asked > state.balance) "No, it is more than you have." else "Better not today.",
            Modifier.padding(top = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }, type.title(36.sp),
        )
        BasicText(tried.sentence, Modifier.padding(top = 6.dp), type.body(18.sp))
        Buttons { Pill("See it on the sky", { state.show(tried); onShow() }, primary = true) }
    }
}

/** The few figures a forecast cannot do without. Everything else can be added later, or read from a statement. */
@Composable
private fun FirstFigures(state: BankState, files: Files?, open: (Tab) -> Unit) {
    var balance by remember { mutableStateOf<Cents?>(Cents.Zero) }
    var income by remember { mutableStateOf<Cents?>(Cents.Zero) }
    var payday by remember { mutableStateOf("1") }
    var bills by remember { mutableStateOf<Cents?>(Cents.Zero) }
    var daily by remember { mutableStateOf<Cents?>(Cents.Zero) }
    val day = payday.toIntOrNull()?.takeIf { it in 1..31 }
    val ready = balance != null && income != null && bills != null && daily != null && day != null &&
        (balance!! > Cents.Zero || income!! > Cents.Zero)
    fun begin() { if (ready) state.begin(balance!!, income!!, day!!, bills!!, daily!!) }
    Title("Your money in one minute")
    Small("Rough figures will do. You can change them at any time.", Modifier.padding(top = 8.dp))
    MoneyField("In your account now", balance, { balance = it }, Modifier.padding(top = 14.dp))
    Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
        MoneyField("Comes in each month", income, { income = it }, Modifier.weight(1.4f))
        Field("On day, 1 to 31", payday, { payday = it.filter(Char::isDigit).take(2) }, Modifier.weight(1f), keyboard = KeyboardType.Number)
    }
    MoneyField("Rent and other bills each month", bills, { bills = it }, Modifier.padding(top = 12.dp))
    MoneyField("Food and everything else on a usual day", daily, { daily = it }, Modifier.padding(top = 12.dp), onDone = { begin() })
    Buttons { Pill("Show my futures", { begin() }, primary = true, enabled = ready) }
    if (files != null) {
        Title("Or let your bank tell it", Modifier.padding(top = 36.dp))
        Small("A CSV file from your bank teaches the app what comes back every month and how you really spend.", Modifier.padding(top = 8.dp))
        Buttons { Pill("Open a CSV file", { files.import(state); open(Tab.Habits) }) }
    }
}

/** Asks for today's balance in one step. The forecast has reckoned with the usual spending in the meantime. */
@Composable
private fun BalanceCheck(state: BankState) = key(state.selected, state.balance) {
    val since = state.holding.checkedOn
    val likely = state.likely
    var now by remember { mutableStateOf<Cents?>(likely) }
    fun set() { now?.let(state::setBalance) }
    Title("Is this still right?")
    Small(
        if (since == null) "The app has ${state.balance.format()} for ${state.selected.name}. What does your bank show?"
        else "You last confirmed it on ${since.spoken()}. After your usual spending since then about ${likely.format(false)} should be there, and the forecast reckons with that.",
        Modifier.padding(top = 8.dp),
    )
    MoneyField("${state.selected.name} today, as your bank shows it", now, { now = it }, Modifier.padding(top = 14.dp), onDone = { set() })
    Buttons { Pill("That is right", { set() }, primary = true, enabled = now != null) }
    Spacer(Modifier.height(36.dp))
}

/** The sections that are one step further away, each with what it is good for. */
@Composable
fun More(open: (Tab) -> Unit) {
    Title("More")
    for ((tab, about) in SECTIONS) Line(tab.name, about, "") { Pill("Open ${tab.name}", { open(tab) }) }
}

private val SECTIONS = listOf(
    Tab.Goals to "What you are saving for, and how likely you get there.",
    Tab.Month to "Income, bills and daily spending behind the forecast.",
    Tab.Habits to "Bank statements, where your money goes, and how good the forecasts were.",
    Tab.Accounts to "Your accounts, transfers, privacy and whose money is shown.",
    Tab.Activity to "What happened and what is coming up.",
)
