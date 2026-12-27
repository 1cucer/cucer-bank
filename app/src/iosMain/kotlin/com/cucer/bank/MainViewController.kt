/*
 * The way into the app on iPhone and iPad.
 */
package com.cucer.bank

import androidx.compose.ui.window.ComposeUIViewController
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIViewController

// Builds the screen that the small Swift app shows. Everything on it is shared code.
@Suppress("FunctionName", "unused") // Called from Swift.
fun MainViewController(): UIViewController {
    // The file window must open on top of the app's own screen, which does not exist yet at this point.
    lateinit var screen: UIViewController
    val device = Device(DefaultsVault, PickedDocuments { screen }, OwnerLock, Drawing(calm = UIAccessibilityIsReduceMotionEnabled()))
    screen = ComposeUIViewController { App(device) }
    return screen
}

/**
 * Keeps the texts in the app's own defaults, which other apps cannot read. They are part of a backup of the
 * device, if the person makes one.
 */
private object DefaultsVault : Vault {
    private val defaults = NSUserDefaults.standardUserDefaults
    override fun read(name: String): String? = defaults.stringForKey(name)
    override fun write(name: String, text: String) = defaults.setObject(text, name)
}
