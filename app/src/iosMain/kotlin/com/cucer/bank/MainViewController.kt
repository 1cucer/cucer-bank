package com.cucer.bank

import androidx.compose.ui.window.ComposeUIViewController
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIViewController

@Suppress("FunctionName", "unused") // Called from Swift.
fun MainViewController(): UIViewController {
    // The file window must open on top of the app's own screen, which does not exist yet at this point.
    lateinit var screen: UIViewController
    val device = Device(DefaultsVault, PickedDocuments { screen }, OwnerLock)
    screen = ComposeUIViewController { App(device) }
    return screen
}

/** Keeps the texts in the app's own defaults, which other apps cannot read. */
private object DefaultsVault : Vault {
    private val defaults = NSUserDefaults.standardUserDefaults
    override fun read(name: String): String? = defaults.stringForKey(name)
    override fun write(name: String, text: String) = defaults.setObject(text, name)
}
