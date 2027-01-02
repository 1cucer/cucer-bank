/*
 * What the app asks of the device it runs on. Each platform answers in its own way, and the shared code never
 * needs to know which platform it is on.
 */
package com.cucer.bank

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/** Files the person chooses. The app reads and writes only these, and only when asked. */
interface Documents {
    /** Lets the person pick a file and returns its content, or null when they changed their mind. */
    suspend fun open(): ByteArray?

    /** Offers to save [text] as a file named [name]. False when the person changed their mind. */
    suspend fun save(name: String, text: String): Boolean
}

/**
 * The device's own way to recognise its owner: a face, a fingerprint, or the code that unlocks it. The app only
 * learns the answer. It never sees the face, the finger or the code.
 */
interface ScreenLock {
    /** What the device says about the person in front of it. */
    enum class Answer {
        Yes, No,

        /** The device has no lock at all, so it cannot tell its owner from anybody else. */
        Unavailable,
    }

    /** What to call it on a button, such as "Face ID". */
    val label: String

    /** Shows the question of the system and waits for the answer. */
    suspend fun ask(): Answer

    /**
     * While [on], keeps the figures out of the picture that the system takes of a leaving app and shows among the open
     * ones. The lock itself closes too late for that.
     */
    fun cover(on: Boolean) {}
}

/** How this device wants to be drawn on. */
@Immutable
data class Drawing(
    /** True when the person asked the device for less movement. Changes then appear at once and nothing moves on its own. */
    val calm: Boolean = false,
    /**
     * True when a finished layer is best kept as a picture, as on Android. Elsewhere the graphics card draws the lines
     * again faster than it could copy such a picture.
     */
    val keepsPictures: Boolean = false,
)

/** Hands the [Drawing] of the device to the sky and the buttons. */
val LocalDrawing = staticCompositionLocalOf { Drawing() }

/** Everything the app needs from the device it runs on. What a device does not have is null, and its button is not shown. */
class Device(
    storage: Vault,
    val documents: Documents? = null,
    val lock: ScreenLock? = null,
    val drawing: Drawing = Drawing(),
    /** A language model on the device itself. Without one, the robots give prepared answers. */
    val mind: Mind? = null,
    /** Notifications that appear while the app is closed. */
    val reminders: Reminders? = null,
    /** Which other products of the house can be opened from here. */
    val doors: Doors = Doors(),
) {
    /** Where everything is kept. What is about money is encrypted once there is a key. */
    val vault = KeyedVault(storage)
}
