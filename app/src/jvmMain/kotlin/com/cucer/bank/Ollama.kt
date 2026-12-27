/*
 * A language model on the person's own computer, through Ollama (https://ollama.com). The app neither installs
 * Ollama nor downloads a model. It uses them when they are there.
 */
package com.cucer.bank

import java.io.IOException
import java.lang.management.ManagementFactory
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlinx.coroutines.future.await
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** Speaks to Ollama at [address]. That is always this computer, reached without any proxy. */
class Ollama(private val address: String = "http://127.0.0.1:11434") : Mind {
    private val client = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).connectTimeout(Duration.ofSeconds(1)).build()

    override suspend fun ready(): String? = pick(request("/api/tags", Duration.ofSeconds(3)), memory())

    override suspend fun choose(said: List<Said>, options: List<String>): String {
        val choice = buildJsonObject { put("type", "string"); put("enum", JsonArray(options.map(::JsonPrimitive))) }
        val chosen = Json.parseToJsonElement(chat(said) { put("format", choice) }["content"]!!.jsonPrimitive.content).jsonPrimitive.content
        return chosen.takeIf { it in options } ?: throw IOException("The model chose none of the options")
    }

    override suspend fun answer(said: List<Said>, tools: List<Tool>): Said.Robot {
        val message = chat(said) { put("tools", JsonArray(tools.map(::describe))) }
        val calls = message["tool_calls"]?.jsonArray.orEmpty().map {
            val function = it.jsonObject["function"]!!.jsonObject
            Call(function["name"]!!.jsonPrimitive.content, function["arguments"] as? JsonObject ?: JsonObject(emptyMap()))
        }
        return Said.Robot(message["content"]?.jsonPrimitive?.contentOrNull.orEmpty(), calls)
    }

    /** Lets the model add one message to the conversation. [more] adds to the usual settings. */
    private suspend fun chat(said: List<Said>, more: JsonObjectBuilder.() -> Unit): JsonObject {
        val model = ready() ?: throw IOException("No model is ready")
        val body = buildJsonObject {
            put("model", model)
            put("stream", false)
            // Thinking aloud first makes this model several times slower, and the app does the hard part itself.
            put("think", false)
            put("keep_alive", "10m")
            put("options", buildJsonObject { put("temperature", 0.2); put("num_ctx", 8192) })
            put("messages", JsonArray(said.map(::message)))
            more()
        }
        return request("/api/chat", Duration.ofSeconds(120), body)["message"]!!.jsonObject
    }

    /** Sends one request. Leaving the coroutine also ends the request, so that "Stop" really stops the model. */
    private suspend fun request(path: String, patience: Duration, body: JsonObject? = null): JsonObject {
        val request = HttpRequest.newBuilder(URI(address + path)).timeout(patience)
        if (body != null) request.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body.toString()))
        val response = client.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString()).await()
        if (response.statusCode() != 200) throw IOException("Ollama answered ${response.statusCode()}")
        return Json.parseToJsonElement(response.body()).jsonObject
    }

    private fun message(said: Said) = buildJsonObject {
        put("role", when (said) { is Said.Rules -> "system"; is Said.Person -> "user"; is Said.Robot -> "assistant"; is Said.Result -> "tool" })
        put("content", said.text)
        if (said is Said.Result) put("tool_name", said.tool)
        if (said is Said.Robot && said.calls.isNotEmpty()) put("tool_calls", buildJsonArray {
            for (call in said.calls) add(buildJsonObject { put("function", buildJsonObject { put("name", call.name); put("arguments", call.arguments) }) })
        })
    }

    private fun describe(tool: Tool) = buildJsonObject {
        put("type", "function")
        put("function", buildJsonObject { put("name", tool.name); put("description", tool.purpose); put("parameters", tool.parameters) })
    }

    companion object {
        /**
         * The largest Qwen 3 model in Ollama's list [tags] that leaves half of the [memory] free. Other models are
         * left alone, because the robots were only tried with this family.
         *
         * Ollama can also list models that run in its cloud. Those are never used, since the figures would leave
         * the computer.
         */
        fun pick(tags: JsonObject, memory: Long): String? = tags["models"]?.jsonArray.orEmpty().map { it.jsonObject }
            .filter { it["remote_host"] == null && it["remote_model"] == null }
            .mapNotNull { model ->
                val name = model["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val size = model["size"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                (name to size).takeIf { name.startsWith("qwen3:") && "cloud" !in name && size in 1..memory / 2 }
            }
            .maxByOrNull { it.second }?.first

        /** The memory of this computer in bytes. */
        private fun memory(): Long =
            (ManagementFactory.getOperatingSystemMXBean() as? com.sun.management.OperatingSystemMXBean)?.totalMemorySize ?: 0
    }
}
