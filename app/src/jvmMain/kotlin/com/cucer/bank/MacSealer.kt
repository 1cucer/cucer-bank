package com.cucer.bank

import java.io.IOException
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64

/**
 * The storage of the desktop app: encrypted files on a Mac. Windows and Linux are not built yet and keep plain files,
 * which [Vault.isSealed] says openly.
 */
fun ownVault(): Vault = FileVault().let { if ("mac" in System.getProperty("os.name").lowercase()) SealedVault(it, MacSealer()) else it }

/**
 * Encrypts with AES-GCM and a key that is kept in the keychain of the Mac under the name [service].
 *
 * This protects the file wherever it is copied: a backup, another disk, another account. It does not protect it from a
 * program that already runs as this person with their keychain open, because such a program can ask for the key as well.
 */
class MacSealer(private val service: String = "com.cucer.bank") : Sealer {
    // Asking the keychain starts a program, so the key is remembered while the app runs.
    private var known: SecretKeySpec? = null

    override fun seal(text: String): String? = attempt {
        val start = ByteArray(START).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance(METHOD).apply { init(Cipher.ENCRYPT_MODE, key(create = true) ?: return null, GCMParameterSpec(128, start)) }
        Base64.encode(start + cipher.doFinal(text.encodeToByteArray()))
    }

    override fun unseal(sealed: String): String? = attempt {
        val bytes = Base64.decode(sealed)
        val cipher = Cipher.getInstance(METHOD).apply { init(Cipher.DECRYPT_MODE, key(create = false) ?: return null, GCMParameterSpec(128, bytes, 0, START)) }
        cipher.doFinal(bytes, START, bytes.size - START).decodeToString()
    }

    private fun key(create: Boolean): SecretKeySpec? {
        known?.let { return it }
        val (status, said) = security("find-generic-password", "-s", service, "-a", ACCOUNT, "-w")
        val bytes = when {
            status == 0 -> Base64.decode(said.trim())
            // Only a key that never existed is made anew. A closed keychain is no reason to replace it.
            create && status == NOT_FOUND -> ByteArray(32).also(SecureRandom()::nextBytes).also { fresh ->
                // The key goes through the input and not the arguments, which other programs could list.
                if (security("-i", input = "add-generic-password -s $service -a $ACCOUNT -w ${Base64.encode(fresh)}\n").first != 0) return null
            }
            else -> return null
        }
        return SecretKeySpec(bytes, "AES").also { known = it }
    }

    /** Runs the keychain tool of the Mac. Gives its status and what it said. */
    private fun security(vararg arguments: String, input: String = ""): Pair<Int, String> {
        val tool = ProcessBuilder("/usr/bin/security", *arguments).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        tool.outputStream.use { it.write(input.encodeToByteArray()) }
        val said = tool.inputStream.bufferedReader().readText()
        if (!tool.waitFor(PATIENCE_SECONDS, TimeUnit.SECONDS)) { tool.destroy(); return -1 to "" }
        return tool.exitValue() to said
    }

    private inline fun attempt(work: () -> String): String? =
        try { work() } catch (_: GeneralSecurityException) { null } catch (_: IllegalArgumentException) { null } catch (_: IOException) { null }

    private companion object {
        const val METHOD = "AES/GCM/NoPadding"
        const val ACCOUNT = "figures"
        /** Every text gets its own random start value of this many bytes, stored in front of it. */
        const val START = 12
        /** What the tool answers when there is no such key. */
        const val NOT_FOUND = 44
        const val PATIENCE_SECONDS = 20L
    }
}
