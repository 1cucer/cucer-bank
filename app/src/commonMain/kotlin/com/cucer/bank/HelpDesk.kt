/*
 * The robot for everything that is not a figure: how the app works, and what a person wants from its makers. It
 * never sees any figures.
 */
package com.cucer.bank

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.JsonArray

/** A question people have, the [words] that give it away, and the answer. The Secretariat knows nothing else. */
class Known(val question: String, val words: String, val answer: String)

/** All the Secretariat knows. The robot answers from it, and without a model it is shown as it stands. */
val GUIDE = listOf(
    Known("What is Cucer Bank?", "demo bank real cucer ce este", "Cucer Bank is a demo that simulates 2,000 ways an account could go over the next five months. It is not a bank, connects to no real account and moves no real money. Its offices are parts of the app, and no people work in them. It is made by CUCER INTELLIGENCE."),
    Known("Where are my figures kept?", "wo daten zahlen privacy private data stored save kept cloud send secure date sigur", "On this device only, and the app sends them nowhere. On an iPhone, on Android, on a Mac and in a browser they are encrypted with a key that the device keeps. On Windows and Linux they are not. In a browser the key lies in the same browser, so anybody who uses it can open the app and see them."),
    Known("How do I use my own figures?", "eigene kontoauszug own mine figures start import statement csv file bank extras propriile", "Press “Use my own figures” in the Private Office and fill in five fields, or open a CSV statement from your bank in the Audit Office. They never mix with the demo. Amounts must be in euros."),
    Known("What does “Free capital” mean?", "free spend mean 95 liber capital kapital", "It is the largest payment today that leaves at most 3 of 100 simulated futures below zero. The aim is that it really holds for 95 of 100 people. It did in tests with invented people, and nobody has tested it with real ones yet."),
    Known("How do I read the red sky?", "himmel rote sky red lines sun chart graph read cer linii soare", "Each line is one simulated future. Above the horizon there is money, below it there is debt. Drag the sun to change the day of a payment in the Risk Office."),
    Known("How good are the forecasts?", "forecast accurate right wrong good trust prognoza corect", "The Audit Office goes back in time, forecasts with what was known then, and compares that with what happened. So you see the score for your own account. No real person's data has been tested by the makers yet."),
    Known("How do I add a bill or an income?", "rechnung einkommen add bill income rent salary yearly monthly factura venit adaug", "Open the Treasury, in The House, and fill in the form. Bills can come every month, every 3 or 6 months, or every year."),
    Known("How do I set a goal?", "goal save target obiectiv economii", "Open Capital Goals, in The House, and fill in New goal with a name, an amount and a day. The app says how many of 100 futures get there."),
    Known("How do I undo something?", "rückgängig fehler undo mistake back wrong delete reset anulez greseala", "Press Undo in the Private Office. It takes back the last change, one at a time, until the app is closed."),
    Known("Can the app remind me?", "remind notification alert notify anunt notificare", "Yes, on a phone, in the Account Registry. It can ask for your balance once a week, warn you before an account runs low, and tell you the day before a bill. On a computer or on the web it asks in the Private Office when you open the app."),
    Known("Why is my savings transfer not spending?", "savings transfer spending category categories aside economii categorie", "Money you put aside leaves this account, so the forecast counts it, but it is still yours. The Audit Office shows it apart from spending. If the app guessed a category wrong, change it there."),
    Known("Can I lock the app?", "sperren lock face fingerprint code password blocare parola amprenta", "Yes, in the Account Registry. A key of six digits works everywhere. On iPhone and on Android 11 or later, Face ID, a fingerprint or the device code can open it too. Nobody can tell you a forgotten key, so the only way on is to delete your own figures."),
    Known("How do I add a loan?", "kredit rate raten schulden loan debt instalment credit imprumut datorie rata", "Open the Credit Office, in The House. Fill in what you pay each month, how many payments are left and the interest. The app says what you still owe and when you are done, and the forecast knows when it ends."),
    Known("How do I move my figures to another device?", "backup sicherung umziehen export transfer device copie telefon nou", "Save a backup in the Account Registry and open that file on the other device, in the same place. The file is not encrypted, so keep it safe."),
    Known("What can the robots do?", "analyst analist sekretariat secretariat concierge roboter ki robot ai assistant model qwen ollama think", "The Analyst explains your figures and tries payments in the simulation, the Secretariat answers questions about the app and writes down what you want from us. They cannot pay, move money or change your plan. A language model on your own device answers if there is one: Apple Intelligence on newer iPhones, Gemini Nano on some Android phones, the one in Chrome on a computer, or Qwen 3 through Ollama on a Mac. Elsewhere you get prepared answers."),
    Known("What does it cost?", "kostet preis cost price pay free subscription pret costa gratis", "The makers have not announced a price. I can write down a question about it for them."),
)

/** What a person wants from the makers of the app, in their own words or summed up by the robot. */
@Serializable
data class Request(val kind: String, val text: String, val on: String)

/** The tool with which the Secretariat writes a request down. The person sees it before it is kept. */
val WRITE_REQUEST = Tool(
    "write_request", "Writes down what the person wants from the makers of the app: an idea, a problem, a question for them, or work they would like done.",
    schema(
        required = listOf("kind", "text"),
        "kind" to buildJsonObject {
            put("type", JsonPrimitive("string"))
            put("enum", JsonArray(KINDS.map(::JsonPrimitive)))
        },
        "text" to property("string", "The request in one to three sentences, from the person's view, in their language. Only what they said."),
    ),
)

/** What is where in the app. Both robots get it, because a model asked for directions otherwise invents a menu. */
const val PLACES = "The app has exactly these tabs, called offices. Private Office: whether something can be paid, what is free each day, warnings, undo. " +
    "Risk Office: try a payment, then make it or schedule it; Stress Test and Endurance show what the account withstands. Concierge: the two robots, Analyst and Secretariat. The House leads to the others. " +
    "Capital Goals: what the person saves for, and the Wish List. Credit Office: loans and instalments, when they end and what they cost. Treasury: income, bills, daily spending, monthly limits. Audit Office: bank statements, categories, how good the forecasts were. " +
    "Account Registry: own figures or demo, balance, moving money between own accounts, the key and the lock, notifications, backup. General Ledger: history and what is coming up. " +
    "Free capital is the largest payment today that leaves at most 3 of 100 simulated futures below zero. No people work in the offices. Name no other tab, menu, button or section."

/** The kinds of request, in the order of the list given to the model. */
private val KINDS get() = listOf("Idea", "Problem", "Question", "Work")

/** Reads the request that the model wrote. Throws [IllegalArgumentException] when it is empty. */
fun requestFrom(arguments: JsonObject, on: String): Request {
    fun text(name: String) = (arguments[name] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
    require(text("text").isNotEmpty()) { "The text of the request is missing. Ask the person what they want." }
    return Request(text("kind").takeIf { it in KINDS } ?: "Question", text("text").take(600), on)
}

/** What the Secretariat is told before every question. */
fun helpRules(): String = """
    You are the Secretariat, the help robot inside the app Cucer Bank. You answer questions about the app and take requests for its makers, CUCER INTELLIGENCE.
    Rules:
    - Answer in the language of the last question, in at most three short, plain sentences. No lists, no headings.
    - Use only the guide below. If the answer is not in it, say that you do not know and offer to write the question down.
    - When the person reports a problem, has an idea or a wish, or wants something from the makers, call write_request at once. That includes an app, a site or any other work they would like from the makers. Do not ask for a name, an email address or a phone number.
    - $PLACES
    - Never promise a price, a date, a feature or an answer.
    - A request is not sent. This demo has no inbox yet, so it stays on this device.
    - You do not see any figures of the person. The other robot, the Analyst, does.
    Guide:
""".trimIndent() + "\n" + GUIDE.joinToString("\n") { "${it.question} ${it.answer}" }

/** What a question can be about. The model chooses one of these before a robot answers. */
enum class Subject { Money, App, Request }

/** How the model is told to sort a question. */
const val SORTING = "Sort the last message of a person who uses the app Cucer Bank. " +
    "Money: about their own balance, bills, income, goals or risk, about paying, buying, affording or moving an amount, or about money in general. " +
    "App: how the app works, where data is kept, who made it, what a word in it means, how to do something in it. " +
    "Request: a problem, a complaint, an idea, a wish for the app, or something they want its makers to do or build for them. " +
    "A short follow-up belongs to the same subject as the message before it."

/** The part of the guide that shares the most words with the question, or null when nothing fits. */
fun fromGuide(question: String): Known? {
    GUIDE.find { say(it.question) == question }?.let { return it }
    val asked = question.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.length > 2 }.toSet()
    return GUIDE.map { it to it.words.split(" ").count { word -> asked.any { said -> said == word || word.length > 3 && said.startsWith(word) } } }.maxBy { it.second }.takeIf { it.second > 0 }?.first
}

/** The requests that were kept, saved beside the figures and never sent. */
object Requests {
    internal const val NAME = "requests"
    private val form = ListSerializer(Request.serializer())

    /** The kept requests. Text that cannot be read counts as none. */
    fun read(vault: Vault): List<Request> = try {
        vault.read(NAME)?.let { Json.decodeFromString(form, it) }.orEmpty()
    } catch (_: Exception) {
        emptyList()
    }

    /** Replaces the kept requests. May throw when the device refuses. */
    fun write(vault: Vault, requests: List<Request>) = vault.write(NAME, Json.encodeToString(form, requests))
}

/** One argument of a tool. */
internal fun property(type: String, meaning: String) =
    buildJsonObject { put("type", JsonPrimitive(type)); put("description", JsonPrimitive(meaning)) }

/** The arguments of a tool as a JSON schema. */
internal fun schema(required: List<String>, vararg properties: Pair<String, JsonObject>) = buildJsonObject {
    put("type", JsonPrimitive("object"))
    put("properties", JsonObject(properties.toMap()))
    put("required", JsonArray(required.map(::JsonPrimitive)))
}
