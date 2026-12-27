package com.cucer.bank

import androidx.compose.ui.window.ComposeUIViewController
import platform.Foundation.NSUserDefaults

@Suppress("FunctionName", "unused") // Called from Swift.
fun MainViewController() = ComposeUIViewController { App(DefaultsVault) }

/** Keeps the texts in the app's own defaults, which other apps cannot read. */
private object DefaultsVault : Vault {
    private val defaults = NSUserDefaults.standardUserDefaults
    override fun read(name: String): String? = defaults.stringForKey(name)
    override fun write(name: String, text: String) = defaults.setObject(text, name)
}
