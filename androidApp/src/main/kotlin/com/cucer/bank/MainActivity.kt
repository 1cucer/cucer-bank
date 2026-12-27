/*
 * The way into the app on Android, and what Android gives it: storage, file windows and the screen lock.
 */
package com.cucer.bank

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import android.animation.ValueAnimator
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.annotation.RequiresApi
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine

/** The one screen of the Android app. It draws behind the system bars and shows the shared code. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        val device = Device(
            PreferencesVault(getSharedPreferences("bank", Context.MODE_PRIVATE)),
            PickedDocuments(this),
            // Before Android 11 one question could not accept both a fingerprint and the code of the device.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) OwnerLock(this) else null,
            // Whoever turns animations off in the system settings gets none here either.
            Drawing(calm = !ValueAnimator.areAnimatorsEnabled(), keepsPictures = true),
        )
        setContent { App(device) }
    }
}

/** Keeps the texts in the app's private preferences. The manifest keeps them out of cloud backups. */
private class PreferencesVault(private val preferences: SharedPreferences) : Vault {
    override fun read(name: String): String? = preferences.getString(name, null)
    override fun write(name: String, text: String) = preferences.edit().putString(name, text).apply()
}

/** The file window of the system. The app sees the one file that was chosen and needs no permission for others. */
private class PickedDocuments(private val activity: ComponentActivity) : Documents {
    /**
     * The question that is still open. Android answers it later and elsewhere, so the answer is kept a place
     * here.
     */
    private var waiting: CompletableDeferred<Uri?>? = null
    // Android wants both file windows registered while the screen is being created, long before one is needed.
    private val opener = activity.registerForActivityResult(OpenDocument()) { waiting?.complete(it) }
    private val creator = activity.registerForActivityResult(CreateDocument("text/csv")) { waiting?.complete(it) }

    // Many file managers do not know CSV by its proper name, so any file can be chosen and the reader decides.
    override suspend fun open(): ByteArray? = opener.ask(arrayOf("*/*"))?.let { uri ->
        activity.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    }

    override suspend fun save(name: String, text: String): Boolean {
        val uri = creator.ask(name) ?: return false
        checkNotNull(activity.contentResolver.openOutputStream(uri)).use { it.write(text.encodeToByteArray()) }
        return true
    }

    /** Opens a file window and waits for the answer. A question that was still open is dropped first. */
    private suspend fun <T> ActivityResultLauncher<T>.ask(input: T): Uri? {
        waiting?.cancel()
        val answer = CompletableDeferred<Uri?>().also { waiting = it }
        launch(input)
        return answer.await()
    }
}

/** A face or a fingerprint, with the code of the device as the way in when neither works. */
@RequiresApi(Build.VERSION_CODES.R)
private class OwnerLock(private val activity: ComponentActivity) : ScreenLock {
    override val label = "your screen lock"

    override suspend fun ask(): ScreenLock.Answer {
        val state = activity.getSystemService(BiometricManager::class.java).canAuthenticate(ALLOWED)
        if (state == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED || state == BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE) return ScreenLock.Answer.Unavailable
        return suspendCancellableCoroutine { result ->
            val cancel = CancellationSignal().also { signal -> result.invokeOnCancellation { signal.cancel() } }
            BiometricPrompt.Builder(activity).setTitle("Cucer Bank").setSubtitle("Show your figures").setAllowedAuthenticators(ALLOWED).build()
                .authenticate(cancel, activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    // A finger that is not recognised is not an answer yet: the system lets the person try again.
                    override fun onAuthenticationSucceeded(ignored: BiometricPrompt.AuthenticationResult?) = answer(ScreenLock.Answer.Yes)
                    override fun onAuthenticationError(code: Int, message: CharSequence?) = answer(ScreenLock.Answer.No)
                    private fun answer(answer: ScreenLock.Answer) { if (result.isActive) result.resume(answer) }
                })
        }
    }

    private companion object {
        /** What counts as the owner: any face or fingerprint that Android accepts, or the code of the device. */
        const val ALLOWED = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    }
}
