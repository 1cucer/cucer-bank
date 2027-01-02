/*
 * The way into the app in a browser, with the few lines of JavaScript that storage and files need there.
 */
package com.cucer.bank

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlin.coroutines.resume
import kotlin.io.encoding.Base64
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Draws the app into the page, once the saved texts are decrypted. A browser offers no screen lock here, so its setting
 * does not appear.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun main() { Arrival.from(takeFrom()); BrowserVault.open { vault -> ComposeViewport(viewportContainerId = "app") {
    // The first picture is there, so the line of text that stood in for it can go.
    LaunchedEffect(Unit) { withFrameNanos {}; stopWaiting() }
    App(remember { Device(vault, BrowserDocuments, drawing = Drawing(calm = wantsCalm()), mind = SmallMind(ChromeModel), doors = Doors(isLocal()) { false }) })
} } }

/**
 * Removes the text that the page shows while the app loads, and hands the keyboard to the app. Otherwise a key could be
 * typed only after a first click somewhere.
 */
private fun stopWaiting(): Unit = js(
    """{
        const wait = document.getElementById("wait"); if (wait) wait.remove();
        for (const part of document.querySelectorAll("#app *")) { const canvas = part.shadowRoot && part.shadowRoot.querySelector("canvas"); if (canvas) canvas.focus(); }
    }""",
)
/** The product named in the address of the page, or null. It is taken out of the address, so that a copied or reloaded page has none. */
private fun takeFrom(): String? = js(
    """{
        const address = new URL(location.href), from = address.searchParams.get("from");
        if (address.searchParams.has("from")) { address.searchParams.delete("from"); history.replaceState(history.state, "", address); }
        return from;
    }""",
)
/** Whether the page comes from this very computer, as it does while the app is being made. */
private fun isLocal(): Boolean = js("['localhost', '127.0.0.1'].includes(location.hostname)")
/** Whether the person asked the browser for less motion. */
private fun wantsCalm(): Boolean = js("window.matchMedia('(prefers-reduced-motion: reduce)').matches")

/** The browser's file window for reading, and an ordinary download for writing. Nothing is uploaded anywhere. */
private object BrowserDocuments : Documents {
    override suspend fun open(): ByteArray? = suspendCancellableCoroutine { result ->
        pickFile { content -> if (result.isActive) result.resume(content?.let(Base64::decode)) }
    }

    override suspend fun save(name: String, text: String): Boolean { download(name, text); return true }
}

/** Gives [done] the content of the chosen file as Base64, which crosses from JavaScript as plain text, or null. */
private fun pickFile(done: (String?) -> Unit): Unit = js(
    """{
        const input = document.createElement("input");
        input.type = "file";
        input.accept = ".csv,.txt,text/csv,text/plain";
        input.oncancel = () => done(null);
        input.onchange = () => {
            const file = input.files[0];
            if (!file) { done(null); return; }
            const reader = new FileReader();
            reader.onload = () => done(reader.result.substring(reader.result.indexOf(",") + 1));
            reader.onerror = () => done(null);
            reader.readAsDataURL(file);
        };
        input.click();
    }""",
)

/** Offers [text] as a download. The text is handed over inside the browser and never leaves the computer. */
private fun download(name: String, text: String): Unit = js(
    """{
        const link = document.createElement("a");
        link.href = URL.createObjectURL(new Blob([text], { type: "text/csv;charset=utf-8" }));
        link.download = name;
        link.click();
        setTimeout(() => URL.revokeObjectURL(link.href), 10000);
    }""",
)
