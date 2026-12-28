/*
 * The lock in front of the figures: when it closes, who may open it, and the screen that is shown meanwhile.
 */
package com.cucer.bank

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.launch

/**
 * Decides whether the figures may be shown.
 *
 * It keeps curious eyes out of an app on an unlocked phone. It does not encrypt anything itself; the [SealedVault]
 * does that, whether the lock is on or off.
 */
@Stable
class Lock(private val device: Device) {
    /** What the device calls its lock, such as "Face ID". Null when it has none that the app can use. */
    val label: String? get() = device.lock?.label

    /** Whether the person wants the app locked. It is saved, so that a restart does not open the app. */
    var isOn by mutableStateOf(device.lock != null && read())
        private set
    /** Whether the figures may be shown right now. */
    var isOpen by mutableStateOf(!isOn)
        private set
    /**
     * True while the system asks for the owner. That question can push the app into the background, which must
     * not count as leaving it.
     */
    private var asking = false
    /** True once the app has asked by itself since it was last closed. */
    private var greeted = false

    init { device.lock?.cover(isOn) }

    /** Asks the owner to show who they are. A second request while the first is open changes nothing. */
    suspend fun open() {
        val lock = device.lock ?: return
        if (isOpen || asking) return
        asking = true
        try {
            // Without any device lock nobody could ever get in again. Removing it takes the owner's code, so
            // whoever holds the phone now has already proved to be the owner.
            isOpen = lock.ask() != ScreenLock.Answer.No
        } finally {
            asking = false
        }
    }

    /**
     * Asks by itself, but only once after each [close]. The question of the system covers the app for a moment,
     * so somebody who says no returns to the app, and would otherwise be asked again without end.
     */
    suspend fun greet() {
        if (greeted) return
        greeted = true
        open()
    }

    /** Hides the figures again. Called when the app leaves the screen. */
    fun close() {
        if (!isOn || asking) return
        isOpen = false
        greeted = false
    }

    /** Turns the lock on or off. Both need the owner, or a stranger could lock them out or let others in. */
    suspend fun turn(on: Boolean) {
        val lock = device.lock ?: return
        if (asking) return
        asking = true
        try {
            val answer = lock.ask()
            // Turning it on needs a lock that works. When the device has lost its own, turning this one off is all that is left.
            if (answer == ScreenLock.Answer.No || on && answer != ScreenLock.Answer.Yes) return
            device.vault.write(NAME, if (on) ON else "off")
            isOn = on
            lock.cover(on)
        } catch (_: Exception) {
            // The device refused to save, so the lock stays as it was.
        } finally {
            asking = false
        }
    }

    /**
     * Whether the lock was on last time. A device that cannot say so counts as off, because it could not have
     * saved the setting.
     */
    private fun read(): Boolean = try { device.vault.read(NAME) == ON } catch (_: Exception) { false }

    private companion object {
        /** The name under which the setting is kept. */
        const val NAME = "lock"
        /** The text that means "locked". Any other text means that it is not. */
        const val ON = "on"
    }
}

/** Turns the lock on and off. Only shown on a device that can recognise its owner. */
@Composable
fun LockSetting(lock: Lock) {
    val label = lock.label ?: return
    val scope = rememberCoroutineScope()
    Heading(say("Discretion"), say("Hide your figures behind a lock."), Modifier.padding(top = 36.dp))
    Setting(say("Open the app with {0}", say(label))) {
        Chip(if (lock.isOn) say("On") else say("Off"), { scope.launch { lock.turn(!lock.isOn) } })
    }
    Small(say("It hides your figures from other people who use this device. It locks again whenever you leave the app."), Modifier.padding(top = 8.dp))
}

/** Shown in the place of the figures while the app is locked. It asks once by itself, and again on a press. */
@Composable
fun LockedScreen(lock: Lock) {
    val scope = rememberCoroutineScope()
    val type = LocalType.current
    // Not before the app is in front again: a question asked in the background is never seen.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scope.launch { lock.greet() } }
    Column(Modifier.fillMaxSize().background(Palette.Red).padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        BasicText("Cucer Bank", style = type.title(44.sp))
        BasicText(say("Locked"), Modifier.padding(top = 8.dp, bottom = 24.dp), type.body())
        Chip(say("Open with {0}", say(lock.label.orEmpty())), { scope.launch { lock.open() } }, look = Look.OnRed, selected = null)
    }
}
