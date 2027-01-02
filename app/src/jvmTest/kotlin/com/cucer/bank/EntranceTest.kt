package com.cucer.bank

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import com.cucer.bank.engine.euros
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate

/** The key, and the entrance used the way a person uses it. */
@OptIn(ExperimentalTestApi::class)
class EntranceTest {
    private val vault = Vault.InMemory()
    private var clock = 1_000_000L
    private fun started(reader: ScreenLock? = null) = Lock(Device(vault, lock = reader)) { clock }
    private fun withKey() = started().apply { assertTrue(make(KEY)) }
    // Working out a key takes a moment, so these wait for it.
    private fun Lock.fits(digits: String) = runBlocking { check(digits) { } }
    private fun Lock.make(digits: String) = runBlocking { makeKey(digits) }

    @AfterTest fun backToEnglish() { Speech.language = Language.English }

    /** What is stored does not contain the key, and two people with the same key store different texts. */
    @Test fun theKeyItselfIsNeverKept() {
        withKey()
        val kept = assertNotNull(vault.read("key"))
        assertFalse(KEY in kept)
        withKeyIn(Vault.InMemory()).let { other -> assertFalse(other == kept) }
    }
    private fun withKeyIn(other: Vault): String { Lock(Device(other)).make(KEY); return other.read("key")!! }

    @Test fun onlyTheRightKeyOpensAfterARestart() {
        withKey()
        val lock = started()
        assertFalse(lock.isOpen)
        assertFalse(lock.fits("000001"))
        lock.comeIn()
        assertFalse(lock.isOpen, "a wrong key must not leave the door ajar")
        assertTrue(lock.fits(KEY))
        lock.comeIn()
        assertTrue(lock.isOpen)
        lock.close()
        assertFalse(lock.isOpen)
        lock.comeIn()
        assertFalse(lock.isOpen, "one right key opens once")
    }

    /** Guessing gets slow, also across restarts, and even the right key waits. */
    @Test fun wrongKeysCostTime() {
        withKey()
        repeat(FREE_TRIES) { assertEquals(0, started().waits()); started().fits("000001") }
        assertEquals(30_000, started().waits())
        assertFalse(started().fits(KEY))
        clock += 30_000
        assertFalse(started().fits("000001"))
        assertEquals(60_000, started().waits())
        clock -= 1_000_000_000
        assertTrue(started().waits() <= 15 * 60_000, "a clock turned back must not lock anybody out for ever")
        clock += 2_000_000_000
        assertTrue(started().fits(KEY))
        assertEquals(0, started().waits())
    }

    @Test fun someoneInsideCannotChangeTheKeyWithoutIt() {
        val lock = withKey()
        lock.goTo(Errand.Change)
        assertFalse(lock.make("907060"))
        assertFalse(lock.removeKey())
        assertTrue(lock.fits(KEY))
        assertTrue(lock.make("907060"))
        assertNull(lock.errand)
        assertFalse(started().fits(KEY))
        assertTrue(started().fits("907060"))
    }

    /** A phone that lost its own lock must not open what the key still guards. */
    @Test fun theKeyHoldsWhenTheDeviceHasNoLock() = runBlocking {
        vault.write("lock", "on")
        vault.write("key", withKeyIn(Vault.InMemory()))
        val lock = started(object : ScreenLock {
            override val label = "Test ID"
            override suspend fun ask() = ScreenLock.Answer.Unavailable
        })
        lock.open()
        assertFalse(lock.isOpen)
    }

    /** If the figures cannot be deleted, the key stays. */
    @Test fun startingOverNeverShowsTheFigures() {
        val state = BankState(DAY, vault).apply { showOwn(); setBalance(4321.euros) }
        withKey()
        val lock = started()
        assertFalse(lock.startOver { false })
        assertFalse(lock.isOpen)
        assertTrue(lock.startOver(state::eraseOwn))
        assertTrue(lock.isOpen && lock.isNew && !lock.hasKey)
        assertFalse(state.hasOwn)
        assertFalse("432100" in vault.read(Vault.BANK)!!)
        assertFalse(BankState(DAY, vault).hasOwn)
    }

    @Test fun easyKeysAreRefused() {
        for (easy in listOf("000000", "777777", "123456", "987654")) assertTrue(isEasyKey(easy), easy)
        for (fine in listOf(KEY, "112233", "135790")) assertFalse(isEasyKey(fine), fine)
    }

    private fun ComposeUiTest.press(text: String) { onNodeWithText(text).performScrollTo().performClick(); waitForIdle() }
    private fun ComposeUiTest.enter(digits: String) { digits.forEach { press(it.toString()) }; waitForIdle() }
    private fun app(steps: ComposeUiTest.() -> Unit) = runComposeUiTest { setContent { App(Device(vault, drawing = Drawing(calm = true))) }; steps() }

    /** From the first greeting to a key, out and in again. */
    @Test fun aNewPersonMakesAKey() {
        app {
            press("Make my key")
            onNode(hasContentDescription("Your name") and hasSetTextAction()).performTextInput("Ada")
            press("Go on")
            enter("123456")
            onNodeWithText("Too easy to guess. Choose other digits.").assertExists()
            enter(KEY)
            enter("380514")
            onNodeWithText("They were not the same. Choose again.").assertExists()
            enter(KEY)
            enter(KEY)
            onNodeWithText("Private Office").assertExists()
        }
        app {
            onNodeWithText(", Ada.", substring = true).assertExists()
            onNodeWithText("Private Office").assertDoesNotExist()
            enter("000001")
            onNodeWithText("That is not the key.").assertExists()
            // The same with a keyboard.
            onNode(isFocused()).performKeyInput { for (key in listOf(Key.Two, Key.Seven, Key.One, Key.Nine, Key.Nine, Key.Backspace, Key.Zero, Key.Four)) pressKey(key) }
            waitForIdle()
            onNodeWithText("Private Office").assertExists()
        }
    }

    /** The way of somebody who already has figures: a key, a restart, and the same figures again. */
    @Test fun figuresComeBackOnlyWithTheKey() {
        app { press("Look around first") }
        BankState(DAY, vault).apply { showOwn(); setBalance(4321.euros) }
        withKey()
        val kept = vault.read(Vault.BANK)!!
        assertTrue(kept.startsWith("keyed1:"))
        app {
            onNodeWithText("4,321", substring = true).assertDoesNotExist()
            enter(KEY)
            onAllNodes(hasText("4,321", substring = true)).onFirst().assertExists()
        }
        assertTrue(vault.read(Vault.BANK)!!.startsWith("keyed1:"), "what is saved afterwards is encrypted too")
    }

    /** Nobody has to make a key, and nobody is asked twice. */
    @Test fun lookingAroundNeedsNoKey() {
        app { press("Look around first"); onNodeWithText("Private Office").assertExists() }
        app { onNodeWithText("Private Office").assertExists() }
    }

    @Test fun aForgottenKeyTakesTwoPresses() {
        withKey()
        app {
            press("I forgot my key")
            press("Delete my figures and start over")
            assertNotNull(vault.read("key"))
            press("Yes, delete them for good")
            onNodeWithText("Make my key").assertExists()
            assertNull(vault.read("key"))
        }
    }

    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    /** Pictures for people to look at, in build/screenshots. */
    @Test fun pictures() {
        fun shoot(name: String, width: Int, height: Int, density: Float, lock: Lock, press: String = "") {
            val scene = ImageComposeScene(width, height, Density(density)) {
                CompositionLocalProvider(LocalType provides loadType(), LocalDrawing provides Drawing()) { Entrance(lock, DAY, 20, Vault.InMemory()) { true } }
            }
            try {
                var at = 0L
                fun run(frames: Int) { repeat(frames) { Thread.sleep(4); at += 16_000_000; scene.render(at) } }
                run(110)
                for (key in press) { scene.sendKeyEvent(androidx.compose.ui.input.key.KeyEvent(Key(key.code), androidx.compose.ui.input.key.KeyEventType.KeyDown, key.code)); run(30) }
                val file = File("build/screenshots/$name.png").apply { parentFile.mkdirs() }
                file.writeBytes(scene.render(at + 16_000_000).encodeToData()!!.bytes)
                assertTrue(file.length() > 5_000)
            } finally { scene.close() }
        }
        val fresh = Lock(Device(Vault.InMemory()))
        vault.write("owner", "Ada")
        withKey()
        for ((size, name) in listOf(Triple(2560, 1640, 2f) to "wide", Triple(1170, 2532, 3f) to "phone", Triple(750, 1334, 2f) to "small")) {
            val (width, height, density) = size
            shoot("entrance-$name-welcome", width, height, density, fresh)
            shoot("entrance-$name-key", width, height, density, started())
            shoot("entrance-$name-key-4", width, height, density, started(), "2719")
        }
        Speech.language = Language.Romanian
        shoot("entrance-phone-romanian", 1170, 2532, 3f, started(), "27")
    }

    private companion object {
        const val KEY = "271904"
        val DAY = LocalDate(2026, 12, 28)
    }
}
