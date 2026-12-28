/*
 * The way into the app on Mac, Windows and Linux.
 */
package com.cucer.bank

import java.awt.Desktop
import javax.swing.SwingUtilities
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.io.IOException

/**
 * Opens one window. The app ends when it is closed. There is no screen lock here, so its setting does not
 * appear.
 */
fun main() {
    // The system hands over links of the family this way, also the one that started the app.
    if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_OPEN_URI)) {
        Desktop.getDesktop().setOpenURIHandler { event -> SwingUtilities.invokeLater { Arrival.at(event.uri.toString()) } }
    }
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Cucer Bank",
            state = rememberWindowState(size = DpSize(1180.dp, 900.dp)),
        ) { App(remember { Device(ownVault(), DialogDocuments(window), drawing = Drawing(calm = wantsCalm()), mind = Ollama(), doors = Doors(development = System.getProperty("cucer.development") == "true")) }) }
    }
}

/** Asks a Mac whether its owner wants less motion. Other systems have no common way to say so. */
private fun wantsCalm(): Boolean = try {
    val asked = ProcessBuilder("/usr/bin/defaults", "read", "com.apple.universalaccess", "reduceMotion").redirectErrorStream(true).start()
    asked.inputStream.bufferedReader().readText().trim() == "1"
} catch (_: IOException) {
    false
}

/** The system's own open and save windows. They block their thread, and the app keeps drawing meanwhile. */
private class DialogDocuments(private val window: Frame) : Documents {
    override suspend fun open(): ByteArray? = ask("Open a bank statement", FileDialog.LOAD, null)?.readBytes()

    override suspend fun save(name: String, text: String): Boolean {
        (ask("Save as CSV", FileDialog.SAVE, name) ?: return false).writeText(text)
        return true
    }

    /** Shows the window and returns the chosen file, or null when it was closed without one. */
    private fun ask(title: String, mode: Int, name: String?): File? {
        val dialog = FileDialog(window, title, mode).apply { file = name; isVisible = true }
        return dialog.files.firstOrNull()
    }
}
