/*
 * The Ask tab: a line to write a question, the two robots to choose from, and what they said.
 */
package com.cucer.bank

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
    Title("Ask a robot")
    Choices(Robot.entries, talk.robot, { it.title }, talk::choose)
    Small(
        if (talk.model != null) "An AI on this device answers (${talk.model}). It can be wrong. Your figures do not leave the device."
        else "Prepared answers, worked out by the app without AI.",
        Modifier.padding(top = 12.dp),
    )
    talk.offer?.let { name ->
        Buttons { Pill(if (talk.isFetching) "Downloading $name…" else "Download $name", talk::fetch, enabled = !talk.isFetching) }
        Small("Your device can run an AI itself. The model is free and may take several gigabytes, so use Wi-Fi.", Modifier.padding(top = 8.dp))
    }
    var question by rememberSaveable { mutableStateOf("") }
    fun send() { if (!talk.isBusy && question.isNotBlank()) { talk.ask(question); question = "" } }
    Field(
        "Your question", question, { question = it }, Modifier.padding(top = 14.dp),
        hint = STARTERS.getValue(talk.robot).first(), longest = LONGEST_QUESTION, onDone = ::send,
    )
    Buttons {
        if (talk.isBusy) Pill("Stop", talk::stop) else Pill("Send", ::send, primary = true, enabled = question.isNotBlank())
        if (talk.exchanges.isNotEmpty() && !talk.isBusy) Pill("Clear", talk::clear)
    }
    if (talk.exchanges.isEmpty()) Buttons { for (each in STARTERS.getValue(talk.robot)) Pill(each, { talk.ask(each) }) }

    for (exchange in talk.exchanges.asReversed()) {
        Column(Modifier.padding(top = 24.dp)) {
            BasicText(
                exchange.question,
                Modifier.fillMaxWidth().background(Palette.Door, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp), type.body(),
            )
            Column(Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                Small(exchange.robot.title)
                BasicText(exchange.answer ?: "Thinking…", Modifier.padding(top = 4.dp), type.body(18.sp))
            }
            exchange.tried?.let { tried ->
                // The model may have put it badly. The app's own sentence is always there to compare.
                if (!exchange.prepared) Small("Worked out by the app: ${tried.sentence}", Modifier.padding(top = 10.dp))
                Buttons { Pill("See it on the sky", { state.show(tried); onShow() }) }
            }
            if (exchange.robot == Robot.Help && exchange.answer != null && talk.draft == null) {
                Buttons { Pill("Write this down for the makers", { talk.writeDown(exchange.question) }) }
            }
        }
    }
}

/** What the person wants from the makers: the request that is being written, and those that were kept. */
@Composable
fun RequestList(talk: Talk, files: Files?) {
    Title("For the makers")
    Small(
        "Tell the help desk what you miss, what went wrong or what you want from us. This demo has no inbox yet: a request stays on this device " +
            "until you save it as a file and send it yourself.",
        Modifier.padding(top = 10.dp),
    )
    talk.draft?.let { draft ->
        Line(draft.text, "${draft.kind}, not kept yet", "") {
            Pill("Keep it", talk::keepDraft, primary = true)
            Pill("Drop it", talk::dropDraft)
        }
    }
    talk.news?.let { Small(it, Modifier.padding(top = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }) }
    for (request in talk.requests.asReversed()) Line(request.text, "${request.kind}, ${request.on}", "") {
        files?.let { Pill("Save as file", { it.save(request) }) }
        Pill("Delete", { talk.remove(request) })
    }
}

/** Room for a real question, unlike the names and amounts in the other fields. */
private const val LONGEST_QUESTION = 300
