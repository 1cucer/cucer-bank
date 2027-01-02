package com.cucer.bank

import com.cucer.bank.engine.euros
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.ChaCha20ParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate

/** Every part of the encryption against the one that comes with Java, and what the whole promises. */
class CipherTest {
    private val random = Random(7)
    /** Every length around the edge of a block. */
    private val lengths = listOf(0, 1, 55, 56, 63, 64, 65, 119, 120, 200, 1000)

    @Test fun theHashIsSha256() {
        for (length in lengths) random.nextBytes(length).let { assertContentEquals(MessageDigest.getInstance("SHA-256").digest(it), sha256(it), "$length bytes") }
    }

    @Test fun theFingerprintIsHmac() {
        for (length in lengths) for (size in listOf(1, 32, 64, 65, 100)) {
            val key = random.nextBytes(size)
            val message = random.nextBytes(length)
            val java = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(message)
            assertContentEquals(java, Hmac(key).of(message), "$size and $length bytes")
        }
    }

    @Test fun theSlowKeyIsPbkdf2() {
        for (rounds in listOf(1, 2, 3, 1000)) {
            val java = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec("271904".toCharArray(), "some salt".encodeToByteArray(), rounds, 256)).encoded
            val own = SlowKey("271904".encodeToByteArray(), "some salt".encodeToByteArray(), rounds)
            while (!own.forward(7)) { /* in small steps */ }
            assertContentEquals(java, own.key, "$rounds rounds")
        }
    }

    @Test fun theStreamIsChaCha20() {
        for (length in lengths) {
            val key = random.nextBytes(32)
            val nonce = random.nextBytes(12)
            val data = random.nextBytes(length)
            val java = Cipher.getInstance("ChaCha20").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "ChaCha20"), ChaCha20ParameterSpec(nonce, 1)) }.doFinal(data)
            assertContentEquals(java, chaCha20(key, nonce, data), "$length bytes")
        }
    }

    /** A changed letter, another name and another key are all noticed. The same text never looks the same twice. */
    @Test fun aLockboxNoticesEveryChange() {
        val box = Lockbox(random.nextBytes(32))
        val sealed = box.seal("bank", "€4,321 și ceva")
        assertEquals("€4,321 și ceva", box.unseal("bank", sealed))
        assertNotEquals(sealed, box.seal("bank", "€4,321 și ceva"))
        assertNull(box.unseal("requests", sealed))
        assertNull(Lockbox(random.nextBytes(32)).unseal("bank", sealed))
        for (at in sealed.indices) assertNull(box.unseal("bank", sealed.replaceRange(at, at + 1, if (sealed[at] == 'A') "B" else "A")), "letter $at")
        for (broken in listOf("", "AAAA", "not base 64!")) assertNull(box.unseal("bank", broken))
    }

    private val today = LocalDate(2026, 12, 28)
    private val store = Vault.InMemory()
    private fun figures(vault: Vault) = BankState(today, vault)

    /** Without the digits, nothing in the storage says anything, and nothing can be written over it. */
    @Test fun figuresAreOutOfReachWithoutTheKey(): Unit = runBlocking {
        figures(store).apply { showOwn(); setBalance(4321.euros) }
        assertTrue("432100" in store.read(Vault.BANK)!!)
        Lock(Device(store)).makeKey(KEY)
        val kept = store.read(Vault.BANK)!!
        assertFalse("432100" in kept || "Principal" in kept)

        val device = Device(store)
        val lock = Lock(device)
        assertFailsWith<CannotUnseal> { device.vault.read(Vault.BANK) }
        assertFailsWith<CannotUnseal> { device.vault.write(Vault.BANK, "{}") }
        assertFalse(lock.check("000001"))
        assertFailsWith<CannotUnseal> { device.vault.read(Vault.BANK) }
        assertTrue(lock.check(KEY))
        assertEquals(4321.euros, figures(device.vault).balance)
    }

    /** Changing the key keeps the figures, and only the new one opens them. Removing it gives them back as they were. */
    @Test fun figuresSurviveEveryChangeOfTheKey(): Unit = runBlocking {
        val device = Device(store)
        figures(device.vault).apply { showOwn(); setBalance(4321.euros) }
        val lock = Lock(device).apply { makeKey(KEY); goTo(Errand.Change); check(KEY); assertTrue(makeKey("907060")) }
        val later = Device(store)
        Lock(later).apply { assertFalse(check(KEY)); assertTrue(check("907060")) }
        assertEquals(4321.euros, figures(later.vault).balance)
        lock.goTo(Errand.Remove)
        assertTrue(lock.check("907060") && lock.removeKey())
        assertEquals(4321.euros, figures(store).balance)
    }

    /** A face opens what the digits encrypt, but only while the person allows it. */
    @Test fun theDeviceLockOpensTheSameFigures(): Unit = runBlocking {
        val reader = object : ScreenLock {
            override val label = "Test ID"
            override suspend fun ask() = ScreenLock.Answer.Yes
        }
        val device = Device(store, lock = reader)
        figures(device.vault).apply { showOwn(); setBalance(4321.euros) }
        val lock = Lock(device).apply { makeKey(KEY) }
        assertNull(store.read("key-spare"), "no copy of the secret that nobody asked for")
        lock.turn(true)
        val later = Device(store, lock = reader)
        assertTrue(Lock(later).apply { open() }.isOpen)
        assertEquals(4321.euros, figures(later.vault).balance)
        lock.turn(false)
        assertNull(store.read("key-spare"))
    }

    private companion object { const val KEY = "271904" }
}
