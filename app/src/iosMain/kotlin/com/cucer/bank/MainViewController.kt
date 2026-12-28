/*
 * The way into the app on iPhone and iPad.
 */
package com.cucer.bank

import androidx.compose.ui.window.ComposeUIViewController
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIViewController

// Builds the screen that the small Swift app shows. Everything on it is shared code. Swift brings the [Sealer], because
// Apple offers its encryption to Swift only.
@Suppress("FunctionName", "unused") // Called from Swift.
fun MainViewController(sealer: Sealer, model: AppleModel): UIViewController {
    // The file window must open on top of the app's own screen, which does not exist yet at this point.
    lateinit var screen: UIViewController
    val device = Device(SealedVault(DefaultsVault, sealer), PickedDocuments { screen }, OwnerLock, Drawing(calm = UIAccessibilityIsReduceMotionEnabled()), SmallMind(AppleIntelligence(model)), PhoneReminders)
    screen = ComposeUIViewController { App(device) }
    return screen
}

/**
 * Keeps the texts in the app's own defaults, which other apps cannot read. They are part of a backup of the
 * device, if the person makes one, and stay encrypted there.
 */
private object DefaultsVault : Vault {
    private val defaults = NSUserDefaults.standardUserDefaults
    override fun read(name: String): String? = defaults.stringForKey(name)
    override fun write(name: String, text: String) = defaults.setObject(text, name)
    override fun remove(name: String) = defaults.removeObjectForKey(name)
}
