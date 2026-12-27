/*
 * The Today tab: what can be spent, what to watch out for, and the goals.
 */
package com.cucer.bank

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Goal
import com.cucer.bank.engine.Outlook
import com.cucer.bank.engine.Reach
import com.cucer.bank.engine.Remedy
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/** A price that changed longer ago than this is no longer news. */
private const val NEWS_DAYS = 45

/** Without a statement for this long, the forecast is running on old habits. */
private const val STALE_DAYS = 35

/** What the person should know today, the most urgent first, and what can be done about it with one press. */
@Composable
fun Attention(state: BankState) {
    val type = LocalType.current
    val danger = state.danger
    val outlook = state.outlookNow
    Title("Today")
    BasicText(allowance(state), Modifier.padding(top = 10.dp), type.body(18.sp))

    if (danger == null) {
        BasicText(
            "No danger in sight. ${state.selected.name} stays above zero in at least ${((1 - Outlook.ACCEPTED_RISK) * 100).toInt()} of 100 futures until " +
                "${outlook.date(outlook.days).spoken()}, if you make no large payment.",
            Modifier.padding(top = 14.dp), type.body(),
        )
    } else {
        Title("Watch out", Modifier.padding(top = 28.dp))
        BasicText(
            "${outOf100(danger.risk)} of 100 futures of ${state.selected.name} fall below zero, " +
                (if (danger.day == 0) "and it starts today." else "and it starts around ${outlook.date(danger.day).spoken()}."),
            Modifier.padding(top = 10.dp), type.body(),
        )
        if (danger.remedies.isEmpty()) Small("No single step makes a real difference. Look at income and bills under Month.", Modifier.padding(top = 10.dp))
        for (remedy in danger.remedies) {
            Line(words(remedy), "Then ${outOf100(remedy.risk)} of 100 futures fall below zero.", "") {
                // Only a move of money can be done from here. The others change the plan, and the rest is up to the person.
                Pill(if (remedy is Remedy.Move) "Move it" else "Put it in my plan", { state.apply(remedy) })
            }
        }
    }

    val habits = state.habits
    val changes = habits?.priceChanges.orEmpty().filter { it.since.daysUntil(state.today) <= NEWS_DAYS }
    if (changes.isNotEmpty()) Title("Prices that changed", Modifier.padding(top = 28.dp))
    for (change in changes) {
        val more = change.now - change.before
        Line(
            change.label, "${change.before.format()} before, ${change.now.format()} since ${change.since.spoken()}",
            (if (more > Cents.Zero) "+" else "") + more.format() + if (change.every == 1) " a month" else " each time",
        )
    }
    if (habits != null && habits.to.daysUntil(state.today) > STALE_DAYS) {
        BasicText("Your last statement ends on ${habits.to.spoken()}. Add a newer one under Habits to keep the forecast honest.", Modifier.padding(top = 24.dp), type.body())
    }
    Buttons { Pill("Undo", state::undo, enabled = state.canUndo) }
}

/**
 * What can be spent each day until money comes in. Paying a little every day is never riskier than paying it
 * all today, so dividing the free amount by the days left keeps the promise of "Free to spend".
 */
private fun allowance(state: BankState): String {
    val free = state.outlookNow.freeToSpend()
    val days = state.nextIncome ?: return "${free.format(false)} is free to spend. Add your income under Month to see what that means for each day."
    val date = state.outlookNow.date(days).spoken()
    val extra = Cents(free.value / days)
    val usual = state.holding.spending.daily
    return when {
        extra.value < 100 -> "Money comes in on $date. Until then there is nothing to spare on top of your usual ${usual.format(false)} a day."
        usual == Cents.Zero -> "Money comes in on $date. Until then you can spend ${extra.format(false)} a day."
        else -> "Money comes in on $date. Until then you can spend ${extra.format(false)} a day on top of your usual ${usual.format(false)}."
    }
}

/** A remedy as a request to the person, such as "Move €300 from Reserve". */
internal fun words(remedy: Remedy): String = when (remedy) {
    is Remedy.Move -> "Move ${remedy.amount.format(false)} from ${remedy.from.name}"
    is Remedy.SpendLess -> "Spend ${remedy.percent}% less, ${remedy.daily.format(false)} on a usual day"
    is Remedy.Shift -> "Have ${remedy.item.label} collected on the ${monthDay(remedy.dayOfMonth)}"
}

/** The furthest goal lies a year ahead, because that is as far as goals are simulated. */
private const val GOAL_MONTHS = 12

/** What the person is saving for on the selected account, and how likely each goal is. */
@Composable
fun Goals(state: BankState) {
    Title("Goals")
    val goals = state.holding.goals.sortedBy { it.by }
    if (goals.isEmpty()) Small("Name an amount and a day. The app tells you how many of 100 futures get there.", Modifier.padding(top = 10.dp))
    for (goal in goals) key(goal) { GoalCard(state, goal) }
    key(state.selected, state.showsOwn, goals.size) {
        var label by remember { mutableStateOf("") }
        var target by remember { mutableStateOf<Cents?>(Cents.Zero) }
        var months by remember { mutableIntStateOf(GOAL_MONTHS / 2) }
        val by = state.today.plus(months, DateTimeUnit.MONTH)
        val ready = label.isNotBlank() && (target ?: Cents.Zero) > Cents.Zero
        fun add() { target?.let { if (ready) state.addGoal(Goal(label.trim(), it, by)) } }
        Title("New goal", Modifier.padding(top = 32.dp))
        Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(12.dp)) {
            Field("What for", label, { label = it }, Modifier.weight(1f), hint = "A bike, say", onDone = { add() })
            MoneyField("Have on ${state.selected.name}", target, { target = it }, Modifier.weight(1f), onDone = { add() })
        }
        Setting("By") { BasicText(by.inFull(), style = LocalType.current.title(24.sp)) }
        StepSlider(months - 1, GOAL_MONTHS - 1, "Months until the goal", by.inFull(), { months = it + 1 })
        Buttons { Pill("Add goal", { add() }, primary = true, enabled = ready) }
    }
}

/**
 * One goal: its odds as a sentence and as a bar, and what would make it sure enough. Once its day has come, it
 * says whether it was reached.
 */
@Composable
private fun GoalCard(state: BankState, goal: Goal) {
    val type = LocalType.current
    // Worked out again only when something it depends on has changed, because it simulates a year.
    val reach = remember(goal, state.expected, state.balance, state.today) { state.reach(goal) }
    if (reach == null) {
        val held = state.bank.ledger.balance(state.selected, on = goal.by)
        Line(goal.label, "${if (held >= goal.target) "Reached" else "Missed"} on ${goal.by.inFull()}, with ${held.format(false)}", goal.target.format(false)) {
            Pill("Remove goal", { state.removeGoal(goal) })
        }
        return
    }
    Line(
        goal.label, "In ${outOf100(reach.odds)} of 100 futures it is there by ${goal.by.inFull()}. Most likely there will be ${reach.likely.format(false)}.",
        goal.target.format(false),
    )
    Canvas(Modifier.fillMaxWidth().padding(top = 10.dp).height(10.dp)) {
        val y = center.y
        val thick = size.height
        val first = Offset(thick / 2, y)
        drawLine(Palette.Track, first, Offset(size.width - thick / 2, y), thick, StrokeCap.Round)
        if (reach.odds > 0) drawLine(Palette.Cream, first, Offset(thick / 2 + (size.width - thick) * reach.odds.toFloat(), y), thick, StrokeCap.Round)
    }
    val sure = (Reach.SURE * 100).toInt()
    BasicText(
        if (reach.missing == Cents.Zero) "On its way: at least $sure of 100 futures get there."
        else "Put ${reach.perMonth.format(false)} more aside each month and it is $sure of 100.",
        Modifier.padding(top = 10.dp), type.body(),
    )
    val giver = state.helper
    Buttons {
        if (reach.missing > Cents.Zero && giver != null) {
            Pill("Move that from ${giver.name} every month", { state.saveFor(goal, giver, reach.perMonth) })
        }
        Pill("Remove goal", { state.removeGoal(goal) })
    }
}

/** A date with its year, such as "5 January 2027". */
fun LocalDate.inFull() = "${spoken()} $year"
