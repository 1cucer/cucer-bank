package com.cucer.bank

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/** What the Secretariat knows, and what it does with a request. */
class HelpDeskTest {
    private fun request(json: String) = requestFrom(Json.parseToJsonElement(json).jsonObject, "2026-12-28")

    /** Every question that is offered as a button leads to its own answer, in each language. */
    @Test fun everyQuestionFindsItself() = try {
        for (language in Language.entries) {
            Speech.language = language
            for (known in GUIDE) assertEquals(known.question, fromGuide(say(known.question))?.question, "$language")
        }
    } finally {
        Speech.language = Language.English
    }

    /** The way people really ask, not in the words of the guide. */
    @Test fun ordinaryQuestionsFindTheirAnswer() {
        for ((asked, found) in listOf(
            "are my data in the cloud" to "Where are my figures kept?", "Wo sind meine Daten?" to "Where are my figures kept?",
            "how do i lock it with my face" to "Can I lock the app?", "vreau o parola" to "Can I lock the app?",
            "I made a mistake" to "How do I undo something?", "cat costa" to "What does it cost?",
        )) assertEquals(found, fromGuide(asked)?.question, asked)
        assertNull(fromGuide("zebra"))
        assertNull(fromGuide(""))
    }

    @Test fun aRequestIsCleanedUp() {
        assertEquals(Request("Idea", "Darker red", "2026-12-28"), request("""{"kind": "Idea", "text": "  Darker red "}"""))
        assertEquals("Question", request("""{"kind": "Order", "text": "x"}""").kind, "an unknown kind")
        assertEquals(600, request("""{"text": "${"a".repeat(5000)}"}""").text.length)
        for (empty in listOf("{}", """{"text": "  "}""", """{"text": ["x"]}""")) assertFailsWith<IllegalArgumentException> { request(empty) }
    }

    @Test fun requestsAreKept() {
        val vault = Vault.InMemory()
        assertTrue(Requests.read(vault).isEmpty())
        val all = listOf(Request("Idea", "One \"quoted\"\nline", "2026-12-28"), Request("Work", "Două", "2026-12-28"))
        Requests.write(vault, all)
        assertEquals(all, Requests.read(vault))
        vault.write("requests", "{broken")
        assertTrue(Requests.read(vault).isEmpty(), "a damaged list does not stop the app")
    }

    /** The robot must not send people to a tab that does not exist. */
    @Test fun allPlacesAreNamed() {
        for (tab in Tab.entries) assertTrue(tab.title in PLACES, tab.title)
        assertTrue(GUIDE.all { it.answer in helpRules() })
    }
}
