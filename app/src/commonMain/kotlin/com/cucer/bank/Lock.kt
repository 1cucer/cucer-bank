/*
 * The lock in front of the figures: when it closes and who may open it. The screen shown meanwhile
 * is in Entrance.kt.
 */
package com.cucer.bank

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/**
 * Decides whether the figures may be shown.
 *
 * It keeps curious eyes out of an app on an unlocked phone. It does not encrypt anything itself; the [SealedVault]
 * does that, whether the lock is on or off.
 */
@Stable
class Lock(private val device: Device, private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() }) {
    /** What the device calls its lock, such as "Face ID". Null when it has none that the app can use. */
    val label: String? get() = device.lock?.label

    /** Whether the device's own lock opens the app. It is saved, so that a restart does not open the app. */
    var isOn by mutableStateOf(device.lock != null && text(NAME) == ON)
        private set
    /** The key of six digits, or null when the person has none. */
    private var key by mutableStateOf(readKey())
    val hasKey: Boolean get() = key != null
    /** Whether anything at all stands in front of the figures. */
    val guards: Boolean get() = isOn || hasKey
    /** Whether the figures may be shown right now. */
    var isOpen by mutableStateOf(!guards)
        private set
    /** How the person wants to be greeted at the door. Empty when they did not say. */
    var owner by mutableStateOf(text(OWNER).orEmpty())
        private set
    /** True until the person has been at the entrance once, made a key or chose to do without. */
    var isNew by mutableStateOf(!guards && text(SEEN) == null)
        private set
    /** What the person went back to the entrance for, or null when they only want to come in. */
    var errand by mutableStateOf<Errand?>(null)
        private set
    /** True from the right key until the door has opened, so that the screen can show it opening. */
    private var proven = false
    /**
     * True while the system asks for the owner. That question can push the app into the background, which must
     * not count as leaving it.
     */
    private var asking = false
    /** True once the app has asked by itself since it was last closed. */
    private var greeted = false

    init { device.lock?.cover(guards) }

    /** Asks the owner to show who they are. A second request while the first is open changes nothing. */
    suspend fun open() {
        val lock = device.lock ?: return
        if (isOpen || asking) return
        asking = true
        try {
            // Without any device lock nobody could ever get in again. Removing it takes the owner's code, so
            // whoever holds the phone now has already proved to be the owner.
            // With a key there is another way in, so then only a clear yes counts.
            val answer = lock.ask()
            isOpen = answer == ScreenLock.Answer.Yes || answer == ScreenLock.Answer.Unavailable && !hasKey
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
        if (isOn) open()
    }

    /** Hides the figures again. Called when the app leaves the screen. */
    fun close() {
        if (!guards || asking) return
        isOpen = false
        greeted = false
        proven = false
        errand = null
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
            lock.cover(guards)
        } catch (_: Exception) {
            // The device refused to save, so the lock stays as it was.
        } finally {
            asking = false
        }
    }

    /** How long nobody may try a key, in milliseconds. */
    fun waits(): Long = key?.waits(now()) ?: 0

    /**
     * Whether [digits] are the key. A wrong one is counted before the answer is given, so that ending the app in
     * between does not save a try. The right one does not open the app yet: see [comeIn].
     */
    fun check(digits: String): Boolean {
        val kept = key ?: return false
        if (kept.waits(now()) > 0) return false
        proven = kept.fits(digits)
        val next = if (proven) kept.copy(wrong = 0, waitUntil = 0) else kept.afterWrong(now())
        if (next != kept) {
            key = next
            // A device that refuses to save still counts for as long as the app runs.
            write(KEY, Json.encodeToString(KeptKey.serializer(), next))
        }
        return proven
    }

    /** Opens the app after the right key. Without one it does nothing. */
    fun comeIn() {
        if (!proven) return
        proven = false
        isOpen = true
    }

    /**
     * Makes [digits] the key. Somebody new may do that, or somebody who is inside and had none. Changing a key takes
     * the present one first. False when it was not allowed or could not be saved.
     */
    fun makeKey(digits: String): Boolean {
        if (hasKey && !proven || !isOpen) return false
        require(digits.length == KEY_LENGTH && digits.all { it in '0'..'9' }) { "A key has $KEY_LENGTH digits" }
        val made = KeptKey.of(digits)
        if (!write(KEY, Json.encodeToString(KeptKey.serializer(), made))) return false
        key = made
        device.lock?.cover(true)
        finish()
        return true
    }

    /** Takes the key away, after the right one was given. */
    fun removeKey(): Boolean {
        if (!proven || !remove(KEY)) return false
        key = null
        device.lock?.cover(guards)
        finish()
        return true
    }

    /**
     * For somebody who forgot the key. [erase] must delete the person's own figures first and say whether it did. Only
     * then does the key go, or a stranger could read the figures this way.
     */
    fun startOver(erase: () -> Boolean): Boolean {
        if (!erase() || !remove(KEY) || !remove(NAME) || !remove(OWNER) || !remove(SEEN)) return false
        key = null
        isOn = false
        owner = ""
        isNew = true
        errand = null
        isOpen = true
        device.lock?.cover(false)
        return true
    }

    /** Remembers how to greet the person. */
    fun greetAs(name: String) { owner = name.trim(); if (owner.isEmpty()) remove(OWNER) else write(OWNER, owner) }

    /** Sends the person back to the entrance to do something about the key. */
    fun goTo(errand: Errand) { this.errand = errand; proven = false }

    /** The person has been at the entrance and goes in. */
    fun finish() {
        proven = false
        errand = null
        if (isNew) { isNew = false; write(SEEN, "yes") }
    }

    /**
     * What is kept under [name]. A device that cannot say so counts as having nothing, because it could not have
     * saved it. Its figures cannot be read either then.
     */
    private fun text(name: String): String? = try { device.vault.read(name) } catch (_: Exception) { null }
    private fun write(name: String, text: String): Boolean = try { device.vault.write(name, text); true } catch (_: Exception) { false }
    private fun remove(name: String): Boolean = try { device.vault.remove(name); true } catch (_: Exception) { false }
    /** The saved key. One that is damaged must not lock the owner out for ever. Whoever can damage it could delete it too. */
    private fun readKey(): KeptKey? = text(KEY)?.let { try { Json.decodeFromString(KeptKey.serializer(), it) } catch (_: IllegalArgumentException) { null } }

    private companion object {
        /** The names under which the settings are kept. */
        const val NAME = "lock"
        const val KEY = "key"
        const val OWNER = "owner"
        const val SEEN = "entrance"
        /** The text that means "locked". Any other text means that it is not. */
        const val ON = "on"
    }
}

/** Why somebody who is already inside goes back to the entrance. */
enum class Errand { Create, Change, Remove }

/** The key, and the lock of the device where there is one that can recognise its owner. */
@Composable
fun LockSetting(lock: Lock) {
    val scope = rememberCoroutineScope()
    Heading(say("Discretion"), say("Hide your figures behind a lock."), Modifier.padding(top = 36.dp))
    Setting(say("A key of six digits")) {
        if (!lock.hasKey) Chip(say("Make a key"), { lock.goTo(Errand.Create) })
        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(say("Change"), { lock.goTo(Errand.Change) })
            Chip(say("Remove"), { lock.goTo(Errand.Remove) })
        }
    }
    lock.label?.let { label ->
        Setting(say("Open the app with {0}", say(label))) {
            Chip(if (lock.isOn) say("On") else say("Off"), { scope.launch { lock.turn(!lock.isOn) } })
        }
    }
    Small(say("It hides your figures from other people who use this device. It locks again whenever you leave the app."), Modifier.padding(top = 8.dp))
}
