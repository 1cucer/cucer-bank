package com.cucer.bank

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport

@OptIn(ExperimentalComposeUiApi::class)
fun main() = ComposeViewport(viewportContainerId = "app") { App(BrowserVault) }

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
