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

/** Draws the app into the page. A browser offers no screen lock here, so its setting does not appear. */
@OptIn(ExperimentalComposeUiApi::class)
fun main() = ComposeViewport(viewportContainerId = "app") {
    // The first picture is there, so the line of text that stood in for it can go.
    LaunchedEffect(Unit) { withFrameNanos {}; stopWaiting() }
    App(remember { Device(BrowserVault, BrowserDocuments, drawing = Drawing(calm = wantsCalm())) })
}

/** Removes the text that the page shows while the app loads. */
private fun stopWaiting(): Unit = js("{ const wait = document.getElementById('wait'); if (wait) wait.remove() }")
/** Whether the person asked the browser for less motion. */
private fun wantsCalm(): Boolean = js("window.matchMedia('(prefers-reduced-motion: reduce)').matches")

/**
 * Keeps the texts in this browser's storage for this site. A browser may refuse, as in a private window or
 * an embedded page. The refusal is passed on as an error, so that the app can say that nothing is saved.
 */
private object BrowserVault : Vault {
    override fun read(name: String): String? {
        check(canStore()) { "This browser does not allow storage" }
        return getItem("cucer-bank.$name")
    }

    override fun write(name: String, text: String) = check(setItem("cucer-bank.$name", text)) { "This browser did not store the text" }
}

/**
 * Whether this browser lets the page keep anything at all. Asking is already refused in some browsers, hence
 * the try.
 */
private fun canStore(): Boolean = js("{ try { return window.localStorage != null } catch (e) { return false } }")
/** Reads one text from the browser's storage. */
private fun getItem(name: String): String? = js("window.localStorage.getItem(name)")
/** Keeps one text, and says whether that worked. It fails for example when the storage is full. */
private fun setItem(name: String, text: String): Boolean =
    js("{ try { window.localStorage.setItem(name, text); return true } catch (e) { return false } }")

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
