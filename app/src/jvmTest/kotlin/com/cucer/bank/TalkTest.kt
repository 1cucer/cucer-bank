/*
 * The two robots with an invented model, which says exactly what a test wants it to say, however wrong.
 */
package com.cucer.bank

import com.cucer.bank.engine.euros
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class TalkTest {
    /** Signs that mean something in a link must not cut a request short. */
    @Test fun aRequestFitsIntoAMailLink() {
        val request = Request("Idea", "Dark mode & 50% more red?", "2026-12-28")
        assertEquals("mailto:a@b.example?subject=Cucer%20Bank%3A%20Idea&body=Dark%20mode%20%26%2050%25%20more%20red%3F", mailTo("a@b.example", request))
    }

    private val state = BankState(LocalDate(2026, 12, 26))
    private val vault = Vault.InMemory()

    /** Gives the [replies] one after the other and remembers what it was shown. */
    private class Script(vararg replies: Said.Robot, subjects: List<Subject> = emptyList()) : Mind {
        private val subjects = subjects.toMutableList()
        private val left = replies.toMutableList()
        val seen = mutableListOf<List<Said>>()
        override suspend fun ready() = "script"
        override suspend fun choose(said: List<Said>, options: List<String>) = (subjects.removeFirstOrNull() ?: Subject.Money).name
        override suspend fun answer(said: List<Said>, tools: List<Tool>): Said.Robot { seen += said.toList(); return left.removeFirst() }
    }

    private fun says(text: String) = Said.Robot(text)
    private fun calls(name: String, arguments: String = "{}") = Said.Robot("", listOf(Call(name, Json.parseToJsonElement(arguments).jsonObject)))
    private fun talk(mind: Mind? = null) = Talk(CoroutineScope(Dispatchers.Unconfined), state, mind, vault)

    @Test fun aPaymentIsWorkedOutByTheAppAndNotByTheModel() {
        val before = state.bank
        val mind = Script(calls("try_payment", """{"euros": 890, "date": "2026-12-26"}"""), says("That is risky."))
        val talk = talk(mind).apply { ask("Can I buy a lens for 890?") }
        val answer = talk.exchanges.single()
        assertEquals("That is risky.", answer.answer)
        assertEquals(state.tryFor(890.euros, state.today), answer.tried)
        assertTrue(mind.seen.last().last().text.startsWith("Pay €890 today"))
        assertEquals(before, state.bank)
        state.show(answer.tried!!)
        assertEquals(890.euros, state.amount)
    }

    @Test fun anInventedFigureIsNeverShown() {
        val invented = talk(Script(says("You have €7,777."))).apply { ask("What is my balance?") }.exchanges.single()
        assertTrue(invented.prepared)
        assertTrue(state.balance.format() in invented.answer!!)
        val afterTrying = talk(Script(calls("try_payment", """{"euros": 300}"""), says("Only 77 of 100 sink."))).apply { ask("Can I pay 300?") }.exchanges.single()
        assertEquals(afterTrying.tried!!.sentence, afterTrying.answer)
    }

    @Test fun numbersAreComparedByValueAndNotByStyle() {
        assertTrue(onlyKnownNumbers("Ai 2.912,41 €, adică 2.912.", listOf("€2,912.41")))
        assertTrue(onlyKnownNumbers("On 5 January", listOf("2027-01-05")))
        assertFalse(onlyKnownNumbers("€2,913", listOf("€2,912.41")))
    }

    @Test fun theHelpDeskNeverSeesFigures() {
        val mind = Script(says("Fine."), says("On this device."), subjects = listOf(Subject.Money, Subject.App))
        val talk = talk(mind).apply { ask("How am I doing?"); ask("Where are my figures kept?") }
        assertEquals(Robot.Help, talk.robot)
        assertEquals(Robot.Help, talk.exchanges.last().robot)
        val shown = mind.seen.last().joinToString("\n") { it.text }
        assertFalse(state.balance.format() in shown)
        assertFalse("How am I doing" in shown)
    }

    @Test fun aRequestIsKeptOnlyAfterAYes() {
        val talk = talk(Script(calls("write_request", """{"kind": "Idea", "text": "A widget, please."}"""), says("We will build it."), subjects = listOf(Subject.Request)))
        talk.ask("I want a widget")
        assertEquals("A widget, please.", assertNotNull(talk.draft).text)
        assertFalse("build" in talk.exchanges.single().answer!!)
        assertTrue(Requests.read(vault).isEmpty())
        talk.keepDraft()
        assertNull(talk.draft)
        assertEquals("A widget, please.", Requests.read(vault).single().text)
        talk.remove(talk.requests.single())
        assertTrue(Requests.read(vault).isEmpty())
    }

    /** Even when the model forgets to write a request down, the person's own words are kept for them. */
    @Test fun aRequestDoesNotGetLost() {
        val talk = talk(Script(says("Somebody will call you."), subjects = listOf(Subject.Request))).apply { ask("Build me an app") }
        assertEquals("Build me an app", talk.draft?.text)
        assertTrue(talk.exchanges.single().prepared)
    }

    @Test fun aBrokenModelStillLeavesAnAnswer() {
        val broken = object : Mind {
            override suspend fun ready() = "broken"
            override suspend fun choose(said: List<Said>, options: List<String>) = Subject.Money.name
            override suspend fun answer(said: List<Said>, tools: List<Tool>): Said.Robot = error("out of memory")
        }
        val talk = talk(broken).apply { ask("Can I pay 300 tomorrow?") }
        assertEquals(1, talk.exchanges.single().tried!!.day)
        assertFalse(talk.isBusy)
        // One that only ever calls tools is stopped too.
        val restless = talk(Script(*Array(9) { calls("try_payment", """{"euros": -5}""") })).apply { ask("What is my balance?") }
        assertTrue(state.balance.format() in restless.exchanges.single().answer!!)
    }

    @Test fun stopReallyStops() {
        val never = object : Mind {
            override suspend fun ready() = "slow"
            override suspend fun choose(said: List<Said>, options: List<String>) = Subject.Money.name
            override suspend fun answer(said: List<Said>, tools: List<Tool>): Said.Robot = CompletableDeferred<Said.Robot>().await()
        }
        val talk = talk(never).apply { ask("Hello") }
        assertTrue(talk.isBusy)
        talk.stop()
        assertFalse(talk.isBusy)
        assertTrue(talk.exchanges.isEmpty())
    }

    @Test fun preparedAnswersWorkWithoutAModel() {
        val talk = talk().apply { ask("Can I pay 1.200,50 on 15 February?") }
        val tried = talk.exchanges.single().tried!!
        assertEquals(LocalDate(2027, 2, 15), state.outlookNow.date(tried.day))
        assertEquals(120050, tried.amount.value)
        talk.ask("Can I pay 300 on 15 November?")
        assertTrue(talk.exchanges.last().answer!!.startsWith("Only days until"))
        talk.choose(Robot.Help)
        for (known in GUIDE) assertEquals(known.question, fromGuide(known.question)?.question)
        talk.ask("Zebra?")
        assertEquals("Zebra?", talk.draft?.text)
    }

    @Test fun onlyAModelOnThisComputerIsPicked() {
        fun pick(vararg models: String) = Ollama.pick(Json.parseToJsonElement("""{"models": [${models.joinToString()}]}""").jsonObject, 24_000_000_000)
        val local = """{"name": "qwen3:14b", "size": 9300000000}"""
        assertEquals("qwen3:14b", pick("""{"name": "qwen3:4b", "size": 2600000000}""", local, """{"name": "qwen3:32b", "size": 20000000000}"""))
        assertNull(pick("""{"name": "qwen3:480b-cloud", "size": 400, "remote_host": "https://ollama.com:443"}""", """{"name": "llama3:8b", "size": 5000000000}"""))
    }

    /** The end of a stopped question comes a moment later. It must not make the next one look finished. */
    @Test fun aStoppedQuestionDoesNotFreeTheRobotOfTheNextOne() {
        val waiting = ArrayDeque<Runnable>()
        val later = object : CoroutineDispatcher() { override fun dispatch(context: CoroutineContext, block: Runnable) { waiting += block } }
        fun settle() { while (waiting.isNotEmpty()) waiting.removeFirst().run() }
        val endless = object : Mind {
            override suspend fun ready() = "slow"
            override suspend fun choose(said: List<Said>, options: List<String>) = Subject.Money.name
            override suspend fun answer(said: List<Said>, tools: List<Tool>): Said.Robot = CompletableDeferred<Said.Robot>().await()
        }
        val talk = Talk(CoroutineScope(later), state, endless, vault)
        talk.ask("First?"); settle()
        talk.stop()
        talk.ask("Second?"); settle()
        assertTrue(talk.isBusy, "the second question is still being answered")
        assertEquals("Second?", talk.exchanges.single().question)
        talk.stop(); settle()
        assertFalse(talk.isBusy)
    }
}
