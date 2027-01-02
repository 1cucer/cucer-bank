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

    /** Saves all figures as one file, which another device can open again. */
    fun backUp(state: BankState) {
        val name = "cucer-bank-backup-${state.today}.txt"
        scope.launch {
            try {
                if (documents.save(name, state.backup())) state.tellAboutFile(say("Saved as {0}.", name))
            } catch (_: Exception) {
                state.tellAboutFile(say("The file could not be saved."))
            }
        }
    }

    /** Lets the person choose a backup and hands its text to [then], or says that it is none. */
    fun openBackup(state: BankState, then: (String) -> Unit) {
        scope.launch {
            try {
                val text = documents.open()?.decodeToString() ?: return@launch
                requireNotNull(Saved.fromText(text).own)
                then(text)
            } catch (_: Exception) {
                state.tellAboutFile(say("This is no backup of this app with figures of your own."))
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
