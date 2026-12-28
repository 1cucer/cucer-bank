package com.cucer.bank

import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * The model that Chrome brings along on a computer. It answers inside the browser. Other browsers do not have it, and
 * then this one is never ready.
 */
internal object ChromeModel : PlainModel {
    override val name = "Gemini Nano in Chrome"

    override suspend fun state(): PlainModel.State = when (wait { chromeState(it) }) {
        "available" -> PlainModel.State.Ready
        "downloadable", "downloading" -> PlainModel.State.Downloadable
        else -> PlainModel.State.Unavailable
    }

    override suspend fun fetch() = check(wait { chromeFetch(it) } != null) { "Chrome did not download the model" }

    override suspend fun reply(rules: String, text: String, options: List<String>): String? =
        wait { chromeReply(rules, text, options.joinToString("\n"), it) }

    /** Waits for a JavaScript function that calls back once. */
    private suspend fun wait(work: ((String?) -> Unit) -> Unit): String? =
        suspendCancellableCoroutine { result -> work { if (result.isActive) result.resume(it) } }
}

// Chrome wants to know the languages beforehand. These two are the ones the app and its model have in common.

private fun chromeState(done: (String?) -> Unit): Unit = js(
    """{
        if (!("LanguageModel" in window)) { done(null); return; }
        const text = [{ type: "text", languages: ["en", "de"] }];
        LanguageModel.availability({ expectedInputs: text, expectedOutputs: text }).then(done, () => done(null));
    }""",
)

private fun chromeFetch(done: (String?) -> Unit): Unit = js(
    """{
        const text = [{ type: "text", languages: ["en", "de"] }];
        LanguageModel.create({ expectedInputs: text, expectedOutputs: text }).then(it => { it.destroy(); done("done"); }, () => done(null));
    }""",
)

/** [options] are separated by line breaks. When there are any, Chrome can answer with nothing else. */
private fun chromeReply(rules: String, question: String, options: String, done: (String?) -> Unit): Unit = js(
    """{
        const text = [{ type: "text", languages: ["en", "de"] }];
        (async () => {
            const session = await LanguageModel.create({ expectedInputs: text, expectedOutputs: text, initialPrompts: [{ role: "system", content: rules }] });
            try {
                if (!options) return await session.prompt(question);
                return JSON.parse(await session.prompt(question, { responseConstraint: { type: "string", enum: options.split("\n") } }));
            } finally { session.destroy(); }
        })().then(done, () => done(null));
    }""",
)
