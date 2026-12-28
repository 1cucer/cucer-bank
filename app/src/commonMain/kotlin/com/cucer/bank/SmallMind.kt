package com.cucer.bank

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * A language model that comes with the device: Apple Intelligence, Gemini Nano on Android, or the one inside Chrome.
 * All it can do is continue a text. Whatever it is asked stays on the device.
 */
interface PlainModel {
    /** What it is called on the screen. */
    val name: String

    /** What this device can do right now. */
    suspend fun state(): State

    /** Lets the device fetch the model. Only called after the person asked for it. */
    suspend fun fetch()

    /**
     * Answers [text] under [rules]. When [options] are given, the answer should be one of them. Null when it cannot, for
     * example because it does not speak the language.
     */
    suspend fun reply(rules: String, text: String, options: List<String>): String?

    enum class State {
        Ready,

        /** The device could run it, but has not downloaded it yet. */
        Downloadable, Unavailable,
    }
}

/**
 * Makes a [PlainModel] do the work of a [Mind]. Such models are small and have no common way to call a tool, so they
 * are told to ask for one with a line of JSON, which is read here.
 */
class SmallMind(private val model: PlainModel) : Mind {
    override suspend fun ready(): String? = model.name.takeIf { model.state() == PlainModel.State.Ready }

    override suspend fun offer(): String? = model.name.takeIf { model.state() == PlainModel.State.Downloadable }

    override suspend fun fetch() = model.fetch()

    override suspend fun choose(said: List<Said>, options: List<String>): String {
        val rules = said.filterIsInstance<Said.Rules>().joinToString("\n") { it.text }
        val text = said.filterIsInstance<Said.Person>().joinToString("\n") { it.text }
        val reply = ask("$rules Answer with exactly one of these words: ${options.joinToString(", ")}.", text, options)
        // A model that ignores the limit still tends to name its choice somewhere in the answer.
        return options.filter { it.lowercase() in reply.lowercase() }.singleOrNull() ?: error("The model chose none of the options")
    }

    override suspend fun answer(said: List<Said>, tools: List<Tool>): Said.Robot {
        val rules = said.filterIsInstance<Said.Rules>().joinToString("\n") { it.text }
        // Once a tool has answered, asking again would only go round in circles.
        val open = if (said.last() is Said.Result) emptyList() else tools
        val help = open.joinToString("") { tool ->
            "\n\nTool ${tool.name}: ${tool.purpose}\nTo use it, answer with nothing but one line of JSON such as " +
                "{\"tool\":\"${tool.name}\",\"arguments\":{…}}. The arguments follow this schema: ${tool.parameters}"
        }
        val talk = said.filterNot { it is Said.Rules }.joinToString("\n") {
            when (it) {
                is Said.Person -> "Person: ${it.text}"
                is Said.Result -> "Result of ${it.tool}: ${it.text}"
                is Said.Robot -> if (it.calls.isEmpty()) "You: ${it.text}" else "You used ${it.calls.joinToString { call -> call.name }}."
                is Said.Rules -> ""
            }
        }
        val reply = ask(rules + help, "$talk\nYou:", emptyList()).trim()
        return callIn(reply, open)?.let { Said.Robot("", listOf(it)) } ?: Said.Robot(reply.removePrefix("You:").trim())
    }

    private suspend fun ask(rules: String, text: String, options: List<String>): String =
        model.reply(rules, text, options) ?: error("The model gave no answer")

    companion object {
        /** The call hidden in [reply], or null when it is an ordinary answer. Models like to wrap JSON in other text. */
        internal fun callIn(reply: String, tools: List<Tool>): Call? {
            val start = reply.indexOf('{')
            val end = reply.lastIndexOf('}')
            if (start < 0 || end < start) return null
            val json = try { Json.parseToJsonElement(reply.substring(start, end + 1)) as? JsonObject } catch (_: IllegalArgumentException) { null } ?: return null
            val name = (json["tool"] as? JsonPrimitive)?.contentOrNull
            // With one tool there is no doubt which one is meant, even when the name is missing.
            val tool = tools.find { it.name == name } ?: tools.singleOrNull() ?: return null
            return Call(tool.name, json["arguments"] as? JsonObject ?: json)
        }
    }
}
