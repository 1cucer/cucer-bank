/*
 * Saving on a computer: one file for each text.
 */
package com.cucer.bank

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/**
 * Keeps each text as a plain file in [folder], which on every system is the place meant for an app's own data.
 * It does not encrypt them. On a Mac, [ownVault] puts a [SealedVault] around it.
 */
class FileVault(private val folder: File = appFolder()) : Vault {
    override fun read(name: String): String? = file(name).takeIf { it.exists() }?.readText()

    /** Writes a new file first and then swaps it in, so that a crash halfway leaves the old figures intact. */
    override fun write(name: String, text: String) {
        folder.mkdirs()
        val fresh = File(folder, "$name.new").apply { writeText(text) }
        Files.move(fresh.toPath(), file(name).toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }

    override fun remove(name: String) { Files.deleteIfExists(file(name).toPath()) }

    /** The file that belongs to a name. */
    private fun file(name: String) = File(folder, "$name.json")
}

/** Where Mac, Windows and Linux each want an app to keep its data. */
private fun appFolder(): File {
    val home = System.getProperty("user.home")
    val system = System.getProperty("os.name").lowercase()
    return when {
        "mac" in system -> File(home, "Library/Application Support/Cucer Bank")
        "win" in system -> File(System.getenv("APPDATA") ?: home, "Cucer Bank")
        else -> File(System.getenv("XDG_DATA_HOME") ?: "$home/.local/share", "cucer-bank")
    }
}
