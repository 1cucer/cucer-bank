/*
 * The Month tab: an average month on a scale, the usual daily spending, and the income and bills behind it.
 */
package com.cucer.bank

import kotlinx.datetime.number
import kotlinx.datetime.Month
import kotlinx.datetime.LocalDate
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.MonthlyBalance
import com.cucer.bank.engine.Recurring
import com.cucer.bank.engine.euros
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// The slider goes from 0 to 200 euros a day.
private const val DAILY_STEPS = 200 // One euro each.

/** An average month on a scale: income on one side, bills and daily spending on the other. */
@Composable
fun MonthlyScale(state: BankState) {
    val type = LocalType.current
    val month = state.expected.month
    val spending = state.holding.spending
    Heading(say("Cash Flow"), say("An average month."))
    Scales(month)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        for ((label, amount) in listOf(say("Comes in") to month.income, say("Goes out") to month.out)) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                BasicText(label, style = type.body())
                BasicText(type.money(amount), style = type.title(28.sp))
            }
        }
    }
    BasicText(
        when {
            month.income == Cents.Zero && month.out == Cents.Zero -> say("Nothing on the scale yet. Add your income and your bills.")
            month.left > Cents.Zero && month.saved > Cents.Zero ->
                say("About {0} is not spent each month. You put {1} of it aside.", month.left.format(false), month.saved.format(false))
            month.left > Cents.Zero -> say("About {0} stays with you each month.", month.left.format(false))
            month.left < Cents.Zero -> say("About {0} more goes out than comes in each month.", (-month.left).format(false))
            else -> say("What comes in goes out again. Nothing stays.")
        },
        Modifier.padding(top = 18.dp), type.body(18.sp),
    )
    Setting(say("Usual spending on a day")) { BasicText(type.money(spending.daily), style = type.title(24.sp)) }
    StepSlider(
        (spending.daily.value / 100).coerceAtMost(DAILY_STEPS.toLong()).toInt(), DAILY_STEPS, say("Usual spending on a day"), spending.daily.format(false),
        { state.setSpending(spending.copy(daily = it.euros)) },
    )
    if (spending.rhythm != null) {
        Small(say("Learned from your statements: the days in the simulation are days you really had, large costs included."), Modifier.padding(top = 8.dp))
    } else Setting(say("Rare surprises, €150 to €500")) {
        Chip(if (spending.surprises) say("On") else say("Off"), { state.setSpending(spending.copy(surprises = !spending.surprises)) })
    }
    Small(
        say("Food, transport, going out: everything that is not a regular bill. Bills are {0} of what goes out, daily spending and surprises {1}.", month.bills.format(false), month.spending.format(false)),
        Modifier.padding(top = 8.dp),
    )
    Buttons { Pill(say("Undo"), state::undo, enabled = state.canUndo) }
}

/**
 * The scale itself. The area of each weight follows its amount, and the beam leans to the heavier side,
 * so the answer can be seen before any figure is read.
 */
@Composable
private fun Scales(month: MonthlyBalance) {
    val lean by animateFloatAsState(month.lean.toFloat(), tween(500))
    val most = maxOf(month.income, month.out).value.coerceAtLeast(1).toFloat()
    val income by animateFloatAsState(sqrt(month.income.value / most), tween(500))
    val out by animateFloatAsState(sqrt(month.out.value / most), tween(500))
    Canvas(
        Modifier.fillMaxWidth().height(170.dp).semantics {
            contentDescription = say("A scale: {0} comes in, {1} goes out", month.income.format(false), month.out.format(false))
        },
    ) {
        val line = 3.dp.toPx()
        val pivot = Offset(center.x, size.height * 0.62f)
        val arm = size.width * 0.25f
        // A lean of 1 is a full tip. The square root makes a small surplus visible without exaggerating a large one.
        val angle = (if (lean < 0) 1 else -1) * sqrt(kotlin.math.abs(lean)) * MAX_TILT
        val reach = Offset(cos(angle) * arm, sin(angle) * arm)
        // Positive y points down: with more income the left end, where income lies, must sink.
        val left = pivot - reach
        val right = pivot + reach
        drawPath(
            Path().apply {
                moveTo(pivot.x, pivot.y)
                lineTo(pivot.x - 20.dp.toPx(), size.height - 14.dp.toPx())
                lineTo(pivot.x + 20.dp.toPx(), size.height - 14.dp.toPx())
                close()
            },
            Palette.Track,
        )
        drawLine(Palette.Cream, left, right, line, StrokeCap.Round)
        val largest = 40.dp.toPx()
        for ((end, share, color) in listOf(Triple(left, income, Palette.Cream), Triple(right, out, Palette.Red))) {
            val radius = largest * share
            if (radius > 0) drawCircle(color, radius, end - Offset(0f, radius + line / 2))
        }
        drawCircle(Palette.Cream, 5.dp.toPx(), pivot)
    }
}

/** The beam never tips further than 20 degrees. */
private const val MAX_TILT = (PI / 9).toFloat()

/** Income and bills that come back every month or less often, each of which can be changed or removed. */
@Composable
fun MonthlyItems(state: BankState) {
    // Another account means another list, so an item half edited must not travel along.
    key(state.selected, state.showsOwn) {
        var editing by remember { mutableStateOf<Recurring?>(null) }
        Heading(say("Standing Commitments"), say("Income and bills that come back."))
        for (item in state.holding.recurring.sortedBy { it.dayOfMonth }) {
            Line(item.label, item.spoken(state.today) + (item.until?.let { ", " + say("until {0}", it.inFull()) } ?: ""), (if (item.amount > Cents.Zero) "+" else "") + item.amount.format()) {
                Pill(say("Change"), { editing = item })
                Pill(say("Remove"), { state.removeRecurring(item); if (editing == item) editing = null })
            }
        }
        key(editing) { ItemForm(editing, state.today, { editing = null }, { state.putRecurring(editing, it); editing = null }) }
    }
}

/**
 * The form for one income or bill. It is empty for a new item and filled in for [old]. The button works only
 * once name, amount and day all make sense.
 */
@Composable
private fun ItemForm(old: Recurring?, today: LocalDate, onCancel: () -> Unit, onSave: (Recurring) -> Unit) {
    var label by remember { mutableStateOf(old?.label ?: "") }
    var amount by remember { mutableStateOf<Cents?>(old?.amount?.let { if (it < Cents.Zero) -it else it } ?: Cents.Zero) }
    var comesIn by remember { mutableStateOf(old != null && old.amount > Cents.Zero) }
    var day by remember { mutableStateOf(old?.dayOfMonth?.toString() ?: "1") }
    var every by remember { mutableIntStateOf(old?.every ?: 1) }
    // For a rarer item, the month in which it comes next. Any month of its rhythm would do; this one is what people know.
    var month by remember { mutableIntStateOf((if (old != null && old.every > 1) old.next(today) else today).month.number) }
    // Counts the items added, so that the form can empty itself after each one.
    var round by remember { mutableStateOf(0) }

    /** The item as the form describes it right now, or null while something is missing. */
    fun item(): Recurring? {
        val dayOfMonth = day.toIntOrNull()?.takeIf { it in 1..31 } ?: return null
        val money = amount?.takeIf { it > Cents.Zero } ?: return null
        return if (label.isBlank()) null else Recurring(dayOfMonth, label.trim(), if (comesIn) money else -money, every, if (every == 1) 1 else month).let { item ->
            // A loan keeps its end and its interest when its name, day or amount is corrected.
            if (old?.until == null || comesIn || old.every != every) item else item.copy(until = old.until, interest = old.interest).onDay(dayOfMonth)
        }
    }

    fun save() {
        onSave(item() ?: return)
        label = ""
        amount = Cents.Zero
        round++
    }

    Title(if (old == null) say("Add income or a bill") else say("Change {0}", old.label), Modifier.padding(top = 32.dp))
    Choices(listOf(true, false), comesIn, { if (it) say("Comes in") else say("Goes out") }, { comesIn = it })
    Choices(Recurring.RHYTHMS, every, ::rhythm, { every = it })
    Field(say("Name"), label, { label = it }, Modifier.padding(top = 14.dp), hint = if (comesIn) say("e.g. Salary") else say("e.g. Rent"))
    Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
        key(round) { MoneyField(say("Amount"), amount, { amount = it }, Modifier.weight(1.4f), onDone = { save() }) }
        Field(say("Day, 1 to 31"), day, { day = it.filter(Char::isDigit).take(2) }, Modifier.weight(1f), keyboard = KeyboardType.Number, onDone = { save() })
    }
    if (every > 1) {
        Small(say("In which month does it come next?"), Modifier.padding(top = 14.dp))
        Choices((1..12).toList(), month, { Month(it).name.take(3).lowercase().replaceFirstChar(Char::uppercase) }, { month = it })
    }
    Buttons {
        Pill(if (old == null) say("Add") else say("Save"), { save() }, primary = true, enabled = item() != null)
        if (old != null) Pill(say("Cancel"), onCancel)
    }
}
