package com.cucer.bank

import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/** The form of the saved text, and the files it is kept in. */
class VaultTest {
    private val today = LocalDate(2026, 12, 28)
    private val saved = Saved(demo = BankState(today).bank, selected = "Principal")

    @Test fun whatIsSavedComesBack() = assertEquals(saved, Saved.fromText(saved.toText()))

    /** A text of a later release may mean something else, so this one does not touch it. */
    @Test fun anotherVersionIsRefused() {
        assertTrue("\"version\":1" in saved.toText(), "the version is always written")
        assertFailsWith<IllegalArgumentException> { Saved.fromText(saved.toText().replace("\"version\":1", "\"version\":2")) }
    }

    @Test fun damagedTextIsRefusedAndNeverHalfRead() {
        val text = saved.toText()
        for (broken in listOf("", "null", "[]", "{}", text.dropLast(1), text.take(text.length / 2), text.replace("\"own\":null", "\"own\":7"))) {
            assertFailsWith<IllegalArgumentException>(broken.take(30)) { Saved.fromText(broken) }
        }
        assertFailsWith<IllegalArgumentException> { saved.copy(showsOwn = true) }
    }

    /** A later release may add a field. What this one knows is still read. */
    @Test fun anUnknownFieldIsPassedOver() = assertEquals(saved, Saved.fromText(saved.toText().replaceFirst("{", "{\"colour\":\"red\",")))

    @Test fun aFileIsRemovedForGood() {
        val folder = createTempDirectory("vault").toFile()
        try {
            val vault = FileVault(folder)
            vault.remove("bank")
            vault.write("bank", "figures")
            vault.write("requests", "wishes")
            vault.remove("bank")
            assertNull(vault.read("bank"))
            assertEquals("wishes", vault.read("requests"))
            assertEquals(listOf("requests.json"), folder.list()!!.toList())
        } finally {
            folder.deleteRecursively()
        }
    }

    /** What a crash in the middle of writing leaves behind is neither read nor in the way. */
    @Test fun aHalfWrittenFileDoesNoHarm() {
        val folder = createTempDirectory("vault").toFile()
        try {
            val vault = FileVault(folder)
            vault.write("bank", "old")
            folder.resolve("bank.new").writeText("hal")
            assertEquals("old", vault.read("bank"))
            vault.write("bank", "new")
            assertEquals("new", vault.read("bank"))
        } finally {
            folder.deleteRecursively()
        }
    }
}
