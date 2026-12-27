package com.cucer.bank

import com.cucer.bank.engine.Bank
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A place on this device that keeps text between two runs of the app.
 *
 * Every platform brings its own: a file on desktop, the browser's storage on the web, the app's private
 * preferences on phones. None of them is a server. The figures a person types never leave the device
 * through this app.
 */
interface Vault {
    /** The text kept under [name], or null when there is none. May throw when the device refuses. */
    fun read(name: String): String?

    /** Keeps [text] under [name], replacing what was there. May throw when the device refuses. */
    fun write(name: String, text: String)

    /** Forgets everything when the app closes. For tests and previews. */
    class InMemory(private val texts: MutableMap<String, String> = mutableMapOf()) : Vault {
        override fun read(name: String) = texts[name]
        override fun write(name: String, text: String) { texts[name] = text }
    }

    companion object {
        const val BANK = "bank"
        const val UNREADABLE = "bank-unreadable"
    }
}

/**
 * Everything that is saved. The demo and the person's own figures are two separate banks, so looking at
 * one can never damage the other. [version] lets a later release recognise and convert older files.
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

    fun toText(): String = format.encodeToString(serializer(), this)

    companion object {
        const val VERSION = 1

        // The version must be in the file even while it still equals the default.
        private val format = Json { encodeDefaults = true; ignoreUnknownKeys = true }

        /** Throws [IllegalArgumentException] for text that is damaged or breaks a rule of the bank. */
        fun fromText(text: String): Saved = format.decodeFromString(serializer(), text)
    }
}
