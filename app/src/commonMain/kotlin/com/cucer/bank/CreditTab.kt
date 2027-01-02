/*
 * The Credit Office: every loan and instalment of the account, when it ends, and what it costs until then.
 */
package com.cucer.bank

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Debt
import com.cucer.bank.engine.Recurring
import com.cucer.bank.engine.endingAfter
import com.cucer.bank.engine.sum

/** What is owed altogether, and each loan with its end. [open] leads to the office where a payment is tried. */
@Composable
fun Debts(state: BankState, open: (Tab) -> Unit) {
    val type = LocalType.current
    val debts = state.debts
    Title(say("What you owe"))
    if (debts.isEmpty()) {
        Small(say("No loans or instalments on {0}. Add one, and the forecast knows the day on which it ends.", state.selected.name), Modifier.padding(top = 10.dp))
        return
    }
    BasicText(type.money(debts.map { it.owed }.sum()), Modifier.padding(top = 8.dp), type.title(56.sp))
    val interest = debts.map { it.interest }.sum()
    BasicText(
        say("{0} a month, and free of debt on {1}.", Cents(debts.sumOf { -it.item.amount.value / it.item.every }).format(false), debts.maxOf { it.ends }.inFull()) +
            if (interest > Cents.Zero) " " + say("Until then it costs about {0} in interest.", interest.format(false)) else "",
        Modifier.padding(top = 8.dp, bottom = 10.dp), type.body(18.sp),
    )
    // The dearest first: money that is left over saves the most there.
    for (debt in debts.sortedByDescending { it.item.interest }) key(debt.item) {
        val item = debt.item
        Line(
            item.label,
            (if (debt.payments == 1) say("The last payment is on {0}.", debt.ends.inFull()) else say("{0} payments of {1}, the last on {2}.", debt.payments, (-item.amount).format(), debt.ends.inFull())) + " " +
                if (debt.interest > Cents.Zero) say("Paid off today, it would save about {0}.", debt.interest.format(false)) else say("No interest, so there is no hurry."),
            debt.owed.format(false),
        ) {
            Pill(say("Try paying it off"), { state.tryAmount(debt.owed, item.label); state.tryDay(0); open(Tab.Simulate) })
            Pill(say("Remove"), { state.removeRecurring(item) })
        }
    }
    Small(say("What is owed is worked out from the payments that are left. Your bank reckons to the day and may ask a fee, so ask it for the exact amount before you pay."), Modifier.padding(top = 14.dp))
    Buttons { Pill(say("Undo"), state::undo, enabled = state.canUndo) }
}

/** The form for one more loan. It becomes a bill like any other, except that it ends. */
@Composable
fun NewDebt(state: BankState) = key(state.selected, state.showsOwn, state.debts.size) {
    var label by remember { mutableStateOf("") }
    var each by remember { mutableStateOf<Cents?>(Cents.Zero) }
    var day by remember { mutableStateOf("1") }
    var left by remember { mutableStateOf("12") }
    var interest by remember { mutableStateOf("") }
    val percent = if (interest.isBlank()) 0.0 else interest.replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..100.0 }
    val count = left.toIntOrNull()?.takeIf { it in 1..Debt.MOST_PAYMENTS }
    val dayOfMonth = day.toIntOrNull()?.takeIf { it in 1..31 }
    fun item(): Recurring? {
        if (label.isBlank() || percent == null || count == null || dayOfMonth == null) return null
        val money = each?.takeIf { it > Cents.Zero } ?: return null
        return Recurring(dayOfMonth, label.trim(), -money, interest = percent).endingAfter(count, state.today)
    }
    fun save() { item()?.let { state.putRecurring(null, it) } }
    Title(say("Add a loan or instalments"))
    Field(say("Name"), label, { label = it }, Modifier.padding(top = 14.dp), hint = say("e.g. Monitor"))
    Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
        MoneyField(say("Each month"), each, { each = it }, Modifier.weight(1.4f), onDone = { save() })
        Field(say("Day, 1 to 31"), day, { day = it.filter(Char::isDigit).take(2) }, Modifier.weight(1f), keyboard = KeyboardType.Number, onDone = { save() })
    }
    Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
        Field(say("Payments left"), left, { left = it.filter(Char::isDigit).take(3) }, Modifier.weight(1f), keyboard = KeyboardType.Number, onDone = { save() })
        Field(say("Interest in % a year"), interest, { interest = it }, Modifier.weight(1f), hint = "0", keyboard = KeyboardType.Decimal, longest = 6, onDone = { save() })
    }
    item()?.let { Debt.of(it, state.today) }?.let {
        BasicText(say("About {0} is still owed, and the last payment is on {1}.", it.owed.format(false), it.ends.inFull()), Modifier.padding(top = 14.dp), LocalType.current.body())
    }
    Buttons { Pill(say("Add"), { save() }, primary = true, enabled = item() != null) }
    Small(say("If it is already among your bills in the Treasury, remove it there, or it counts twice."), Modifier.padding(top = 12.dp))
}
