/*
 * What an iPhone or iPad gives the app: Face ID or Touch ID, and the Files window.
 */
package com.cucer.bank

import kotlin.coroutines.resume
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.writeToURL
import platform.LocalAuthentication.LABiometryTypeFaceID
import platform.LocalAuthentication.LABiometryTypeTouchID
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.UIKit.UIColor
import platform.UIKit.UIView
import platform.UIKit.UIWindow
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTTypeCommaSeparatedText
import platform.UniformTypeIdentifiers.UTTypePlainText
import platform.darwin.NSObject
import platform.posix.memcpy

/** Face ID or Touch ID, with the code of the device as the way in when neither works. */
@OptIn(ExperimentalForeignApi::class)
internal object OwnerLock : ScreenLock {
    override val label: String get() {
        val context = LAContext()
        // The kind of reader is only known after asking whether it can be used.
        context.canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication, null)
        return when (context.biometryType) {
            LABiometryTypeFaceID -> "Face ID"
            LABiometryTypeTouchID -> "Touch ID"
            else -> "your passcode"
        }
    }

    private var covers = false
    private var curtain: UIView? = null

    override fun cover(on: Boolean) { covers = on }

    // The system takes its picture shortly after the app stops being active, and a plain view is there at once. The
    // question for the owner makes the app inactive too, which does no harm: only the locked screen is behind it.
    init {
        val center = NSNotificationCenter.defaultCenter
        center.addObserverForName(UIApplicationWillResignActiveNotification, null, NSOperationQueue.mainQueue) { _ ->
            val window = UIApplication.sharedApplication.windows.filterIsInstance<UIWindow>().firstOrNull { it.isKeyWindow() }
            if (covers && curtain == null && window != null) {
                curtain = UIView(window.bounds).apply { backgroundColor = UIColor.blackColor }.also(window::addSubview)
            }
        }
        center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) { _ ->
            curtain?.removeFromSuperview()
            curtain = null
        }
    }

    override suspend fun ask(): ScreenLock.Answer {
        val context = LAContext()
        if (!context.canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication, null)) return ScreenLock.Answer.Unavailable
        val yes = suspendCancellableCoroutine { result ->
            context.evaluatePolicy(LAPolicyDeviceOwnerAuthentication, "Show your figures") { yes, _ -> result.resume(yes) }
        }
        // The answer arrives on a thread of the system, and the screen may only be changed from the main one.
        return withContext(Dispatchers.Main) { if (yes) ScreenLock.Answer.Yes else ScreenLock.Answer.No }
    }
}

/** The Files window of the system. The app sees the one file that was chosen and no other. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class PickedDocuments(private val screen: () -> UIViewController) : Documents {
    // The picker holds its delegate weakly, so it must be kept here for as long as the window is open.
    private var delegate: Delegate? = null

    override suspend fun open(): ByteArray? {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeCommaSeparatedText, UTTypePlainText), asCopy = true)
        return show(picker)?.let { NSData.dataWithContentsOfURL(it) }?.toByteArray()
    }

    override suspend fun save(name: String, text: String): Boolean {
        val file = NSURL.fileURLWithPath(NSTemporaryDirectory() + name)
        check(NSString.create(string = text).writeToURL(file, atomically = true, encoding = NSUTF8StringEncoding, error = null)) { "The file could not be written" }
        return show(UIDocumentPickerViewController(forExportingURLs = listOf(file), asCopy = true)) != null
    }

    /** Opens the window and waits until the person chose a file or closed it, which gives null. */
    private suspend fun show(picker: UIDocumentPickerViewController): NSURL? = suspendCancellableCoroutine { result ->
        val waiting = Delegate { url -> delegate = null; if (result.isActive) result.resume(url) }
        delegate = waiting
        picker.delegate = waiting
        screen().presentViewController(picker, animated = true, completion = null)
    }

    /** Receives the answer of the Files window and passes on the chosen file, or null. */
    private class Delegate(private val done: (NSURL?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) = done(didPickDocumentsAtURLs.firstOrNull() as? NSURL)
        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = done(null)
    }
}

/** Copies the content of a file from Apple's form into the one that the shared code reads. */
@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray = ByteArray(length.toInt()).also { bytes ->
    if (bytes.isNotEmpty()) bytes.usePinned { memcpy(it.addressOf(0), this.bytes, length) }
}
