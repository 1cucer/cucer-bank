package com.cucer.bank

import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.euros
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

class SealedTest {
    private val today = LocalDate(2026, 12, 26)

    /** Turns the text around. Enough to see who may read what. [hasKey] can be taken away, as by a closed keychain. */
    private class Mirror(var hasKey: Boolean = true) : Sealer {
        override fun seal(text: String) = if (hasKey) text.reversed() else null
        override fun unseal(sealed: String) = if (hasKey) sealed.reversed() else null
    }

    @Test fun nothingIsStoredInPlainText() {
        val storage = mutableMapOf<String, String>()
        val vault = SealedVault(Vault.InMemory(storage), Mirror())
        vault.write("bank", "Rent 900")
        assertFalse("Rent" in storage.getValue("bank"))
        assertEquals("Rent 900", vault.read("bank"))
        assertNull(vault.read("nothing"))
    }

    /** What was typed before the app could encrypt is still there afterwards, and no longer readable from outside. */
    @Test fun olderFiguresAreKeptAndSealed() {
        val storage = mutableMapOf<String, String>()
        BankState(today, Vault.InMemory(storage)).apply { showOwn(); setBalance(777.euros) }
        assertTrue("Principal" in storage.getValue("bank"))
        val later = BankState(today, SealedVault(Vault.InMemory(storage), Mirror()))
        assertEquals(777.euros, later.balance)
        assertFalse("Principal" in storage.getValue("bank"))
        assertEquals(777.euros, BankState(today, SealedVault(Vault.InMemory(storage), Mirror())).balance)
    }

    /** Without the key the app must not write its demo over the real figures. */
    @Test fun aMissingKeyDestroysNothing() {
        val storage = mutableMapOf<String, String>()
        BankState(today, SealedVault(Vault.InMemory(storage), Mirror())).apply { showOwn(); setBalance(777.euros) }
        val sealed = storage.getValue("bank")
        val without = SealedVault(Vault.InMemory(storage), Mirror(hasKey = false))
        val blind = BankState(today, without)
        assertEquals(BankState.CANNOT_UNSEAL, blind.notice)
        blind.showOwn()
        blind.setBalance(1.euros)
        assertEquals(sealed, storage.getValue("bank"))
        assertFailsWith<CannotUnseal> { without.write("bank", "x") }
        assertEquals(777.euros, BankState(today, SealedVault(Vault.InMemory(storage), Mirror())).balance)
    }

    @Test fun startingAfreshKeepsTheOldTextAside() {
        val storage = mutableMapOf<String, String>()
        BankState(today, SealedVault(Vault.InMemory(storage), Mirror())).showOwn()
        val sealed = storage.getValue("bank")
        val key = Mirror(hasKey = false)
        val state = BankState(today, SealedVault(Vault.InMemory(storage), key))
        key.hasKey = true
        state.startAfresh()
        assertNull(state.notice)
        assertEquals(sealed, storage.getValue("bank-sealed"))
        state.showOwn()
        assertEquals(Cents.Zero, BankState(today, SealedVault(Vault.InMemory(storage), Mirror())).balance)
    }

    /** The real encryption, with a key of its own that is removed again. Only a Mac has the keychain for it. */
    @Test fun theKeychainOfAMacOpensWhatItSealed() {
        if ("mac" !in System.getProperty("os.name").lowercase() || System.getenv("CI") != null) return
        val service = "com.cucer.bank.test.${System.nanoTime()}"
        try {
            val text = "{\"label\":\"Bäckerei\"} ".repeat(5000)
            val sealed = MacSealer(service).seal(text)!!
            assertEquals(text, MacSealer(service).unseal(sealed), "a new start of the app finds the same key")
            assertNull(MacSealer(service).unseal(sealed.replaceRange(40, 41, if (sealed[40] == 'A') "B" else "A")), "a changed text is noticed")
            assertNull(MacSealer("$service.other").unseal(sealed))
        } finally {
            ProcessBuilder("/usr/bin/security", "delete-generic-password", "-s", service).redirectErrorStream(true).start().waitFor()
        }
    }
}
