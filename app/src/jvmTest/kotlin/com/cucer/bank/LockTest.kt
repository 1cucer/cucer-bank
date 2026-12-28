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
    /** The app opened again with the same storage. */
    private fun started() = Lock(Device(vault, lock = reader))
    /** A lock that its owner has turned on. */
    private fun turnedOn() = runBlocking { started().apply { turn(true) } }

    /** A new user meets no lock and no question. */
    @Test fun nothingIsLockedUntilThePersonAsksForIt() {
        assertTrue(started().isOpen)
        assertEquals(0, asked)
    }

    /** Neither restarting nor a wrong face opens it. The right one does, until the app is left. */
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

    /** Somebody who says no is not asked again and again. */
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

    /** Turning it off takes the owner, just like opening it. */
    @Test fun aStrangerCannotChangeTheLock() = runBlocking {
        val lock = turnedOn()
        answer = ScreenLock.Answer.No
        lock.turn(false)
        assertTrue(lock.isOn)
        assertFalse(started().isOpen)
    }

    /** If the phone itself lost its lock, the figures must stay reachable. */
    @Test fun nobodyIsLockedOutWhenTheDeviceHasNoLockLeft() = runBlocking {
        turnedOn()
        answer = ScreenLock.Answer.Unavailable
        val lock = started()
        lock.open()
        assertTrue(lock.isOpen)
        val other = Lock(Device(Vault.InMemory(), lock = reader)).apply { turn(true) }
        assertFalse(other.isOn, "a lock that cannot ask must not be turned on")
    }

    /** A lock that nothing can ask for any more must not stay in the settings as "on" for ever. */
    @Test fun aLockThatTheDeviceLostCanBeTurnedOff() = runBlocking {
        val lock = turnedOn()
        answer = ScreenLock.Answer.Unavailable
        lock.turn(false)
        assertFalse(lock.isOn)
        assertTrue(started().isOpen)
    }

    /** A saved "on" from elsewhere has no effect where nothing can ask. */
    @Test fun aDeviceWithoutAReaderHasNoLock() {
        val lock = Lock(Device(vault.apply { write("lock", "on") }))
        assertNull(lock.label)
        assertTrue(lock.isOpen)
    }
}
