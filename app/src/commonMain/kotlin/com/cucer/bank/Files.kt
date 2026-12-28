/*
 * Opening a bank statement and saving an export, with the errors that a file can cause turned into plain words.
 */
package com.cucer.bank

import androidx.compose.runtime.Stable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Opens and saves files for the screens.
 *
 * It works in the [scope] of the whole app. Choosing a file can take minutes, and the screen that asked for it
 * may be gone by then, for example because the app locked itself in the meantime.
 */
@Stable
class Files(private val scope: CoroutineScope, private val documents: Documents) {
    /**
     * Lets the person choose a statement and hands it to [state], which shows what is in it before anything is
     * booked.
     */
    fun import(state: BankState) {
        scope.launch {
            try {
                documents.open()?.let(state::read)
            } catch (_: Exception) {
                state.tellAboutFile(say("This file could not be opened."))
            }
        }
    }

    /** Saves a request to the makers as a text file, for the person to send. */
    fun save(request: Request) {
        scope.launch {
            try {
                documents.save("cucer-bank-request-${request.on}.txt", "${request.kind}, ${request.on}\n\n${request.text}\n")
            } catch (_: Exception) {
                // The request is still in the list, so nothing is lost and it can be tried again.
            }
        }
    }

    /** Saves the history of the selected account as a CSV file, named after the account and the date. */
    fun export(state: BankState) {
        val name = "cucer-bank-${state.selected.name.lowercase().filter { it.isLetterOrDigit() }.ifEmpty { "account" }}-${state.today}.csv"
        val text = state.statementAsCsv()
        scope.launch {
            try {
                if (documents.save(name, text)) state.tellAboutFile(say("Saved as {0}.", name))
            } catch (_: Exception) {
                state.tellAboutFile(say("The file could not be saved."))
            }
        }
    }
}
