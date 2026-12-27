/*
 * What the app asks of the device it runs on. Each platform answers in its own way, and the shared code never
 * needs to know which platform it is on.
 */
package com.cucer.bank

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
}

/** Everything the app needs from the device it runs on. What a device does not have is null, and its button is not shown. */
class Device(val vault: Vault, val documents: Documents? = null, val lock: ScreenLock? = null)
