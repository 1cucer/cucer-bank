/*
 * What the app expects of a language model, and the check that keeps invented figures off the screen. Which
 * model answers, and where it runs, is up to the platform.
 */
package com.cucer.bank

import kotlinx.serialization.json.JsonObject

/** Something a model may ask the app to do. [parameters] describes the arguments as a JSON schema. */
class Tool(val name: String, val purpose: String, val parameters: JsonObject)

/** A model asking for the tool with this [name]. */
class Call(val name: String, val arguments: JsonObject)

/** One entry of a conversation, as the model gets to see it. */
sealed interface Said {
    val text: String

    /** What the robot is, what it knows and what it must not do. */
    class Rules(override val text: String) : Said
    class Person(override val text: String) : Said
    class Robot(override val text: String, val calls: List<Call> = emptyList()) : Said

    /** What the app answered to a [Call]. */
    class Result(val tool: String, override val text: String) : Said
}

/**
 * A language model that runs on this device.
 *
 * An implementation must never pass a conversation on to another machine, because the figures of the person are
 * part of it, and the app promises that they stay here.
 */
interface Mind {
    /** The name of the model that would answer now, or null when none is ready. */
    suspend fun ready(): String?

    /** The name of a model that this device could download, or null when there is nothing to download. */
    suspend fun offer(): String? = null

    /** Downloads the model named by [offer]. The device does it, and only when the person asks for it. */
    suspend fun fetch() {}

    /** Chooses the one of [options] that fits the conversation. It can answer nothing else. */
    suspend fun choose(said: List<Said>, options: List<String>): String

    /** Continues the conversation. May throw when the model fails or takes too long. */
    suspend fun answer(said: List<Said>, tools: List<Tool>): Said.Robot
}

/** A number as written in a text, with whatever separates its thousands and cents. */
private val NUMBER = Regex("""\d+(?:[.,'\u00A0\u202F]\d+)*""")

/**
 * A written number as its whole part and its cents, or null for the cents when none are written. "€2,912.41" and
 * "2.912,41 €" are the same, while "€12.34" and "1,234" are not, although their digits are.
 */
private fun reading(written: String): Pair<String, String?> {
    val last = written.indexOfLast { !it.isDigit() }
    val behind = written.length - 1 - last
    // Three digits behind a dot or a comma are thousands. One or two are a part of the last whole.
    val hasCents = last >= 0 && behind < 3 && written[last] in ".,"
    val whole = (if (hasCents) written.take(last) else written).filter { it.isDigit() }.trimStart('0')
    return whole to if (hasCents) written.drop(last + 1).padEnd(2, '0') else null
}

/**
 * Whether every number in [answer] also stands in one of the [sources]. Models are fluent, not exact: they add
 * up wrongly and make figures up. An answer that fails this test is not shown.
 *
 * It cannot tell whether a true number is used for the wrong thing. That is why the app's own calculation
 * always stands beside the answer.
 */
fun onlyKnownNumbers(answer: String, sources: List<String>): Boolean {
    val known = sources.flatMapTo(mutableSetOf()) { source ->
        // An amount with cents may be told without them. One without cents has none.
        NUMBER.findAll(source).flatMap { found -> reading(found.value).let { (whole, cents) -> listOf(whole to null, whole to (cents ?: "00")) } }.toList()
    }
    return NUMBER.findAll(answer).all { reading(it.value) in known }
}
