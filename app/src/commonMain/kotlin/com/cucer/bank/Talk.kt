/*
 * The conversation with the two robots: who answers, what the model may ask the app, and what becomes of its
 * answer before anybody sees it.
 */
package com.cucer.bank

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The two robots of the Concierge. The Analyst explains the figures, the Secretariat answers for the app. Each knows only its own subject. A question goes to the one it belongs to, whichever was chosen. */
enum class Robot(val title: String) { Money("Analyst"), Help("Secretariat") }

/** A question and what came back. [answer] is null while the robot is still at it. */
data class Exchange(
    val question: String,
    val robot: Robot,
    val answer: String? = null,
    /** A payment that was simulated for this answer. */
    val tried: Tried? = null,
    /** True when the words come from the app itself and not from a model. */
    val prepared: Boolean = false,
)

/**
 * The conversation about the account that is open. Its answers hold figures, so another account, the other bank or a
 * fresh start each begin a new one.
 */
@Composable
fun rememberTalk(state: BankState, mind: Mind?, vault: Vault): Talk {
    val scope = rememberCoroutineScope()
    val talk = remember(state, state.showsOwn, state.selected, state.beginnings) { Talk(scope, state, mind, vault) }
    DisposableEffect(talk) { onDispose { talk.stop() } }
    return talk
}

/** Talks to the person about [state]. Without a [mind], or when it fails, prepared answers take its place. */
@Stable
class Talk(private val scope: CoroutineScope, private val state: BankState, private val mind: Mind?, private val vault: Vault) {
    /** The robot the next question goes to. */
    var robot by mutableStateOf(Robot.Money)
        private set
    /** Everything said so far, the oldest first. It is gone when the app closes. */
    var exchanges by mutableStateOf(emptyList<Exchange>())
        private set
    /** The model that answers, or null for prepared answers. */
    var model by mutableStateOf<String?>(null)
        private set
    /** A model that the device could download, or null. */
    var offer by mutableStateOf<String?>(null)
        private set
    /** True while the device downloads it. */
    var isFetching by mutableStateOf(false)
        private set
    /** A request that was written down and waits for the person's yes. */
    var draft by mutableStateOf<Request?>(null)
        private set
    /** The requests the person kept. */
    var requests by mutableStateOf(Requests.read(vault))
        private set
    /** What became of the last request, when there is something to say. */
    var news by mutableStateOf<String?>(null)
        private set

    /** Says what became of a request outside of the app. */
    fun tell(news: String) { this.news = news }

    private var work by mutableStateOf<Job?>(null)
    val isBusy get() = work != null

    /** Looks whether a model is ready. */
    suspend fun look() {
        model = findModel()
        offer = if (model != null) null else try { mind?.offer() } catch (stop: CancellationException) { throw stop } catch (_: Exception) { null }
    }

    /** Lets the device download the model it offers. Prepared answers go on meanwhile. */
    fun fetch() {
        if (isFetching) return
        isFetching = true
        scope.launch {
            try { mind?.fetch() } catch (stop: CancellationException) { throw stop } catch (_: Exception) { news = say("The model could not be downloaded. Try again later.") } finally { isFetching = false }
            look()
        }
    }

    private suspend fun findModel(): String? = try {
        mind?.ready()
    } catch (stop: CancellationException) {
        throw stop
    } catch (_: Exception) {
        null
    }

    /** Lets the person choose who answers next. */
    fun choose(robot: Robot) { this.robot = robot }

    /** Puts a question to the chosen robot. */
    fun ask(question: String) {
        val text = question.trim()
        if (text.isEmpty() || isBusy) return
        val at = exchanges.size
        exchanges = exchanges + Exchange(text, robot)
        news = null
        lateinit var job: Job
        job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                model = findModel()
                put(at, answer(text, exchanges.take(at)))
            } finally {
                // A question that was stopped ends a moment later. By then the robot may be at work on the next one.
                if (work === job) work = null
            }
        }
        work = job
        job.start()
    }

    /** Stops the robot. The question goes with it, since it has no answer. */
    fun stop() {
        work?.cancel()
        work = null
        exchanges = exchanges.filter { it.answer != null }
    }

    /** Forgets the conversation. It holds figures of the account it was about. */
    fun clear() { stop(); exchanges = emptyList(); draft = null; news = null }

    private fun put(at: Int, exchange: Exchange) {
        // After a stop or a clear there is no place for a late answer any more.
        if (at in exchanges.indices) exchanges = exchanges.toMutableList().apply { set(at, exchange) }
    }

    private suspend fun answer(question: String, before: List<Exchange>): Exchange = try {
        if (model == null) prepared(question) else thought(question, before)
    } catch (stop: CancellationException) {
        throw stop
    } catch (_: Exception) {
        // Whatever goes wrong inside a model, the person still gets an answer.
        prepared(question)
    }

    /** Finds out what the question is about and calls the robot for it. */
    private suspend fun sort(question: String, before: List<Exchange>): Subject {
        val last = before.lastOrNull()?.let { "Message before, about ${if (it.robot == Robot.Money) "Money" else "App"}: ${it.question}\n" }.orEmpty()
        val subject = Subject.valueOf(requireNotNull(mind).choose(listOf(Said.Rules(SORTING), Said.Person("${last}Last message: $question")), Subject.entries.map { it.name }))
        robot = if (subject == Subject.Money) Robot.Money else Robot.Help
        return subject
    }

    /** An answer from the model, checked. */
    private suspend fun thought(question: String, before: List<Exchange>): Exchange {
        val subject = sort(question, before)
        val robot = robot
        val tools = listOf(if (robot == Robot.Money) TRY_PAYMENT else WRITE_REQUEST)
        val said = mutableListOf<Said>(Said.Rules(if (robot == Robot.Money) state.moneyRules() else helpRules()))
        // Only what was said to this robot. The Secretariat must not get to see figures.
        for (old in before.filter { it.robot == robot && it.answer != null }.takeLast(MEMORY)) {
            said += Said.Person(old.question)
            old.tried?.let { said += Said.Result(TRY_PAYMENT.name, it.forModel) }
            said += Said.Robot(old.answer.orEmpty())
        }
        // Said again beside the question, because the rules and the facts are in English and pull the answer that way.
        said += Said.Person("$question\n\n(Answer in the language of this question.)")

        var tried: Tried? = null
        var written: Request? = null
        repeat(ROUNDS) {
            val reply = requireNotNull(mind).answer(said, tools)
            if (reply.calls.isEmpty()) {
                // The app says this itself. A model likes to add that somebody will get in touch.
                written?.let { draft = it; return Exchange(question, robot, say(WRITTEN), prepared = true) }
                // A request must not get lost because the model only talked about it.
                if (subject == Subject.Request) { writeDown(question); return Exchange(question, robot, say(WRITTEN), prepared = true) }
                val text = reply.text.trim()
                if (text.isNotEmpty() && onlyKnownNumbers(text, said.map { it.text })) return Exchange(question, robot, text, tried)
                tried?.let { return Exchange(question, robot, it.sentence, it, prepared = true) }
                return prepared(question, robot)
            }
            said += reply
            for (call in reply.calls) {
                said += Said.Result(call.name, try {
                    when (call.name) {
                        TRY_PAYMENT.name -> state.tryFor(call.arguments).also { tried = it }.forModel
                        WRITE_REQUEST.name -> {
                            written = requestFrom(call.arguments, state.today.toString())
                            "Written down. The person now sees it and decides whether to keep it. It is not sent to anybody."
                        }
                        else -> "There is no such tool."
                    }
                } catch (reason: IllegalArgumentException) {
                    "Not possible: ${reason.message}"
                } + "\n\n(Now answer in the language of this question: $question)")
            }
        }
        written?.let { draft = it; return Exchange(question, robot, say(WRITTEN), prepared = true) }
        return tried?.let { Exchange(question, robot, it.sentence, it, prepared = true) } ?: prepared(question, robot)
    }

    /** An answer without a model. The Secretariat offers to write down whatever it does not know. */
    private fun prepared(question: String, robot: Robot = this.robot): Exchange {
        if (robot == Robot.Money) {
            val (text, tried) = state.plainAnswer(question)
            return Exchange(question, robot, text, tried, prepared = true)
        }
        val known = fromGuide(question)
        if (known == null) draft = Request("Question", question, state.today.toString())
        return Exchange(question, robot, known?.let { say(it.answer) } ?: (say("I have no answer to that.") + " " + say(WRITTEN)), prepared = true)
    }

    /** Writes the person's own words down as a request, whatever the robot made of them. */
    fun writeDown(question: String) { draft = Request("Question", question, state.today.toString()); news = null }

    /** Keeps the request on this device. */
    fun keepDraft() {
        val request = draft ?: return
        if (store(requests + request)) { draft = null; news = say("Kept on this device. It was not sent.") }
    }

    /** Forgets the request that was written down. */
    fun dropDraft() { draft = null }

    /** Deletes a kept request. */
    fun remove(request: Request) { store(requests - request) }

    /** Deletes all kept requests and the conversation. False when the device refused. */
    fun erase(): Boolean { clear(); return store(emptyList()) }

    private fun store(next: List<Request>): Boolean = try {
        Requests.write(vault, next)
        requests = next
        true
    } catch (_: Exception) {
        news = say(BankState.CANNOT_SAVE)
        false
    }

    companion object {
        /** How many earlier questions a robot remembers. */
        private const val MEMORY = 4
        /** How often a model may use a tool before it has to answer. */
        private const val ROUNDS = 4
        private const val WRITTEN = "I wrote it down under “Correspondence”. Nothing is sent. Read it and decide whether to keep it."
    }
}
