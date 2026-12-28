/*
 * Saving: where the figures are kept, and the form in which they are written.
 */
package com.cucer.bank

import com.cucer.bank.engine.Bank
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A place on this device that keeps text between two runs of the app.
 *
 * Every platform brings its own: a file on desktop, the browser's storage on the web, the app's private storage
 * on phones. None of them is a server, and the app sends the figures nowhere. [SealedVault] encrypts what they keep.
 */
interface Vault {
    /** The text kept under [name], or null when there is none. May throw when the device refuses. */
    fun read(name: String): String?

    /** Keeps [text] under [name], replacing what was there. May throw when the device refuses. */
    fun write(name: String, text: String)

    /** Deletes the text under [name] for good. Nothing happens when there is none. May throw when the device refuses. */
    fun remove(name: String)

    /** Whether the texts are encrypted before they are stored. */
    val isSealed: Boolean get() = false

    /** Moves a text that cannot be opened to [aside], so that [name] can be written again. It is not deleted. */
    fun setAside(name: String) {}

    /** Forgets everything when the app closes. For tests and previews. */
    class InMemory(private val texts: MutableMap<String, String> = mutableMapOf()) : Vault {
        override fun read(name: String) = texts[name]
        override fun write(name: String, text: String) { texts[name] = text }
        override fun remove(name: String) { texts -= name }
    }

    companion object {
        /** The name under which the figures are kept. */
        const val BANK = "bank"
        /** Where a text goes that could not be read, so that it can still be rescued by hand. */
        const val UNREADABLE = "bank-unreadable"
        /** Where an encrypted text goes that the device could not open. */
        fun aside(name: String) = "$name-sealed"
    }
}

/**
 * Everything that is saved. The demo and the person's own figures are two separate banks, so looking at one can
 * never damage the other.
 *
 * [version] says which form the text has. This release reads only its own version. Any other is treated as
 * unreadable and set aside, never overwritten unread.
 */
@Serializable
data class Saved(
    val version: Int = VERSION,
    val demo: Bank,
    val own: Bank? = null,
    val showsOwn: Boolean = false,
    val selected: String,
) {
    init {
        require(version == VERSION) { "Saved by version $version, this app reads $VERSION" }
        require(!showsOwn || own != null) { "The person's own bank is open but missing" }
    }

    /** The figures as JSON text. */
    fun toText(): String = format.encodeToString(serializer(), this)

    companion object {
        /** Raised whenever the form of the saved text changes in a way that older texts do not fit. */
        const val VERSION = 1

        // The version must be in the file even while it still equals the default.
        private val format = Json { encodeDefaults = true; ignoreUnknownKeys = true }

        /** Throws [IllegalArgumentException] for text that is damaged or breaks a rule of the bank. */
        fun fromText(text: String): Saved = format.decodeFromString(serializer(), text)
    }
}
