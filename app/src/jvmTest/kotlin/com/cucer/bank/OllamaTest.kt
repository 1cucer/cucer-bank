package com.cucer.bank

import com.cucer.bank.engine.euros
import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** The way to a model on this computer, tried against a small server that answers what the test says. */
class OllamaTest {
    private val asked = mutableListOf<JsonObject>()
    private var status = 200
    private var message = """{"role": "assistant", "content": "Fine."}"""
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        fun answer(path: String, text: () -> String) = createContext(path) { exchange ->
            val body = exchange.requestBody.readBytes().decodeToString()
            if (body.isNotEmpty()) asked += Json.parseToJsonElement(body).jsonObject
            val bytes = text().encodeToByteArray()
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        answer("/api/tags") { """{"models": [{"name": "qwen3:4b", "size": 1000}]}""" }
        answer("/api/chat") { """{"message": $message}""" }
        start()
    }
    private val ollama = Ollama("http://127.0.0.1:${server.address.port}")
    private val said = listOf(Said.Rules("Be short."), Said.Person("Can I pay 5?"))

    @AfterTest fun close() = server.stop(0)

    /** The model sees who said what, does not think aloud, and learns which tools there are. */
    @Test fun aConversationArrivesAsItWas() = runBlocking {
        val call = Call("try_payment", buildJsonObject { put("euros", 5) })
        assertEquals("Fine.", ollama.answer(said + Said.Robot("", listOf(call)) + Said.Result("try_payment", "No risk."), listOf(TRY_PAYMENT)).text)
        val body = asked.single()
        assertEquals("qwen3:4b", body.getValue("model").jsonPrimitive.content)
        assertEquals("false", body.getValue("think").jsonPrimitive.content)
        val messages = body.getValue("messages").jsonArray.map { it.jsonObject }
        assertEquals(listOf("system", "user", "assistant", "tool"), messages.map { it.getValue("role").jsonPrimitive.content })
        assertTrue("\"euros\":5" in messages[2].toString())
        assertEquals("try_payment", messages[3].getValue("tool_name").jsonPrimitive.content)
        assertTrue("try_payment" in body.getValue("tools").toString())
    }

    @Test fun aCallIsUnderstood() = runBlocking {
        message = """{"content": "", "tool_calls": [{"function": {"name": "try_payment", "arguments": {"euros": 300}}}, {"function": {"name": "odd", "arguments": "text"}}]}"""
        val calls = ollama.answer(said, listOf(TRY_PAYMENT)).calls
        assertEquals(listOf("try_payment", "odd"), calls.map { it.name })
        assertEquals("300", calls[0].arguments.getValue("euros").jsonPrimitive.content)
        assertTrue(calls[1].arguments.isEmpty(), "arguments that are none do not break the answer")
    }

    /** The model can only choose what it was offered. */
    @Test fun aChoiceOutsideTheOptionsIsAnError() = runBlocking {
        message = """{"content": "\"App\""}"""
        assertEquals("App", ollama.choose(said, listOf("Money", "App")))
        assertTrue("enum" in asked.single().getValue("format").toString())
        assertFailsWith<IOException> { ollama.choose(said, listOf("Money", "Request")) }
        Unit
    }

    @Test fun aServerInTroubleIsAnError() = runBlocking {
        status = 500
        assertFailsWith<IOException> { ollama.ready() }
        close()
        assertFailsWith<IOException> { ollama.ready() }
        Unit
    }

    /** Half of the memory stays free for everything else on the computer. */
    @Test fun aModelThatIsTooLargeIsLeftAlone() {
        val tags = Json.parseToJsonElement("""{"models": [{"name": "qwen3:14b", "size": 900}, {"name": "qwen3:4b", "size": 300}, {"size": 5}, {"name": "qwen3:1b"}]}""").jsonObject
        assertEquals("qwen3:14b", Ollama.pick(tags, 1800))
        assertEquals("qwen3:4b", Ollama.pick(tags, 1799))
        assertNull(Ollama.pick(tags, 100))
        assertNull(Ollama.pick(JsonObject(emptyMap()), 1800))
    }
}
