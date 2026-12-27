package com.cucer.bank

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** Who may see the figures, with a pretended face reader that gives the [answer] the test wants. */
class LockTest {
    private var answer = ScreenLock.Answer.Yes
    private var asked = 0
    private val vault = Vault.InMemory()
    private val reader = object : ScreenLock {
        override val label = "Test ID"
        override suspend fun ask(): ScreenLock.Answer { asked++; return answer }
    }
    private fun started() = Lock(Device(vault, lock = reader))
    private fun turnedOn() = runBlocking { started().apply { turn(true) } }

    @Test fun nothingIsLockedUntilThePersonAsksForIt() {
        assertTrue(started().isOpen)
        assertEquals(0, asked)
    }

    @Test fun aLockedAppStaysLockedAfterARestart() = runBlocking {
        turnedOn()
        val lock = started()
        assertFalse(lock.isOpen)
        answer = ScreenLock.Answer.No
        lock.open()
        assertFalse(lock.isOpen)
        answer = ScreenLock.Answer.Yes
        lock.open()
        assertTrue(lock.isOpen)
        lock.close()
        assertFalse(lock.isOpen, "leaving the app locks it again")
    }

    @Test fun theAppAsksByItselfOnlyOnceEachTimeItWasLeft() = runBlocking {
        turnedOn()
        answer = ScreenLock.Answer.No
        val lock = started()
        val before = asked
        repeat(3) { lock.greet() }
        assertEquals(before + 1, asked)
        lock.close()
        lock.greet()
        assertEquals(before + 2, asked)
        assertFalse(lock.isOpen)
    }

    @Test fun aStrangerCannotChangeTheLock() = runBlocking {
        val lock = turnedOn()
        answer = ScreenLock.Answer.No
        lock.turn(false)
        assertTrue(lock.isOn)
        assertFalse(started().isOpen)
    }

    @Test fun nobodyIsLockedOutWhenTheDeviceHasNoLockLeft() = runBlocking {
        turnedOn()
        answer = ScreenLock.Answer.Unavailable
        val lock = started()
        lock.open()
        assertTrue(lock.isOpen)
        val other = Lock(Device(Vault.InMemory(), lock = reader)).apply { turn(true) }
        assertFalse(other.isOn, "a lock that cannot ask must not be turned on")
    }

    @Test fun aDeviceWithoutAReaderHasNoLock() {
        val lock = Lock(Device(vault.apply { write("lock", "on") }))
        assertNull(lock.label)
        assertTrue(lock.isOpen)
    }
}
