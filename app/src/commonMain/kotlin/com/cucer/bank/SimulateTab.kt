/*
 * The Simulate tab: trying a payment before making it, and trying a different income, other bills or other
 * spending.
 */
package com.cucer.bank

import com.cucer.bank.engine.Demo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Outlook
import com.cucer.bank.engine.Shock
import com.cucer.bank.engine.Shocks
import com.cucer.bank.engine.WhatIf
import com.cucer.bank.engine.euros

/** One step of the payment slider. */
private val AmountStep = 10.euros
/** The slider ends at 2,500 euros. A larger amount can be typed. */
private const val AMOUNT_STEPS = 250

/** Try a payment: how much, on which day, and what it does to the futures. Then make it, or do not. */
@Composable
fun Payment(state: BankState) {
    val type = LocalType.current
    val outlook = state.outlook
    val words = verdict(outlook, state.amount, state.day, state.risk, state.betterDay, state.parts)
    val day = if (state.day == 0) say("Today") else outlook.date(state.day).spoken()
    val amount = state.amount.format(decimals = state.amount.value % 100 != 0L)
    BasicText(
        buildAnnotatedString {
            if (state.whatIf.isOn) append(say("What if") + ": ")
            append(words.before)
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(words.strong) }
            append(words.after)
        },
        // Room for three lines, so that the sliders stay under the finger while the sentence changes.
        Modifier.heightIn(min = 78.dp).semantics { liveRegion = LiveRegionMode.Polite },
        type.body(18.sp),
    )
    Setting(say("Payment")) {
        if (state.amount == Cents.Zero) BasicText(say("None"), style = type.title(24.sp))
        else BasicText(type.money(state.amount, decimals = state.amount.value % 100 != 0L), style = type.title(24.sp))
    }
    StepSlider(
        (state.amount.value / AmountStep.value).coerceAtMost(AMOUNT_STEPS.toLong()).toInt(), AMOUNT_STEPS, say("Payment"), amount,
        { state.tryAmount(Cents(it * AmountStep.value)) },
    )
    Setting(say("Day, or drag the sun")) { BasicText(day, style = type.title(24.sp)) }
    StepSlider(state.day, outlook.lastDay, say("Payment day"), day, state::tryDay)

    if (state.riskByParts.isNotEmpty()) {
        Setting(say("At once or in monthly parts")) {}
        // Each choice carries its own answer, so that nobody has to try them one by one.
        Choices(BankState.PARTS.toList(), state.parts.takeIf { state.day == 0 }, { parts ->
            (if (parts == 1) say("At once") else say("{0} parts", parts)) + ": " + outOf100(state.riskByParts.getValue(parts))
        }, state::tryParts)
        Small(say("The number is how many of 100 futures fall below zero when the first part is paid today."), Modifier.padding(top = 8.dp))
    }

    if (state.asksToConfirm) {
        BasicText(
            say("Below zero in {0} of 100 futures. Sure?", outOf100(state.risk)),
            Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Assertive }, type.body(weight = FontWeight.SemiBold),
        )
    }
    Buttons {
        val first = state.firstPart.format(decimals = state.firstPart.value % 100 != 0L)
        if (state.asksToConfirm) {
            Pill(when {
                state.parts > 1 -> say("Pay in {0} parts anyway", state.parts)
                state.day == 0 -> say("Pay {0} anyway", amount)
                else -> say("Schedule {0} anyway", amount)
            }, state::commit, primary = true)
            Pill(say("Cancel"), state::cancelConfirm)
        } else {
            Pill(
                when {
                    state.amount == Cents.Zero -> say("Set an amount")
                    state.day > 0 -> say("Schedule for {0}", day)
                    state.canCommit -> if (state.parts == 1) say("Pay {0} now", amount) else say("Pay {0} now, {1} more later", first, state.parts - 1)
                    else -> say("Not enough today")
                },
                state::commit, primary = true, enabled = state.canCommit,
            )
        }
        state.betterDay?.let { better -> Pill(say("Try {0}", outlook.date(better).spoken()), { state.tryDay(better) }) }
        state.helper?.let { Pill(say("Move {0} from {1}", BankState.TopUp.format(decimals = false), it.name), state::topUp) }
        Pill(say("Undo"), state::undo, enabled = state.canUndo)
    }
    Row(Modifier.padding(top = 18.dp), Arrangement.spacedBy(12.dp)) {
        MoneyField(say("Exact amount"), state.amount, { it?.let { typed -> state.tryAmount(typed) } }, Modifier.weight(1f))
        Field(say("What for"), state.label, state::name, Modifier.weight(1f), hint = say("Payment"))
    }
    if (!state.showsOwn) Buttons {
        for (idea in Demo.ideas) Pill("${idea.label}, ${idea.amount.format(decimals = false)}", { state.tryAmount(idea.amount, idea.label) })
    }
}

/** Ready-made questions. Each one replaces the whole what-if, so the answer is about that question alone. */
private val questions = listOf(
    "Income stops" to WhatIf(income = -100),
    "A raise of 10%" to WhatIf(income = 10),
    "Bills go up 15%" to WhatIf(bills = 15),
    "I spend 25% less" to WhatIf(spending = -25),
)
/** One step of a what-if slider, in percent. */
private const val PERCENT_STEP = 5
/** The lowest what-if: nothing is left of it. */
private const val LOWEST_PERCENT = -100
private const val PERCENT_STEPS = 40 // From -100% to +100%.

/** Try a different life: more or less income, bills and spending, next to the plan as it is now. */
@Composable
fun WhatIfPanel(state: BankState) {
    val type = LocalType.current
    val now = state.outlookNow
    val then = state.outlookThen
    val whatIf = state.whatIf
    Heading(say("Stress Test"), say("What if your income, bills or spending changed? Try it here."))
    if (state.expected.recurring.isEmpty() && state.holding.spending.daily == Cents.Zero) {
        Small(say("Nothing regular happens on {0} yet. Add income, bills or daily spending in the Treasury.", state.selected.name), Modifier.padding(top = 10.dp))
        return
    }
    Choices(questions, questions.find { it.second == whatIf }, { say(it.first) }, { state.tryWhatIf(it.second) })
    @Composable
    // One slider of the what-if. It changes its own share and leaves the other two alone.
    fun percent(label: String, value: Int, set: (Int) -> WhatIf) {
        Setting(label) { BasicText(change(value), style = type.body(18.sp)) }
        StepSlider((value - LOWEST_PERCENT) / PERCENT_STEP, PERCENT_STEPS, label, change(value), {
            state.tryWhatIf(set(LOWEST_PERCENT + it * PERCENT_STEP))
        })
    }
    percent(say("Income"), whatIf.income) { whatIf.copy(income = it) }
    percent(say("Bills"), whatIf.bills) { whatIf.copy(bills = it) }
    percent(say("Daily spending"), whatIf.spending) { whatIf.copy(spending = it) }

    @Composable
    // One line of the comparison: what is measured, the plan as it is, and the plan under the what-if.
    fun row(label: String, first: String, second: String, weight: FontWeight = FontWeight.Normal) =
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(12.dp)) {
            BasicText(label, Modifier.weight(1.5f), type.body(15.sp, Palette.Muted))
            BasicText(first, Modifier.weight(1f), type.body(15.sp))
            BasicText(second, Modifier.weight(1f), type.body(15.sp, weight = weight))
        }
    fun Outlook.futures() = say("{0} of 100", outOf100(risk(state.trial)))
    fun Outlook.end() = (band(days).middle - state.amount).format(decimals = false)
    row("", say("Now"), if (whatIf.isOn) say("What if") else "")
    row(say("Fall below zero"), now.futures(), if (whatIf.isOn) then.futures() else "", FontWeight.SemiBold)
    row(say("Free capital"), now.freeToSpend().format(false), if (whatIf.isOn) then.freeToSpend().format(false) else "", FontWeight.SemiBold)
    row(say("Likely on {0}", now.date(now.days).spoken()), now.end(), if (whatIf.isOn) then.end() else "", FontWeight.SemiBold)
    Buttons { Pill(say("Back to now"), { state.tryWhatIf(WhatIf.None) }, enabled = whatIf.isOn) }
    Small(say("Both columns include the payment you are trying, and use the same simulated luck. A what-if never changes your plan."), Modifier.padding(top = 12.dp))
}

/** What each shock is called on the screen. */
private fun words(shock: Shock) = when (shock) {
    Shock.LatePay -> say("Your next pay comes a month late")
    Shock.LostPay -> say("Your next pay never comes")
    Shock.SuddenBill -> say("A sudden bill of {0}", Shocks.SUDDEN_BILL.format(decimals = false))
    Shock.DearerLife -> say("Bills and daily spending cost {0}% more", Shocks.DEARER)
}

/** What the account withstands, one line for each shock, and how long it lasts without any income. */
@Composable
fun Endurance(state: BankState) {
    if (state.expected.recurring.isEmpty() && state.holding.spending.daily == Cents.Zero) return
    val shocks = state.shocks
    Heading(say("Endurance"), say("What if something goes wrong? Each case is tried alone, on your plan as it is now."), Modifier.padding(top = 36.dp))
    BasicText(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(say("Your account withstands {0} of {1}.", shocks.withstood.size, shocks.risks.size)) }
            append(" ")
            append(shocks.lastsUntil?.let { say("If no money came in any more, it would last until about {0}.", state.outlookNow.date(it).spoken()) }
                ?: say("Even if no money came in any more, it would last beyond {0}.", state.outlookNow.date(state.outlookNow.days).spoken()))
        },
        Modifier.padding(top = 14.dp), LocalType.current.body(18.sp),
    )
    for ((shock, risk) in shocks.risks) {
        Line(words(shock), if (shock in shocks.withstood) say("Withstood") else say("Not withstood"), say("{0} of 100", outOf100(risk)))
    }
    Small(say("The number is how many of 100 futures fall below zero. Up to 3 count as withstood."), Modifier.padding(top = 12.dp))
}
