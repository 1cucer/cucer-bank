/*
 * The Ask tab: a line to write a question, the two robots to choose from, and what they said.
 */
package com.cucer.bank

import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Questions to start with, so that nobody faces an empty line without an idea. */
private val STARTERS = mapOf(
    Robot.Money to listOf("Can I pay 300 tomorrow?", "Is there any danger?", "What bills do I have?"),
    Robot.Help to listOf("Where are my figures kept?", "How do I read the red sky?", "How good are the forecasts?"),
)

/** The conversation, the newest answer on top. [onShow] opens Simulate after a tried payment was put on the sky. */
@Composable
fun Conversation(talk: Talk, state: BankState, onShow: () -> Unit) {
    val type = LocalType.current
    LaunchedEffect(talk) { talk.look() }
    Title(say("Ask a robot"))
    Choices(Robot.entries, talk.robot, { say(it.title) }, talk::choose)
    Small(
        talk.model?.let { say("An AI on this device answers ({0}). It can be wrong. Your figures do not leave the device.", it) }
            ?: say("Prepared answers, worked out by the app without AI."),
        Modifier.padding(top = 12.dp),
    )
    talk.offer?.let { name ->
        Buttons { Pill(if (talk.isFetching) say("Downloading {0}…", name) else say("Download {0}", name), talk::fetch, enabled = !talk.isFetching) }
        Small(say("Your device can run an AI itself. The model is free and may take several gigabytes, so use Wi-Fi."), Modifier.padding(top = 8.dp))
    }
    var question by rememberSaveable { mutableStateOf("") }
    fun send() { if (!talk.isBusy && question.isNotBlank()) { talk.ask(question); question = "" } }
    Field(
        say("Your question"), question, { question = it }, Modifier.padding(top = 14.dp),
        hint = say(STARTERS.getValue(talk.robot).first()), longest = LONGEST_QUESTION, onDone = ::send,
    )
    Buttons {
        if (talk.isBusy) Pill(say("Stop"), talk::stop) else Pill(say("Send"), ::send, primary = true, enabled = question.isNotBlank())
        if (talk.exchanges.isNotEmpty() && !talk.isBusy) Pill(say("Clear"), talk::clear)
    }
    if (talk.exchanges.isEmpty()) Buttons { for (each in STARTERS.getValue(talk.robot)) say(each).let { question -> Pill(question, { talk.ask(question) }) } }

    for (exchange in talk.exchanges.asReversed()) {
        Column(Modifier.padding(top = 24.dp)) {
            BasicText(
                exchange.question,
                Modifier.fillMaxWidth().background(Palette.Door, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp), type.body(),
            )
            Column(Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                Small(say(exchange.robot.title))
                BasicText(exchange.answer ?: say("Thinking…"), Modifier.padding(top = 4.dp), type.body(18.sp))
            }
            exchange.tried?.let { tried ->
                // The model may have put it badly. The app's own sentence is always there to compare.
                if (!exchange.prepared) Small(say("Worked out by the app: {0}", tried.sentence), Modifier.padding(top = 10.dp))
                Buttons { Pill(say("See it on the sky"), { state.show(tried); onShow() }) }
            }
            if (exchange.robot == Robot.Help && exchange.answer != null && talk.draft == null) {
                Buttons { Pill(say("Write this down for the makers"), { talk.writeDown(exchange.question) }) }
            }
        }
    }
}

/**
 * The public address of the makers. While it is empty, the app offers no way to send a request and says so. Filling it
 * in is all it takes to change that.
 */
const val MAKERS_ADDRESS = ""

/** A link that opens the mail program with the request written out. Nothing leaves before the person presses send there. */
fun mailTo(address: String, request: Request): String {
    /** Everything but letters, digits and a few signs is written as bytes, as the rules for mail links ask. */
    fun String.escaped() = encodeToByteArray().joinToString("") { byte ->
        val sign = byte.toInt().toChar()
        if (sign in 'a'..'z' || sign in 'A'..'Z' || sign in '0'..'9' || sign in "-_.~") sign.toString()
        else "%" + (byte.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0')
    }
    return "mailto:$address?subject=${"Cucer Bank: ${request.kind}".escaped()}&body=${request.text.escaped()}"
}

/**
 * What the person wants from the makers: the request that is being written, and those that were kept. With an
 * [address] they can be sent by mail.
 */
@Composable
fun RequestList(talk: Talk, files: Files?, address: String = MAKERS_ADDRESS) {
    val links = LocalUriHandler.current
    Title(say("Correspondence"))
    Small(
        if (address.isEmpty()) say("Tell the Secretariat what you miss, what went wrong or what you want from us. This demo has no inbox yet: a request stays on this device until you save it as a file and send it yourself.")
        else say("Tell the Secretariat what you miss, what went wrong or what you want from us. A request stays on this device until you send it from your own mail program."),
        Modifier.padding(top = 10.dp),
    )
    talk.draft?.let { draft ->
        Line(draft.text, say(draft.kind) + ", " + say("not kept yet"), "") {
            Pill(say("Keep it"), talk::keepDraft, primary = true)
            Pill(say("Drop it"), talk::dropDraft)
        }
    }
    talk.news?.let { Small(it, Modifier.padding(top = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }) }
    for (request in talk.requests.asReversed()) Line(request.text, say(request.kind) + ", " + request.on, "") {
        if (address.isNotEmpty()) Pill(say("Send by email"), {
            // A device without a mail program refuses. The request stays, and can still be saved as a file.
            try { links.openUri(mailTo(address, request)) } catch (_: Exception) { talk.tell(say("No mail program opened. Save the request as a file instead.")) }
        }, primary = true)
        files?.let { Pill(say("Save as file"), { it.save(request) }) }
        Pill(say("Delete"), { talk.remove(request) })
    }
}

/** Room for a real question, unlike the names and amounts in the other fields. */
private const val LONGEST_QUESTION = 300
