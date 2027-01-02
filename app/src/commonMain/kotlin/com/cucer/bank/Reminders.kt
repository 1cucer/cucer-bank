package com.cucer.bank

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Danger
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** A notification for the morning of the day [on]. It can be read on a locked screen, so it never contains an amount. */
data class Note(val on: LocalDate, val title: String, val text: String)

/**
 * Notifications that the device shows by itself on the chosen day, even when the app is closed. No server takes part.
 *
 * Phones offer this. A computer or a browser would need the app to be open, so there the app asks on Today instead.
 */
interface Reminders {
    /** Asks the person for permission when that is still needed. Gives the answer. */
    suspend fun allow(): Boolean

    /** Puts [notes] in the place of everything that was planned before. */
    fun plan(notes: List<Note>)
}

/** What a notification can be about. The person chooses among them. */
enum class Notice(val title: String) {
    Balance("Ask for my balance once a week"),
    Danger("Warn me before an account runs low"),
    Bills("Tell me the day before a bill"),
    Goals("Tell me when the day of a goal comes"),
}

/** How many of the weekly questions are planned ahead. After that somebody who never answers is left alone. */
private const val WEEKS_AHEAD = 3
/** So many days before money may run out, there is still time to do something. */
private const val WARNING_DAYS = 3
/** So many accounts can be warned about at once. */
private const val MOST_WARNINGS = 5
/** Bills are announced this far ahead. Opening the app in the meantime plans the next ones. */
private const val BILL_DAYS = 35
/** So many bills and goals are announced. With the rest this stays below what a phone keeps ready. */
private const val MOST_BILLS = 15
private const val MOST_GOALS = 5

/**
 * What is worth a notification as the figures stand, for the kinds that are [wanted]. All of the person's own accounts
 * are looked at, whichever is open and even while the demo is shown. The demo itself never sends any.
 */
fun notesFor(state: BankState, wanted: Set<Notice> = Notice.entries.toSet()): List<Note> {
    val bank = state.ownBank ?: return emptyList()
    if (bank.isEmpty) return emptyList()
    val tomorrow = bank.asOf.plus(1, DateTimeUnit.DAY)
    // The balance that needs a look is one that daily spending moves. Savings stay what they are.
    val checked = bank.holdings.filter { it.spending.daily > Cents.Zero }.mapNotNull { it.checkedOn }.minOrNull()
        ?: bank.holdings.mapNotNull { it.checkedOn }.maxOrNull() ?: bank.asOf
    val questions = if (Notice.Balance !in wanted) emptyList() else (1..WEEKS_AHEAD).map { week ->
        Note(maxOf(tomorrow, checked.plus(week * BankState.CHECK_AFTER_DAYS, DateTimeUnit.DAY)), say("Is your balance still right?"), say("One look at your bank keeps the forecast honest."))
    }.distinctBy { it.on }
    val warnings = if (Notice.Danger !in wanted) emptyList() else bank.accounts.mapNotNull { account -> Danger.of(bank, account)?.let { account to bank.asOf.plus(it.day, DateTimeUnit.DAY) } }.map { (account, date) ->
        Note(maxOf(tomorrow, date.plus(-WARNING_DAYS, DateTimeUnit.DAY)), say("{0} may run low", account.name), say("It could happen around {0}. The app shows what would help.", date.spoken()))
    }
    // From the day after tomorrow on, because the morning before has to lie ahead. Bills of one day share one note.
    val bills = if (Notice.Bills !in wanted) emptyList() else (2..BILL_DAYS).mapNotNull { ahead ->
        val date = bank.asOf.plus(ahead, DateTimeUnit.DAY)
        val due = bank.holdings.flatMap { it.recurring }.filter { it.amount < Cents.Zero && it.fallsOn(date) }
        if (due.isEmpty()) return@mapNotNull null
        val last = due.singleOrNull()?.until == date
        Note(date.plus(-1, DateTimeUnit.DAY), say("Tomorrow: {0}", due.joinToString(", ") { it.label }), if (last) say("It is the last payment. After that you are done with it.") else say("Is there enough on the account?"))
    }
    val goals = if (Notice.Goals !in wanted) emptyList() else bank.holdings.flatMap { it.goals }.filter { it.by >= tomorrow }.sortedBy { it.by }
        .map { Note(it.by, say("Today is the day: {0}", it.label), say("Open the app to see whether you reached it.")) }
    return (questions + warnings.sortedBy { it.on }.take(MOST_WARNINGS) + bills.take(MOST_BILLS) + goals.take(MOST_GOALS)).sortedBy { it.on }
}

/** The setting for notifications, and the plan behind it. */
@Stable
class Nudges(private val device: Device) {
    val isOffered get() = device.reminders != null
    /** Whether the person wants notifications. It is saved. */
    var isOn by mutableStateOf(device.reminders != null && try { device.vault.read(NAME) == "on" } catch (_: Exception) { false })
        private set
    /** True after the system said no. The person then has to allow it in the settings of the device. */
    var wasRefused by mutableStateOf(false)
        private set
    /** True once the person has answered whether the app may send any. It asks by itself only once. */
    private var answered by mutableStateOf(read(ANSWERED) != null)
    /** What the person wants to hear about. */
    var wanted by mutableStateOf(read(WANTED)?.split(',')?.mapNotNullTo(mutableSetOf()) { name -> Notice.entries.find { it.name == name } } ?: Notice.entries.toSet())
        private set

    /**
     * Whether to ask now. Only somebody with figures of their own is asked, because before that there is nothing to
     * send, and a question without a reason is answered with no.
     */
    fun asks(state: BankState) = isOffered && !isOn && !answered && state.showsOwn && !state.needsFigures

    /** The person does not want any. They can still turn them on in the Account Registry. */
    fun decline() { answered = true; write(ANSWERED, "yes") }

    /** Adds a kind of notification or takes it away. */
    fun want(notice: Notice, state: BankState) {
        wanted = if (notice in wanted) wanted - notice else wanted + notice
        write(WANTED, wanted.joinToString(",") { it.name })
        refresh(state)
    }

    /** Takes back every planned notification, because what they were about is gone. */
    fun silence() { device.reminders?.plan(emptyList()) }

    private fun read(name: String): String? = try { device.vault.read(name) } catch (_: Exception) { null }
    private fun write(name: String, text: String) { try { device.vault.write(name, text) } catch (_: Exception) {} }

    /** Turns notifications on or off. Turning them on asks the system first. */
    suspend fun turn(on: Boolean, state: BankState) {
        val reminders = device.reminders ?: return
        wasRefused = on && !reminders.allow()
        decline()
        if (wasRefused) return
        try { device.vault.write(NAME, if (on) "on" else "off") } catch (_: Exception) { return }
        isOn = on
        reminders.plan(if (on) notesFor(state, wanted) else emptyList())
    }

    /** Plans anew after the figures have changed, or a new day has begun. */
    fun refresh(state: BankState) { if (isOn) device.reminders?.plan(notesFor(state, wanted)) }

    private companion object {
        /** The name under which the setting is kept. */
        const val NAME = "reminders"
        const val ANSWERED = "reminders-answered"
        const val WANTED = "reminders-wanted"
    }
}

/**
 * Asks in the app before the system asks. A system lets an app ask only once or twice, so its question comes only
 * after somebody has read what they would get, and said yes.
 */
@Composable
fun NudgeQuestion(nudges: Nudges, state: BankState) {
    if (!nudges.asks(state)) return
    val scope = rememberCoroutineScope()
    Title(say("May the app write to you?"))
    Small(say("The day before a bill, a few days before an account may run low, and once a week to ask for your balance. Never with an amount, because anybody can read a locked screen."), Modifier.padding(top = 8.dp))
    Buttons {
        Pill(say("Yes, notify me"), { scope.launch { nudges.turn(true, state) } }, primary = true)
        Pill(say("Not now"), nudges::decline)
    }
    Spacer(Modifier.height(36.dp))
}

/** Turns notifications on and off, and chooses what they are about. Only shown where the device can show them while the app is closed. */
@Composable
fun NudgeSetting(nudges: Nudges, state: BankState) {
    if (!nudges.isOffered) return
    val scope = rememberCoroutineScope()
    Title(say("Notices"), Modifier.padding(top = 36.dp))
    Setting(say("Remind me")) { Chip(if (nudges.isOn) say("On") else say("Off"), { scope.launch { nudges.turn(!nudges.isOn, state) } }) }
    if (nudges.isOn) for (notice in Notice.entries) Setting(say(notice.title)) {
        Chip(if (notice in nudges.wanted) say("On") else say("Off"), { nudges.want(notice, state) })
    }
    Small(
        if (nudges.wasRefused) say("This device does not allow it yet. Turn notifications on for Cucer Bank in the settings of the device.")
        else say("They can name a bill or an account, but never an amount. Your device sends them itself, and there are none for the demo."),
        Modifier.padding(top = 8.dp),
    )
}
