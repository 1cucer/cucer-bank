package com.cucer.bank

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cucer.bank.engine.Account
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.euros
import kotlin.time.Clock
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.todayIn

private val AmountStep = 10.euros
private const val AMOUNT_STEPS = 250
private const val COMING_UP_DAYS = 35

@Composable
fun App(
    state: BankState = remember { BankState(Clock.System.todayIn(TimeZoneContext.System.currentTimeZone())) },
    animate: Boolean = true,
) {
    CompositionLocalProvider(LocalType provides loadType()) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Palette.Ground)) {
            val wide = maxWidth >= 900.dp
            val skyHeight = (maxHeight * 0.46f).coerceIn(280.dp, 560.dp)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Column(Modifier.fillMaxWidth().background(Palette.Red).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))) {
                    Page { Header(state, wide) }
                }
                Sky(state, animate, Modifier.fillMaxWidth().height(skyHeight))
                Page {
                    Pair(wide, { Payment(state) }, { Accounts(state, if (wide) 360.dp else 210.dp) })
                    Spacer(Modifier.height(48.dp))
                    Pair(wide, { ComingUp(state) }, { History(state) })
                    Small(
                        "A demo, not a bank: no real accounts, people or payments. “Free to spend” is the largest payment " +
                            "today that keeps the balance above zero in 95% of ${state.outlook.count} simulated futures, " +
                            "over ${state.outlook.days} days.",
                        Modifier.padding(top = 40.dp, bottom = 32.dp)
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
                    )
                }
            }
        }
    }
}

/** Content width and side margins, the same for every section. */
@Composable
private fun Page(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 1240.dp).fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = 20.dp),
            content = content,
        )
    }
}

/** Side by side on a wide window, one after the other on a phone. */
@Composable
private fun Pair(wide: Boolean, first: @Composable ColumnScope.() -> Unit, second: @Composable ColumnScope.() -> Unit) {
    if (wide) {
        Row(horizontalArrangement = Arrangement.spacedBy(72.dp)) {
            Column(Modifier.weight(1f), content = first)
            Column(Modifier.weight(1f), content = second)
        }
    } else {
        Column { first(); Spacer(Modifier.height(48.dp)); second() }
    }
}

@Composable
private fun Header(state: BankState, wide: Boolean) {
    val type = LocalType.current
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 24.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        BasicText("Cucer Bank", Modifier.semantics { heading() }, type.title(28.sp))
        BasicText("Demo, fictional money", style = type.body())
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(if (wide) 64.dp else 32.dp), itemVerticalAlignment = Alignment.Bottom) {
        Column {
            BasicText("Everyday balance", style = type.body())
            BasicText(type.money(state.bank.balance, decimals = true), style = type.title(if (wide) 80.sp else 46.sp))
        }
        Column {
            BasicText("Free to spend today", style = type.body())
            BasicText(type.money(state.free), style = type.title(if (wide) 52.sp else 34.sp))
        }
    }
}

@Composable
private fun Payment(state: BankState) {
    val type = LocalType.current
    val outlook = state.outlook
    val words = verdict(outlook, state.amount, state.day, state.risk, state.betterDay)
    val day = if (state.day == 0) "Today" else outlook.date(state.day).spoken()
    BasicText(
        buildAnnotatedString {
            append(words.before)
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(words.strong) }
            append(words.after)
        },
        Modifier.heightIn(min = 100.dp).semantics { liveRegion = LiveRegionMode.Polite },
        type.body(21.sp),
    )
    Setting("Payment") {
        if (state.amount == Cents.Zero) BasicText("None", style = type.title(26.sp))
        else BasicText(type.money(state.amount), style = type.title(26.sp))
    }
    StepSlider(
        (state.amount.value / AmountStep.value).toInt(), AMOUNT_STEPS, "Payment", state.amount.format(decimals = false),
        { state.tryAmount(Cents(it * AmountStep.value)) },
    )
    Setting("Day, or drag the sun") { BasicText(day, style = type.title(26.sp)) }
    StepSlider(state.day, outlook.lastDay, "Payment day", day, state::tryDay)
    Buttons { for (idea in Demo.ideas) Pill("${idea.label}, ${idea.amount.format(decimals = false)}", { state.tryAmount(idea.amount) }) }
    Buttons {
        val amount = state.amount.format(decimals = false)
        Pill(
            when {
                state.amount == Cents.Zero -> "Set an amount"
                state.day > 0 -> "Schedule for $day"
                state.canCommit -> "Pay $amount now"
                else -> "Not enough today"
            },
            state::commit, primary = true, enabled = state.canCommit,
        )
        state.betterDay?.let { better -> Pill("Move to ${outlook.date(better).spoken()}", { state.tryDay(better) }) }
        Pill("Move ${BankState.TopUp.format(decimals = false)} from Reserve", state::topUp, enabled = state.canTopUp)
        Pill("Undo", state::undo, enabled = state.canUndo)
    }
}

@Composable
private fun Setting(label: String, value: @Composable () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        BasicText(label, style = LocalType.current.body())
        value()
    }

@Composable
private fun Buttons(content: @Composable () -> Unit) =
    FlowRow(Modifier.padding(top = 14.dp), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(10.dp)) { content() }

@Composable
private fun Accounts(state: BankState, height: Dp) {
    Title("Accounts")
    val balances = Demo.accounts.associateWith(state.bank.ledger::balance)
    val most = balances.values.max()
    Row(Modifier.padding(top = 20.dp), Arrangement.spacedBy(14.dp)) {
        for ((account, balance) in balances) Doorway(account, balance, most, Modifier.weight(1f).height(height))
    }
}

/** An account as an arched door, filled in red as high as its share of the fullest one. */
@Composable
private fun Doorway(account: Account, balance: Cents, most: Cents, modifier: Modifier) {
    val type = LocalType.current
    val share = if (most > Cents.Zero) balance.value.toFloat() / most.value * 0.82f else 0f
    // Never lower than the words, which need one plain colour behind them.
    val level by animateFloatAsState(if (balance > Cents.Zero) share.coerceAtLeast(0.36f) else 0f, tween(600))
    Box(modifier.clip(RoundedCornerShape(topStart = 400.dp, topEnd = 400.dp)).background(Palette.Door), Alignment.BottomCenter) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(level).background(Palette.Red))
        Column(Modifier.padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(account.name, style = type.body())
            BasicText(type.money(balance), style = type.title(24.sp))
        }
    }
}

@Composable
private fun ComingUp(state: BankState) {
    Title("Coming up")
    val outlook = state.outlook
    val monthly = (1..COMING_UP_DAYS).flatMap { day ->
        val date = outlook.date(day)
        state.bank.recurring.filter { it.fallsOn(date) }.map { Triple(date, it.label, it.amount) to "every month" }
    }
    val once = state.bank.scheduled.map { Triple(it.date, it.label, -it.amount) to "scheduled by you" }
    for ((item, note) in (monthly + once).sortedBy { it.first.first }) {
        val (date, label, amount) = item
        Line(label, "${date.spoken()}, $note", (if (amount > Cents.Zero) "+" else "") + amount.format())
    }
}

@Composable
private fun History(state: BankState) {
    Title("Ledger")
    val ledger = state.bank.ledger
    for (entry in ledger.entries.takeLast(6).reversed()) {
        val date = if (entry.date == state.today) "Today" else entry.date.spoken()
        Line(entry.label, "$date, ${entry.from.name} to ${entry.to.name}", entry.amount.format())
    }
    Small(
        "${ledger.entries.size} entries, ${ledger.accounts.size} accounts, sum of all balances ${ledger.total()}. " +
            "Money only ever moves; it never appears.",
        Modifier.padding(top = 14.dp),
    )
}

@Composable
private fun Title(text: String) = BasicText(text, Modifier.semantics { heading() }, LocalType.current.title(32.sp))

@Composable
private fun Small(text: String, modifier: Modifier = Modifier) =
    BasicText(text, modifier, LocalType.current.body(14.sp, Palette.Muted))

@Composable
private fun Line(label: String, note: String, amount: String) {
    Column(Modifier.padding(top = 11.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Rule))
        Row(Modifier.fillMaxWidth().padding(top = 11.dp), Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f)) {
                BasicText(label, style = LocalType.current.body())
                Small(note)
            }
            BasicText(amount, style = LocalType.current.body())
        }
    }
}
