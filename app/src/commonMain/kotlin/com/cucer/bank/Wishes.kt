/*
 * Two sides of wanting things: the wish list, which says from which day on a wish is within reach, and the limits,
 * which say how much of a month is already spent.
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
import androidx.compose.ui.unit.dp
import com.cucer.bank.engine.Category
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Wish
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** What the person would like to buy, each with the first day on which the account can bear it. */
@Composable
fun WishList(state: BankState, open: (Tab) -> Unit) {
    val outlook = state.outlookNow
    Title(say("Wish List"))
    Small(say("Write it down instead of buying it. The app says from which day on you can have it without running low."), Modifier.padding(top = 6.dp))
    // Worked out once for all of them, and again only when the futures change.
    val days = remember(outlook, state.holding.wishes) { state.holding.wishes.associateWith { outlook.firstGoodDay(it.price) } }
    for ((wish, day) in days.entries.sortedBy { it.value ?: Int.MAX_VALUE }) key(wish) {
        val waited = wish.since.daysUntil(state.today)
        Line(
            wish.label,
            when (day) {
                null -> say("Out of reach until {0}. As a goal it gets a plan.", outlook.date(outlook.lastDay).spoken())
                0 -> say("Within reach today.")
                else -> say("Within reach from {0}.", outlook.date(day).spoken())
            } + if (waited > 0) " " + (if (waited == 1) say("On the list for a day.") else say("On the list for {0} days.", waited)) else "",
            wish.price.format(false),
        ) {
            Pill(say("See it on the sky"), { state.tryAmount(wish.price, wish.label); state.tryDay(day ?: 0); open(Tab.Simulate) })
            Pill(say("Remove"), { state.removeWish(wish) })
        }
    }
    if (days.size > 1) Small(say("Each is reckoned on its own. Buying one moves the others further away."), Modifier.padding(top = 12.dp))
    key(state.selected, state.showsOwn, state.holding.wishes.size) {
        var label by remember { mutableStateOf("") }
        var price by remember { mutableStateOf<Cents?>(Cents.Zero) }
        val wish = price?.takeIf { it > Cents.Zero && label.isNotBlank() }?.let { Wish(label.trim(), it, state.today) }?.takeIf { it !in state.holding.wishes }
        fun add() { wish?.let(state::addWish) }
        Row(Modifier.padding(top = 18.dp), Arrangement.spacedBy(12.dp)) {
            Field(say("I would like"), label, { label = it }, Modifier.weight(1.3f), hint = say("New headphones"), onDone = { add() })
            MoneyField(say("What it costs"), price, { price = it }, Modifier.weight(1f), onDone = { add() })
        }
        Buttons { Pill(say("Put it on the list"), { add() }, primary = true, enabled = wish != null) }
    }
}

/** The last day of the month in which [day] lies. */
private fun lastOfMonth(day: LocalDate) = LocalDate(day.year, day.month, 1).plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)

/** The most the person wants to spend on a category this month, and how much of it is left. */
@Composable
fun Limits(state: BankState) {
    val limits = state.holding.limits
    val spent = remember(state.bank, state.selected) { state.bank.spentInMonth(state.selected, state.today) }
    val daysLeft = state.today.daysUntil(lastOfMonth(state.today)) + 1
    Heading(say("Limits"), say("The most you want to spend on something in a month."), Modifier.padding(top = 36.dp))
    for ((category, limit) in limits.entries.sortedBy { it.key }) key(category) {
        val used = spent[category] ?: Cents.Zero
        val left = limit - used
        Line(
            category.title(),
            when {
                left < Cents.Zero -> say("{0} over the limit, with {1} days to go.", (-left).format(false), daysLeft)
                daysLeft == 1 -> say("{0} left for today.", left.format(false))
                else -> say("{0} left, which is {1} a day until the end of the month.", left.format(false), Cents(left.value / daysLeft).format(false))
            },
            say("{0} of {1}", used.format(false), limit.format(false)),
        )
        Bar((used.value.toFloat() / limit.value).coerceIn(0f, 1f), Modifier.padding(top = 10.dp), over = left < Cents.Zero)
        Buttons { Pill(say("Remove"), { state.setLimit(category, null) }) }
    }
    key(state.selected, state.showsOwn, limits) {
        var category by remember { mutableStateOf((listOf(Category.Food, Category.GoingOut, Category.Shopping) + LIMITED).firstOrNull { it !in limits } ?: Category.Food) }
        var amount by remember { mutableStateOf<Cents?>(Cents.Zero) }
        fun set() { amount?.takeIf { it > Cents.Zero }?.let { state.setLimit(category, it) } }
        Choices(LIMITED, category, { it.title() }, { category = it })
        MoneyField(say("At most each month"), amount, { amount = it }, Modifier.padding(top = 14.dp), onDone = { set() })
        Buttons { Pill(say("Set the limit"), { set() }, primary = true, enabled = (amount ?: Cents.Zero) > Cents.Zero) }
    }
    Small(say("It counts the statements you open, the bills that fell due and what you pay in this app. A card payment counts once it stands in a statement."), Modifier.padding(top = 10.dp))
}

/** Every category that money is really spent on. */
private val LIMITED = Category.entries - Category.Savings
