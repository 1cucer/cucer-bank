/*
 * The Habits tab: bringing in a bank statement, what it teaches about the person, and how good the forecasts
 * were.
 */
package com.cucer.bank

import com.cucer.bank.engine.Demo
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cucer.bank.engine.Category
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Check
import com.cucer.bank.engine.Habits
import com.cucer.bank.engine.sum

/** How many names "Allocation" lists. */
private const val PAYEES_SHOWN = 8

/** With this many days, every yearly bill was seen at least once. */
private const val FULL_YEAR = 365

/**
 * Bringing in a bank statement, and what it says about the person. Without [files], only the invented statement
 * of the demo can be tried.
 */
@Composable
fun Statements(state: BankState, files: Files?) {
    val type = LocalType.current
    val reading = state.reading
    Title(say("Statement Review"))
    if (reading == null) {
        Small(
            say("Download a CSV file from your bank and open it here for {0}. The app reads it on this device and sends it nowhere. Eight weeks or more teach it how you really spend.", state.selected.name),
            Modifier.padding(top = 10.dp),
        )
        Buttons {
            if (files != null) Pill(say("Open a CSV file"), { files.import(state) }, primary = true)
            if (!state.showsOwn) Pill(say("Try an invented statement"), { state.read(Demo.statement(state.today).encodeToByteArray()) }, primary = files == null)
        }
        state.fileNews?.let { BasicText(it, Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, type.body()) }
    } else key(reading) { Review(state, reading) }

    val habits = state.habits ?: return
    Title(say("Findings"), Modifier.padding(top = 32.dp))
    Small(say("{0} to {1}, {2} days.", habits.from.inFull(), habits.to.inFull(), habits.days), Modifier.padding(top = 6.dp))
    for (item in habits.regular) Line(item.label, if (item.every == 1) say("Every month around the {0}", ordinal(item.dayOfMonth)) else item.spoken(state.today), (if (item.amount > Cents.Zero) "+" else "") + item.amount.format())
    val spending = habits.spending
    if (spending != null) Line(say("Everything else"), say("On an average day"), (-spending.daily).format())
    else Small(say("To learn your daily spending it needs at least {0} days.", Habits.ENOUGH_DAYS), Modifier.padding(top = 14.dp))
    Buttons {
        if (state.canLearn) Pill(say("Use this in my plan"), state::learn, primary = true)
        Pill(say("Undo"), state::undo, enabled = state.canUndo)
    }
    if (!state.canLearn) Small(say("Your plan already uses all of it."), Modifier.padding(top = 10.dp))
    YearlyBills(state, habits)
}

/**
 * Asks about large payments that were seen only once. A yearly insurance and a new sofa look the same in a
 * statement, and only the person knows which one comes back.
 */
@Composable
private fun YearlyBills(state: BankState, habits: Habits) {
    if (habits.seenOnce.isNotEmpty()) {
        Title(say("Does this come back every year?"), Modifier.padding(top = 32.dp))
        for (item in habits.seenOnce) {
            Line(item.label, say("Paid once, on {0}", monthAndDay(item)), item.amount.format()) {
                Pill(say("Yes, every year"), { state.comesEveryYear(item) })
            }
        }
        Small(say("What comes back is planned for its day. What does not stays part of your daily spending."), Modifier.padding(top = 10.dp))
    }
    if (habits.days < FULL_YEAR) Small(
        say("Your statements cover {0} days. Bills that come once a year may be missing, so the forecast leaves some room for them. If you know one, add it in the Treasury.", habits.days),
        Modifier.padding(top = 14.dp),
    )
}

/**
 * What was found in a file, before any of it is booked. It says how many payments are new and what was left out
 * and why, and asks for the balance the bank shows, since a list of payments alone does not tell it.
 */
@Composable
private fun Review(state: BankState, reading: BankState.Reading) {
    val type = LocalType.current
    var balance by remember { mutableStateOf<Cents?>(reading.suggested) }
    fun accept() { balance?.let(state::acceptStatement) }
    val lines = reading.statement.lines
    BasicText(
        say("{0} payments from {1} to {2}.", lines.size, lines.first().date.inFull(), lines.last().date.inFull()) + " " +
            if (reading.fresh.size == lines.size) say("All of them are new.") else say("{0} of them are new.", reading.fresh.size),
        Modifier.padding(top = 10.dp), type.body(),
    )
    for ((reason, count) in reading.statement.skipped) Small(say("{0} left out: {1}.", count, say(reason)), Modifier.padding(top = 6.dp))
    MoneyField(say("What {0} holds now, as your bank shows it", state.selected.name), balance, { balance = it }, Modifier.padding(top = 16.dp), canBeOverdrawn = true, onDone = { accept() })
    Buttons {
        Pill(say("Add to {0}", state.selected.name), { accept() }, primary = true, enabled = reading.fresh.isNotEmpty() && balance != null)
        Pill(say("Cancel"), state::dropStatement)
    }
}

/**
 * How good the forecasts were. The app goes back in time and compares what it would have said with what
 * happened. Failed forecasts are shown as openly as those that held.
 */
@Composable
fun Honesty(state: BankState) {
    val type = LocalType.current
    val checks = state.checks
    val habits = state.habits
    Title(say("Forecast Audit"))
    if (checks.isEmpty()) {
        Small(
            say("With about three months of statements the app can grade itself: it goes back in time, makes its forecast with what was known then, and compares it with what really happened."),
            Modifier.padding(top = 10.dp),
        )
    } else {
        val held = checks.count { it.held }
        val last = checks.last()
        val band = last.bands.last()
        BasicText(
            say("{0} of {1} forecasts held. Each looked {2} days ahead and claimed to hold 9 times out of 10.", held, checks.size, Check.DAYS),
            Modifier.padding(top = 10.dp), type.body(),
        )
        Trace(last)
        Small(
            say("On {0} it expected between {1} and {2} for {3}. The balance was {4}.", last.start.spoken(), band.low.format(false), band.high.format(false), last.end.spoken(), last.actual.last().format(false)),
            Modifier.padding(top = 8.dp),
        )
        Marks(checks)
        Small(say("One mark for each week, the oldest first. A full mark is a forecast that held. Irregular income is not forecast, so a gift or a refund can break one."), Modifier.padding(top = 8.dp))
    }
    if (habits != null && habits.payees.isNotEmpty()) WhereItGoes(state, habits)
}

/**
 * Spending by category, and the payees behind it. Savings stand on their own line and count towards no share,
 * because they were not spent. A press on a payee files it elsewhere when the app guessed wrong.
 */
@Composable
private fun WhereItGoes(state: BankState, habits: Habits) {
    val type = LocalType.current
    val totals = habits.payees.groupBy { it.category }.mapValues { (_, payees) -> payees.map { it.total }.sum() }
    val spent = (totals - Category.Savings).values.sum()
    Heading(say("Allocation"), say("Where your money goes."), Modifier.padding(top = 32.dp))
    for ((category, total) in (totals - Category.Savings).entries.sortedByDescending { it.value }) {
        val share = total.value.toFloat() / spent.value
        Setting(category.title()) { BasicText(total.format(false), style = type.body()) }
        Bar(share, Modifier.padding(top = 6.dp))
    }
    totals[Category.Savings]?.let {
        Line(say("Put aside"), say("It left this account but was not spent, so it is not counted above."), it.format(false))
    }
    var all by remember { mutableStateOf(false) }
    var filing by remember { mutableStateOf<String?>(null) }
    Title(say("Counterparties"), Modifier.padding(top = 32.dp))
    Small(say("Who your money goes to. The app guesses the category from the name. Correct it here if it is wrong."), Modifier.padding(top = 6.dp))
    for (payee in if (all) habits.payees else habits.payees.take(PAYEES_SHOWN)) key(payee.label) {
        Line(payee.label, (if (payee.times == 1) say("1 payment") else say("{0} payments", payee.times)) + ", " + payee.category.title(), payee.total.format()) {
            if (filing != payee.label) Pill(say("Change category"), { filing = payee.label })
            else Choices(Category.entries, payee.category, { it.title() }, { state.file(payee.label, it); filing = null })
        }
    }
    if (habits.payees.size > PAYEES_SHOWN) Buttons { Pill(if (all) say("Show fewer") else say("Show all {0}", habits.payees.size), { all = !all }) }
}

/** The category as it is called on the screen. */
fun Category.title(): String = when (this) {
    Category.GoingOut -> say("Going out")
    else -> say(name)
}

/** One forecast as a band that widens with time, and the balance that really followed as a line through it. */
@Composable
private fun Trace(check: Check) {
    val low = minOf(check.bands.minOf { it.low }, check.actual.min())
    val high = maxOf(check.bands.maxOf { it.high }, check.actual.max())
    Canvas(
        Modifier.fillMaxWidth().padding(top = 16.dp).height(170.dp).semantics {
            contentDescription = if (check.held) say("The forecast of {0} as a band, and the real balance as a line that ends inside it", check.start.spoken())
            else say("The forecast of {0} as a band, and the real balance as a line that leaves it", check.start.spoken())
        },
    ) {
        val range = (high - low).value.coerceAtLeast(1).toFloat()
        fun x(day: Int) = size.width * day / check.actual.lastIndex
        fun y(amount: Cents) = size.height * (0.96f - 0.92f * (amount - low).value / range)
        fun line(amounts: List<Cents>) = Path().apply {
            amounts.forEachIndexed { day, amount -> if (day == 0) moveTo(x(0), y(amount)) else lineTo(x(day), y(amount)) }
        }
        val band = line(check.bands.map { it.high }).apply {
            for (day in check.bands.indices.reversed()) lineTo(x(day), y(check.bands[day].low))
            close()
        }
        drawPath(band, Palette.Red)
        if (low < Cents.Zero && high > Cents.Zero) drawLine(Palette.Muted, Offset(0f, y(Cents.Zero)), Offset(size.width, y(Cents.Zero)), 1.dp.toPx())
        drawPath(line(check.actual), Palette.Cream, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** One mark for each graded forecast, the oldest on the left. */
@Composable
private fun Marks(checks: List<Check>) = Canvas(
    Modifier.fillMaxWidth().padding(top = 18.dp).height(16.dp)
        .semantics { contentDescription = say("{0} of {1} forecasts held", checks.count { it.held }, checks.size) },
) {
    val radius = 5.dp.toPx()
    val step = minOf(18.dp.toPx(), (size.width - 2 * radius) / checks.size)
    checks.forEachIndexed { at, check ->
        val centre = Offset(radius + 1 + at * step, center.y)
        // Full or hollow, so that the difference does not depend on seeing colours.
        if (check.held) drawCircle(Palette.Cream, radius, centre) else drawCircle(Palette.Cream, radius - 1.dp.toPx(), centre, style = Stroke(1.5.dp.toPx()))
    }
}
