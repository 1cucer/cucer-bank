/*
 * The Today tab: what can be spent, what to watch out for, and the goals.
 */
package com.cucer.bank

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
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
    Title(say("Daily Allowance"))
    BasicText(allowance(state), Modifier.padding(top = 10.dp), type.body(18.sp))

    if (danger == null) {
        BasicText(
            say("No danger in sight. {0} stays above zero in at least {1} of 100 futures until {2}, if you make no large payment.", state.selected.name, ((1 - Outlook.ACCEPTED_RISK) * 100).toInt(), outlook.date(outlook.days).spoken()),
            Modifier.padding(top = 14.dp), type.body(),
        )
    } else {
        Title(say("Risk Notice"), Modifier.padding(top = 28.dp))
        BasicText(
            if (danger.day == 0) say("{0} of 100 futures of {1} fall below zero, and it starts today.", outOf100(danger.risk), state.selected.name)
            else say("{0} of 100 futures of {1} fall below zero, and it starts around {2}.", outOf100(danger.risk), state.selected.name, outlook.date(danger.day).spoken()),
            Modifier.padding(top = 10.dp), type.body(),
        )
        if (danger.remedies.isEmpty()) Small(say("No single step makes a real difference. Look at income and bills in the Treasury."), Modifier.padding(top = 10.dp))
        for (remedy in danger.remedies) {
            Line(words(remedy), say("Then {0} of 100 futures fall below zero.", outOf100(remedy.risk)), "") {
                // Only a move of money can be done from here. The others change the plan, and the rest is up to the person.
                Pill(if (remedy is Remedy.Move) say("Move it") else say("Put it in my plan"), { state.apply(remedy) })
            }
        }
    }

    val habits = state.habits
    val changes = habits?.priceChanges.orEmpty().filter { it.since.daysUntil(state.today) <= NEWS_DAYS }
    if (changes.isNotEmpty()) Heading(say("Price Watch"), say("Bills that cost more or less than before."), Modifier.padding(top = 28.dp))
    for (change in changes) {
        val more = change.now - change.before
        Line(
            change.label, say("{0} before, {1} since {2}", change.before.format(), change.now.format(), change.since.spoken()),
            (if (more > Cents.Zero) "+" else "") + more.format() + " " + if (change.every == 1) say("a month") else say("each time"),
        )
    }
    if (habits != null && habits.to.daysUntil(state.today) > STALE_DAYS) {
        BasicText(say("Your last statement ends on {0}. Add a newer one in the Audit Office to keep the forecast honest.", habits.to.spoken()), Modifier.padding(top = 24.dp), type.body())
    }
    Buttons { Pill(say("Undo"), state::undo, enabled = state.canUndo) }
}

/**
 * What can be spent each day until money comes in. Paying a little every day is never riskier than paying it
 * all today, so dividing the free amount by the days left keeps the promise of "Free capital".
 */
private fun allowance(state: BankState): String {
    val free = state.outlookNow.freeToSpend()
    val days = state.nextIncome ?: return say("{0} is free to spend. Add your income in the Treasury to see what that means for each day.", free.format(false))
    val date = state.outlookNow.date(days).spoken()
    val extra = Cents(free.value / days)
    val usual = state.holding.spending.daily
    return when {
        extra.value < 100 -> say("Money comes in on {0}. Until then there is nothing to spare on top of your usual {1} a day.", date, usual.format(false))
        usual == Cents.Zero -> say("Money comes in on {0}. Until then you can spend {1} a day.", date, extra.format(false))
        else -> say("Money comes in on {0}. Until then you can spend {1} a day on top of your usual {2}.", date, extra.format(false), usual.format(false))
    }
}

/** A remedy as a request to the person, such as "Move €300 from Reserve". */
internal fun words(remedy: Remedy): String = when (remedy) {
    is Remedy.Move -> say("Move {0} from {1}", remedy.amount.format(false), remedy.from.name)
    is Remedy.SpendLess -> say("Spend {0}% less, {1} on a usual day", remedy.percent, remedy.daily.format(false))
    is Remedy.Shift -> say("Have {0} collected on the {1} of the month", remedy.item.label, ordinal(remedy.dayOfMonth))
}

/** The furthest goal lies a year ahead, because that is as far as goals are simulated. */
private const val GOAL_MONTHS = 12

/** What the person is saving for on the selected account, and how likely each goal is. */
@Composable
fun Goals(state: BankState) {
    val goals = state.holding.goals.sortedBy { it.by }
    if (goals.isEmpty()) Small(say("Name an amount and a day. The app tells you how many of 100 futures get there."), Modifier.padding(top = 10.dp))
    for (goal in goals) key(goal) { GoalCard(state, goal) }
    key(state.selected, state.showsOwn, goals.size) {
        var label by remember { mutableStateOf("") }
        var target by remember { mutableStateOf<Cents?>(Cents.Zero) }
        var months by remember { mutableIntStateOf(GOAL_MONTHS / 2) }
        val by = state.today.plus(months, DateTimeUnit.MONTH)
        val ready = label.isNotBlank() && (target ?: Cents.Zero) > Cents.Zero
        fun add() { target?.let { if (ready) state.addGoal(Goal(label.trim(), it, by)) } }
        Title(say("New goal"), Modifier.padding(top = 32.dp))
        Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(12.dp)) {
            Field(say("What for"), label, { label = it }, Modifier.weight(1f), hint = say("A bike, say"), onDone = { add() })
            MoneyField(say("Have on {0}", state.selected.name), target, { target = it }, Modifier.weight(1f), onDone = { add() })
        }
        Setting(say("By")) { BasicText(by.inFull(), style = LocalType.current.title(24.sp)) }
        StepSlider(months - 1, GOAL_MONTHS - 1, say("Months until the goal"), by.inFull(), { months = it + 1 })
        Buttons { Pill(say("Add goal"), { add() }, primary = true, enabled = ready) }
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
        Line(goal.label, if (held >= goal.target) say("Reached on {0}, with {1}", goal.by.inFull(), held.format(false)) else say("Missed on {0}, with {1}", goal.by.inFull(), held.format(false)), goal.target.format(false)) {
            Pill(say("Remove goal"), { state.removeGoal(goal) })
        }
        return
    }
    Line(
        goal.label, say("In {0} of 100 futures it is there by {1}. Most likely there will be {2}.", outOf100(reach.odds), goal.by.inFull(), reach.likely.format(false)),
        goal.target.format(false),
    )
    Bar(reach.odds.toFloat(), Modifier.padding(top = 10.dp))
    val sure = (Reach.SURE * 100).toInt()
    BasicText(
        if (reach.missing == Cents.Zero) say("On its way: at least {0} of 100 futures get there.", sure)
        else say("Put {0} more aside each month and it is {1} of 100.", reach.perMonth.format(false), sure),
        Modifier.padding(top = 10.dp), type.body(),
    )
    val giver = state.helper
    Buttons {
        if (reach.missing > Cents.Zero && giver != null) {
            Pill(say("Move that from {0} every month", giver.name), { state.saveFor(goal, giver, reach.perMonth) })
        }
        Pill(say("Remove goal"), { state.removeGoal(goal) })
    }
}

/** A date with its year, such as "5 January 2027". */
fun LocalDate.inFull() = "${spoken()} $year"
