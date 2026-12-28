package com.cucer.bank

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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

/** How many of the weekly questions are planned ahead. After that somebody who never answers is left alone. */
private const val WEEKS_AHEAD = 3
/** So many days before money may run out, there is still time to do something. */
private const val WARNING_DAYS = 3

/** What is worth a notification as the figures stand. Only the person's own figures are, never the demo. */
fun notesFor(state: BankState): List<Note> {
    if (!state.showsOwn || state.needsFigures) return emptyList()
    val tomorrow = state.today.plus(1, DateTimeUnit.DAY)
    val checked = state.holding.checkedOn ?: state.today
    val questions = (1..WEEKS_AHEAD).map { week ->
        Note(maxOf(tomorrow, checked.plus(week * BankState.CHECK_AFTER_DAYS, DateTimeUnit.DAY)), say("Is your balance still right?"), say("One look at your bank keeps the forecast honest."))
    }.distinctBy { it.on }
    val warning = state.danger?.let { danger ->
        val date = state.outlookNow.date(danger.day)
        Note(maxOf(tomorrow, date.plus(-WARNING_DAYS, DateTimeUnit.DAY)), say("{0} may run low", state.selected.name), say("It could happen around {0}. The app shows what would help.", date.spoken()))
    }
    return (questions + listOfNotNull(warning)).sortedBy { it.on }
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

    /** Turns notifications on or off. Turning them on asks the system first. */
    suspend fun turn(on: Boolean, state: BankState) {
        val reminders = device.reminders ?: return
        wasRefused = on && !reminders.allow()
        if (wasRefused) return
        try { device.vault.write(NAME, if (on) "on" else "off") } catch (_: Exception) { return }
        isOn = on
        reminders.plan(if (on) notesFor(state) else emptyList())
    }

    /** Plans anew after the figures have changed, or a new day has begun. */
    fun refresh(state: BankState) { if (isOn) device.reminders?.plan(notesFor(state)) }

    private companion object {
        /** The name under which the setting is kept. */
        const val NAME = "reminders"
    }
}

/** Turns notifications on and off. Only shown where the device can show them while the app is closed. */
@Composable
fun NudgeSetting(nudges: Nudges, state: BankState) {
    if (!nudges.isOffered) return
    val scope = rememberCoroutineScope()
    Title(say("Notifications"), Modifier.padding(top = 36.dp))
    Setting(say("Remind me")) { Chip(if (nudges.isOn) say("On") else say("Off"), { scope.launch { nudges.turn(!nudges.isOn, state) } }) }
    Small(
        if (nudges.wasRefused) say("This device does not allow it yet. Turn notifications on for Cucer Bank in the settings of the device.")
        else say("Once a week it asks for your balance, and it warns you a few days before your own account may run low. Amounts are never shown. Your device does this itself, and there are none for the demo."),
        Modifier.padding(top = 8.dp),
    )
}
