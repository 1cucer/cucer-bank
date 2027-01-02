/*
 * The encryption that belongs to the key of six digits. The platforms share no ready-made one, so the published
 * standards are written out here, and CipherTest compares every one of them with Java's own or with the test vectors
 * of its standard. Nothing here is invented, except for how the parts are put together in [Lockbox].
 */
package com.cucer.bank

import kotlin.io.encoding.Base64
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** The first 32 bits of the fractional parts of the cube roots of the first 64 primes, as the standard gives them. */
private val K = ("428a2f98 71374491 b5c0fbcf e9b5dba5 3956c25b 59f111f1 923f82a4 ab1c5ed5 d807aa98 12835b01 243185be 550c7dc3 72be5d74 80deb1fe " +
    "9bdc06a7 c19bf174 e49b69c1 efbe4786 0fc19dc6 240ca1cc 2de92c6f 4a7484aa 5cb0a9dc 76f988da 983e5152 a831c66d b00327c8 bf597fc7 c6e00bf3 " +
    "d5a79147 06ca6351 14292967 27b70a85 2e1b2138 4d2c6dfc 53380d13 650a7354 766a0abb 81c2c92e 92722c85 a2bfe8a1 a81a664b c24b8b70 c76c51a3 " +
    "d192e819 d6990624 f40e3585 106aa070 19a4c116 1e376c08 2748774c 34b0bcb5 391c0cb3 4ed8aa4a 5b9cca4f 682e6ff3 748f82ee 78a5636f 84c87814 " +
    "8cc70208 90befffa a4506ceb bef9a3f7 c67178f2").split(' ').map { it.toUInt(16).toInt() }.toIntArray()

/** The bytes of a block. */
private const val BLOCK = 64

/** SHA-256 as FIPS 180-4 describes it, one block at a time, so that a beginning can be worked out once and reused. */
private class Sha256 {
    val state = intArrayOf(0x6a09e667, 0xbb67ae85.toInt(), 0x3c6ef372, 0xa54ff53a.toInt(), 0x510e527f, 0x9b05688c.toInt(), 0x1f83d9ab, 0x5be0cd19)
    private val w = IntArray(64)

    /** Takes in the 16 words that stand in [block]. */
    fun take(block: IntArray) {
        block.copyInto(w, 0, 0, 16)
        for (i in 16..63) {
            val a = w[i - 15]
            val b = w[i - 2]
            w[i] = w[i - 16] + (a.rotateRight(7) xor a.rotateRight(18) xor (a ushr 3)) + w[i - 7] + (b.rotateRight(17) xor b.rotateRight(19) xor (b ushr 10))
        }
        var a = state[0]; var b = state[1]; var c = state[2]; var d = state[3]
        var e = state[4]; var f = state[5]; var g = state[6]; var h = state[7]
        for (i in 0..63) {
            val one = h + (e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)) + ((e and f) xor (e.inv() and g)) + K[i] + w[i]
            val two = (a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)) + ((a and b) xor (a and c) xor (b and c))
            h = g; g = f; f = e; e = d + one; d = c; c = b; b = a; a = one + two
        }
        state[0] += a; state[1] += b; state[2] += c; state[3] += d
        state[4] += e; state[5] += f; state[6] += g; state[7] += h
    }

    /** Takes in the rest of a message and its end. [before] bytes were taken already. */
    fun finish(message: ByteArray, before: Int = 0): ByteArray {
        val whole = ByteArray((message.size + 9 + BLOCK - 1) / BLOCK * BLOCK)
        message.copyInto(whole)
        whole[message.size] = 0x80.toByte()
        val bits = (before + message.size) * 8L
        for (i in 0..7) whole[whole.size - 1 - i] = (bits ushr (8 * i)).toByte()
        val block = IntArray(16)
        for (start in whole.indices step BLOCK) {
            for (i in 0..15) block[i] = whole.word(start + 4 * i)
            take(block)
        }
        return ByteArray(32) { (state[it / 4] ushr (24 - it % 4 * 8)).toByte() }
    }
}

/** Four bytes from [at] on as one number, the largest first. */
private fun ByteArray.word(at: Int) = (this[at].toInt() shl 24) or ((this[at + 1].toInt() and 0xff) shl 16) or ((this[at + 2].toInt() and 0xff) shl 8) or (this[at + 3].toInt() and 0xff)

/** The SHA-256 of a whole [message]. */
internal fun sha256(message: ByteArray): ByteArray = Sha256().finish(message)

/** HMAC-SHA-256 (RFC 2104) under one [key]: a fingerprint that only somebody with the key can make or check. */
internal class Hmac(key: ByteArray) {
    // What the key alone contributes is the same for every message, so it is worked out once.
    private val inner: IntArray
    private val outer: IntArray

    init {
        val short = if (key.size > BLOCK) sha256(key) else key
        fun begun(mask: Int) = Sha256().apply { take(ByteArray(BLOCK) { ((if (it < short.size) short[it].toInt() else 0) xor mask).toByte() }.let { block -> IntArray(16) { block.word(4 * it) } }) }.state
        inner = begun(0x36)
        outer = begun(0x5c)
    }

    /** The fingerprint of [message]. */
    fun of(message: ByteArray): ByteArray {
        val first = Sha256().apply { inner.copyInto(state) }.finish(message, BLOCK)
        return Sha256().apply { outer.copyInto(state) }.finish(first, BLOCK)
    }

    private val hash = Sha256()
    private val block = IntArray(16)

    /** Puts the fingerprint of the eight [words] in their place. The same as [of] for 32 bytes, without making anything new. */
    fun again(words: IntArray) {
        for (start in arrayOf(inner, outer)) {
            words.copyInto(block)
            block[8] = 1 shl 31
            block.fill(0, 9, 15)
            block[15] = (BLOCK + 32) * 8
            start.copyInto(hash.state)
            hash.take(block)
            hash.state.copyInto(words)
        }
    }
}

/**
 * PBKDF2 with HMAC-SHA-256 (RFC 8018): makes a key of 32 bytes from a [secret] that is easy to guess, slowly on
 * purpose, so that guessing costs. It goes [forward] in steps, so that the screen can move in between.
 */
internal class SlowKey(secret: ByteArray, salt: ByteArray, private val rounds: Int) {
    private val hmac = Hmac(secret)
    private val last = hmac.of(salt + byteArrayOf(0, 0, 0, 1)).let { first -> IntArray(8) { first.word(4 * it) } }
    private val sum = last.copyOf()
    private var done = 1

    /** Works off up to [steps] rounds. True once there is a key. */
    fun forward(steps: Int = Int.MAX_VALUE): Boolean {
        repeat(minOf(steps, rounds - done)) {
            hmac.again(last)
            for (i in 0..7) sum[i] = sum[i] xor last[i]
            done++
        }
        return done >= rounds
    }

    val key: ByteArray get() = ByteArray(32) { (sum[it / 4] ushr (24 - it % 4 * 8)).toByte() }
}

/** ChaCha20 (RFC 8439): mixes [data] with an endless stream made from [key], and doing it again gives the data back. */
internal fun chaCha20(key: ByteArray, nonce: ByteArray, data: ByteArray, counter: Int = 1): ByteArray {
    fun small(from: ByteArray, at: Int) = from.word(at).let { (it ushr 24) or ((it ushr 8) and 0xff00) or ((it shl 8) and 0xff0000) or (it shl 24) }
    val start = intArrayOf(0x61707865, 0x3320646e, 0x79622d32, 0x6b206574) + IntArray(8) { small(key, 4 * it) } + counter + IntArray(3) { small(nonce, 4 * it) }
    val x = IntArray(16)
    fun quarter(a: Int, b: Int, c: Int, d: Int) {
        x[a] += x[b]; x[d] = (x[d] xor x[a]).rotateLeft(16)
        x[c] += x[d]; x[b] = (x[b] xor x[c]).rotateLeft(12)
        x[a] += x[b]; x[d] = (x[d] xor x[a]).rotateLeft(8)
        x[c] += x[d]; x[b] = (x[b] xor x[c]).rotateLeft(7)
    }
    val out = ByteArray(data.size)
    for (from in data.indices step BLOCK) {
        start.copyInto(x)
        repeat(10) {
            quarter(0, 4, 8, 12); quarter(1, 5, 9, 13); quarter(2, 6, 10, 14); quarter(3, 7, 11, 15)
            quarter(0, 5, 10, 15); quarter(1, 6, 11, 12); quarter(2, 7, 8, 13); quarter(3, 4, 9, 14)
        }
        for (i in from until minOf(from + BLOCK, data.size)) {
            val at = i - from
            out[i] = (data[i].toInt() xor ((x[at / 4] + start[at / 4]) ushr (at % 4 * 8))).toByte()
        }
        start[12]++
    }
    return out
}

/** [count] bytes that nobody can foresee. Every platform makes its random UUIDs with its secure source; each holds 122 such bits. */
@OptIn(ExperimentalUuidApi::class)
internal fun unforeseen(count: Int): ByteArray {
    val source = ByteArray(0) + Uuid.random().toByteArray() + Uuid.random().toByteArray() + Uuid.random().toByteArray()
    return sha256(source).copyOf(count)
}

/**
 * Encrypts texts under one [key] of 32 bytes and notices any change to them.
 *
 * Each text gets a random beginning, and from it two keys of its own: one to encrypt with ChaCha20, one for an HMAC
 * over the name and the encrypted text (encrypt-then-MAC). The name is part of it, so that no text can be put in the
 * place of another.
 */
internal class Lockbox(private val key: ByteArray) {
    private val hmac = Hmac(key)

    fun seal(name: String, text: String): String {
        val beginning = unforeseen(BEGINNING)
        val hidden = chaCha20(part(beginning, 1), ByteArray(12), text.encodeToByteArray())
        return Base64.encode(beginning + mark(beginning, name, hidden) + hidden)
    }

    /** The text, or null when it was changed, belongs to another name or to another key. */
    fun unseal(name: String, sealed: String): String? {
        val all = try { Base64.decode(sealed) } catch (_: IllegalArgumentException) { return null }
        if (all.size < BEGINNING + MARK) return null
        val beginning = all.copyOf(BEGINNING)
        val hidden = all.copyOfRange(BEGINNING + MARK, all.size)
        val expected = mark(beginning, name, hidden)
        // Looks at every byte, so that the time it takes says nothing about where the first difference is.
        if (expected.indices.fold(0) { found, i -> found or (expected[i].toInt() xor all[BEGINNING + i].toInt()) } != 0) return null
        return chaCha20(part(beginning, 1), ByteArray(12), hidden).decodeToString()
    }

    private fun part(beginning: ByteArray, which: Byte) = hmac.of(beginning + which)
    private fun mark(beginning: ByteArray, name: String, hidden: ByteArray) = Hmac(part(beginning, 2)).of(name.encodeToByteArray() + 0 + hidden)

    private companion object {
        const val BEGINNING = 16
        const val MARK = 32
    }
}
