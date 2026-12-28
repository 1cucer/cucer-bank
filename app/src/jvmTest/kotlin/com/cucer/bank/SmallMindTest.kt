package com.cucer.bank

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate

/** The small models of phones and browsers, played by a script. No real model takes part here. */
class SmallMindTest {
    private class Scripted(private val replies: MutableList<String?>, var now: PlainModel.State = PlainModel.State.Ready) : PlainModel {
        val heard = mutableListOf<String>()
        override val name = "Scripted"
        override suspend fun state() = now
        override suspend fun fetch() { now = PlainModel.State.Ready }
        override suspend fun reply(rules: String, text: String, options: List<String>): String? { heard += "$rules\n$text"; return replies.removeAt(0) }
    }

    private val state = BankState(LocalDate(2026, 12, 26))
    private fun talk(model: PlainModel) = Talk(CoroutineScope(Dispatchers.Unconfined), state, SmallMind(model), Vault.InMemory())

    /** JSON between other words is a call, and the app's own result comes back to the model. */
    @Test fun aPaymentIsTriedInTheSimulation() {
        val model = Scripted(mutableListOf("Money", "Sure: ```{\"tool\":\"try_payment\",\"arguments\":{\"euros\":20}}```", "Yes, that is fine."))
        val talk = talk(model).apply { ask("Can I pay 20?") }
        val answer = talk.exchanges.single()
        assertEquals("Yes, that is fine.", answer.answer)
        assertEquals(2000, answer.tried!!.amount.value)
        assertTrue(answer.tried.sentence in model.heard.last())
    }

    /** A model that does not speak the language gives nothing. The person still gets an answer. */
    @Test fun aSilentModelIsReplacedByPreparedAnswers() {
        val answer = talk(Scripted(mutableListOf(null))).apply { ask("Pot plăti 300 mâine?") }.exchanges.single()
        assertTrue(answer.prepared)
        assertEquals(30_000, answer.tried!!.amount.value)
    }

    @Test fun anInventedFigureIsNotShown() {
        val answer = talk(Scripted(mutableListOf("Money", "You have 777777 euros."))).apply { ask("What do I have?") }.exchanges.single()
        assertTrue(answer.prepared && "777777" !in answer.answer!!)
    }

    @Test fun anUnclearChoiceIsAnError() {
        runBlocking { assertFailsWith<IllegalStateException> { SmallMind(Scripted(mutableListOf("Money or App"))).choose(listOf(Said.Person("?")), listOf("Money", "App")) } }
    }

    /** Nothing is downloaded before the person presses the button. */
    @Test fun aModelIsDownloadedOnlyOnRequest() = runBlocking {
        val model = Scripted(mutableListOf(), PlainModel.State.Downloadable)
        val talk = talk(model)
        talk.look()
        assertNull(talk.model)
        assertEquals("Scripted", talk.offer)
        assertEquals(PlainModel.State.Downloadable, model.now)
        talk.fetch()
        assertEquals("Scripted", talk.model)
        assertNull(talk.offer)
    }

    @Test fun ordinaryTextIsNoCall() {
        assertNull(SmallMind.callIn("All is well.", listOf(TRY_PAYMENT)))
        assertNull(SmallMind.callIn("{not json}", listOf(TRY_PAYMENT)))
        assertNull(SmallMind.callIn("{\"tool\":\"try_payment\"}", emptyList()))
    }
}
