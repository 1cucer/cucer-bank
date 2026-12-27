package com.cucer.bank

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlin.coroutines.resume
import kotlin.io.encoding.Base64
import kotlinx.coroutines.suspendCancellableCoroutine

@OptIn(ExperimentalComposeUiApi::class)
fun main() = ComposeViewport(viewportContainerId = "app") { App(Device(BrowserVault, BrowserDocuments)) }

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

private fun canStore(): Boolean = js("{ try { return window.localStorage != null } catch (e) { return false } }")
private fun getItem(name: String): String? = js("window.localStorage.getItem(name)")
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

private fun download(name: String, text: String): Unit = js(
    """{
        const link = document.createElement("a");
        link.href = URL.createObjectURL(new Blob([text], { type: "text/csv;charset=utf-8" }));
        link.download = name;
        link.click();
        setTimeout(() => URL.revokeObjectURL(link.href), 10000);
    }""",
)
