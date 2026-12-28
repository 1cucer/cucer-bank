package com.cucer.bank

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The languages of the app, each called by its own name. */
enum class Language(val title: String) { English("English"), German("Deutsch"), Romanian("Română") }

/** The language that everybody hears. The screens draw themselves again when it changes. */
object Speech {
    /** The name under which the choice is kept. */
    private const val NAME = "language"

    var language by mutableStateOf(Language.English)
        internal set

    /** Takes up the language that was chosen before. */
    fun open(vault: Vault) {
        val saved = try { vault.read(NAME) } catch (_: Exception) { null }
        language = Language.entries.find { it.name == saved } ?: Language.English
    }

    /** Changes the language, and remembers it if the device allows. */
    fun choose(language: Language, vault: Vault) {
        this.language = language
        // Without a place to save it, the choice lasts until the app is closed.
        try { vault.write(NAME, language.name) } catch (_: Exception) {}
    }
}

/**
 * The [text] in the chosen language. The English text is itself the key, so the code reads as the screen does, and a
 * missing translation shows as English and not as a hole. `{0}`, `{1}` and so on stand for the [parts], because other
 * languages put them in another order.
 */
fun say(text: String, vararg parts: Any): String {
    val pattern = when (Speech.language) {
        Language.English -> text
        Language.German -> TRANSLATIONS[text]?.german ?: text
        Language.Romanian -> TRANSLATIONS[text]?.romanian ?: text
    }
    if (parts.isEmpty()) return pattern
    // In one pass, so that a name that happens to contain "{1}" stays as it is.
    return PLACE.replace(pattern) { parts[it.groupValues[1].toInt()].toString() }
}

private val PLACE = Regex("""\{(\d)\}""")

/** One text in the other two languages. */
internal class Translation(val german: String, val romanian: String)
