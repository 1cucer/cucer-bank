/*
 * What a person meets first: one question to try, and for their own figures five fields to begin with.
 */
package com.cucer.bank

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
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
fun Start(state: BankState, files: Files?, nudges: Nudges? = null, open: (Tab) -> Unit) {
    if (state.needsFigures) { FirstFigures(state, files, open); return }
    if (state.asksForBalance) BalanceCheck(state) else nudges?.let { NudgeQuestion(it, state) }
    CanIPay(state) { open(Tab.Simulate) }
    if (!state.showsOwn) {
        Title(if (state.hasOwn) say("Your own figures") else say("Now with your money"), Modifier.padding(top = 36.dp))
        Small(say("What you see belongs to an invented customer. Your own figures take a minute, and stay on this device."), Modifier.padding(top = 8.dp))
        Buttons { Pill(if (state.hasOwn) say("Back to my figures") else say("Use my own figures"), { state.showOwn() }) }
    }
}

/** One amount, one answer. Everything else in the app explains this answer or makes it better. */
@Composable
private fun CanIPay(state: BankState, onShow: () -> Unit) = key(state.selected, state.showsOwn) {
    val type = LocalType.current
    var amount by remember { mutableStateOf<Cents?>(if (state.showsOwn) Cents.Zero else 890.euros) }
    Title(say("Can I pay for it?"))
    MoneyField(say("What it costs"), amount, { amount = it }, Modifier.padding(top = 14.dp))
    val asked = amount?.takeIf { it > Cents.Zero }
    if (asked == null) {
        Small(say("Type a price. The app plays it through {0} possible futures of this account.", state.outlookNow.count), Modifier.padding(top = 12.dp))
    } else {
        val tried = remember(asked, state.outlookNow) { state.tryFor(asked, state.today) }
        BasicText(
            if (tried.isFine) say("Yes.") else if (asked > state.balance) say("No, it is more than you have.") else say("Better not today."),
            Modifier.padding(top = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }, type.heading(46.sp),
        )
        BasicText(tried.sentence, Modifier.padding(top = 6.dp), type.body(18.sp))
        Buttons { Pill(say("See it on the sky"), { state.show(tried); onShow() }, primary = true) }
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
    Title(say("Your money in one minute"))
    Small(say("Rough figures will do. You can change them at any time."), Modifier.padding(top = 8.dp))
    MoneyField(say("In your account now"), balance, { balance = it }, Modifier.padding(top = 14.dp), canBeOverdrawn = true)
    Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
        MoneyField(say("Comes in each month"), income, { income = it }, Modifier.weight(1.4f))
        Field(say("On day, 1 to 31"), payday, { payday = it.filter(Char::isDigit).take(2) }, Modifier.weight(1f), keyboard = KeyboardType.Number)
    }
    MoneyField(say("Rent and other bills each month"), bills, { bills = it }, Modifier.padding(top = 12.dp))
    MoneyField(say("Food and everything else on a usual day"), daily, { daily = it }, Modifier.padding(top = 12.dp), onDone = { begin() })
    Buttons { Pill(say("Show my futures"), { begin() }, primary = true, enabled = ready) }
    if (files != null) {
        Title(say("Or let your bank tell it"), Modifier.padding(top = 36.dp))
        Small(say("A CSV file from your bank teaches the app what comes back every month and how you really spend."), Modifier.padding(top = 8.dp))
        Buttons { Pill(say("Open a CSV file"), { files.import(state); open(Tab.Habits) }) }
    }
}

/** Asks for today's balance in one step. The forecast has reckoned with the usual spending in the meantime. */
@Composable
private fun BalanceCheck(state: BankState) = key(state.selected, state.balance) {
    val since = state.holding.checkedOn
    val likely = state.likely
    var now by remember { mutableStateOf<Cents?>(likely) }
    fun set() { now?.let(state::setBalance) }
    Title(say("Is this still right?"))
    Small(
        if (since == null) say("The app has {0} for {1}. What does your bank show?", state.balance.format(), state.selected.name)
        else say("You last confirmed it on {0}. After your usual spending since then about {1} should be there, and the forecast reckons with that.", since.spoken(), likely.format(false)),
        Modifier.padding(top = 8.dp),
    )
    MoneyField(say("{0} today, as your bank shows it", state.selected.name), now, { now = it }, Modifier.padding(top = 14.dp), canBeOverdrawn = true, onDone = { set() })
    Buttons { Pill(say("That is right"), { set() }, primary = true, enabled = now != null) }
    Spacer(Modifier.height(36.dp))
}

/** The sections that are one step further away, each with what it is good for. */
@Composable
fun More(vault: Vault, open: (Tab) -> Unit) {
    Title(say("Language"))
    Choices(Language.entries, Speech.language, { it.title }, { Speech.choose(it, vault) })
    Title(say("The other offices"), Modifier.padding(top = 36.dp))
    Spacer(Modifier.height(10.dp))
    for (tab in Tab.entries.filter { it.isFurther }) Office(tab) { open(tab) }
}

/** The way into one office. The whole line can be pressed, and it lights up under the finger like a door that opens. */
@Composable
private fun Office(tab: Tab, onOpen: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val near by animateFloatAsState(if (pressed || hovered || focused) 1f else 0f, tween(if (LocalDrawing.current.calm) 0 else 180))
    Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Rule))
    Row(
        Modifier.fillMaxWidth().clickable(source, indication = null, role = Role.Button, onClick = onOpen)
            .drawBehind {
                // A sun rises at the edge of the door that is about to open.
                drawCircle(Palette.Red, 5.dp.toPx() * near, Offset(5.dp.toPx(), size.height / 2))
            }
            .graphicsLayer { translationX = 22.dp.toPx() * near }.padding(vertical = 14.dp),
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(say(tab.title), style = LocalType.current.heading(26.sp))
            Small(say(tab.plain), Modifier.padding(top = 3.dp))
        }
    }
}
