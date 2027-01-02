package com.cucer.bank

import com.cucer.bank.engine.Category
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month

class SpeechTest {
    private val sources = File("src/commonMain/kotlin/com/cucer/bank").listFiles()!!.associate { it.name to it.readText() }

    @AfterTest fun backToEnglish() { Speech.language = Language.English }

    /** Looks for every text in the source, so that a new one cannot be forgotten. */
    @Test fun everyTextHasBothTranslations() {
        val wrapped = Regex("""\b(?:say|fact)\(\s*(?:About\.\w+, )?"((?:[^"\\]|\\.)*)"""")
        val written = sources.values.flatMap { text -> wrapped.findAll(text).map { it.groupValues[1] } }
        assertTrue(written.size > 250, "the search itself must work")
        val listed = GUIDE.flatMap { listOf(it.question, it.answer) } + Tab.entries.flatMap { listOf(it.title, it.plain) } + Category.entries.map { it.title() } +
            Robot.entries.map { it.title } + Notice.entries.map { it.title } + Month.entries.map { it.name.lowercase().replaceFirstChar(Char::uppercase) } +
            listOf("Idea", "Problem", "Question", "Work", BankState.CANNOT_SAVE, BankState.CANNOT_UNSEAL)
        // Texts in lists are said later, with the name of a variable.
        val lists = listOf("SimulateTab.kt" to "val questions", "AskTab.kt" to "val STARTERS").flatMap { (file, start) ->
            Regex("\"([^\"]+)\"").findAll(sources.getValue(file).substringAfter(start).substringBefore("\n)")).map { it.groupValues[1] }
        }
        val reasons = File("../engine/src/commonMain/kotlin/com/cucer/bank/engine/Statement.kt").readText()
            .let { Regex("(?:skip|Unreadable)\\(\"([^\"]+)\"\\)").findAll(it).map { found -> found.groupValues[1] }.toList() }
        assertTrue(reasons.size >= 7)
        assertEquals(emptyList(), (written + listed + lists + reasons).distinct().filter { it !in TRANSLATIONS })
    }

    /** A place that is missing or invented would lose a figure or crash. */
    @Test fun translationsUseTheSamePlaces() {
        fun places(text: String) = Regex("""\{\d}""").findAll(text).map { it.value }.toSet()
        for ((english, other) in TRANSLATIONS) {
            assertEquals(places(english), places(other.german), english)
            assertEquals(places(english), places(other.romanian), english)
        }
    }

    @Test fun sentencesReadWellInEachLanguage() {
        val state = BankState(LocalDate(2026, 12, 26))
        fun sentence() = verdict(state.outlook, state.amount, state.day, state.risk, state.betterDay).toString()
        Speech.language = Language.German
        println(sentence())
        assertTrue(sentence().startsWith("Zahle €890 heute, und ") && "Warte bis zum 15. März" in sentence())
        Speech.language = Language.Romanian
        println(sentence())
        assertTrue(sentence().startsWith("Dacă plătești €890 azi, ") && "Așteaptă până pe 15 martie" in sentence())
    }

    /** A name with braces is a name, and not a place to fill. */
    @Test fun namesAreLeftAlone() = assertEquals("Move {1} to b", say("Move {0} to {1}", "{1}", "b"))

    @Test fun theChoiceIsRemembered() {
        val vault = Vault.InMemory()
        Speech.choose(Language.Romanian, vault)
        Speech.language = Language.English
        Speech.open(vault)
        assertEquals(Language.Romanian, Speech.language)
    }

    /** Without a model, the robots understand and answer in the chosen language. */
    @Test fun preparedAnswersSpeakTheLanguage() {
        val state = BankState(LocalDate(2026, 12, 26))
        Speech.language = Language.German
        assertTrue(state.plainAnswer("Kann ich morgen 300 zahlen?").first.startsWith("Zahle €300 am 27. Dezember"))
        assertEquals(LocalDate(2027, 3, 3), state.outlookNow.date(state.plainAnswer("300 am 3. März")!!.second!!.day))
        assertTrue(state.plainAnswer("Welche Rechnungen habe ich?").first.startsWith("Rechnung"))
        Speech.language = Language.Romanian
        for (known in GUIDE) assertEquals(known.question, fromGuide(say(known.question))?.question)
        assertTrue(state.plainAnswer("Ce facturi am?").first.startsWith("Factură"))
        Speech.language = Language.German
        for (known in GUIDE) assertEquals(known.question, fromGuide(say(known.question))?.question)
    }
}
