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
    fun import(state: BankState) {
        scope.launch {
            try {
                documents.open()?.let(state::read)
            } catch (_: Exception) {
                state.tellAboutFile("This file could not be opened.")
            }
        }
    }

    fun export(state: BankState) {
        val name = "cucer-bank-${state.selected.name.lowercase().filter { it.isLetterOrDigit() }.ifEmpty { "account" }}-${state.today}.csv"
        val text = state.statementAsCsv()
        scope.launch {
            try {
                if (documents.save(name, text)) state.tellAboutFile("Saved as $name.")
            } catch (_: Exception) {
                state.tellAboutFile("The file could not be saved.")
            }
        }
    }
}
