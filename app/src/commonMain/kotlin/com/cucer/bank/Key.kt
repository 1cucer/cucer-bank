/*
 * The key of six digits with which a person opens the app. This file decides what counts as a key, how it is kept
 * and how often it may be tried. The screen around it is in Entrance.kt.
 */
package com.cucer.bank

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable

/** A key has this many digits. */
const val KEY_LENGTH = 6

/** So many wrong keys in a row are forgiven. After that every further one costs a wait. */
internal const val FREE_TRIES = 5
/** The first wait. It doubles with every further wrong key. */
private const val FIRST_WAIT_MILLIS = 30_000L
/** The longest wait, so that a child with the phone does not lock its parents out for a day. */
private const val LONGEST_WAIT_MILLIS = 15 * 60_000L

/**
 * What is kept of a key: never the key itself, only a fingerprint of it that cannot be turned back, and the count of
 * [wrong] tries, so that closing the app does not give new ones.
 *
 * Six digits are a million keys, and a computer that holds this text can try them all. The key keeps people out of
 * the app. What keeps the stored text safe is the [SealedVault] around it.
 */
@Serializable
internal data class KeptKey(val salt: String, val print: String, val wrong: Int = 0, val waitUntil: Long = 0) {
    /** Whether these are the digits the key was made from. */
    fun fits(digits: String) = print == printOf(digits, salt)

    /** The same key after one more wrong try at the time [now]. */
    fun afterWrong(now: Long): KeptKey {
        val beyond = wrong + 1 - FREE_TRIES
        val wait = if (beyond < 0) 0 else (FIRST_WAIT_MILLIS shl beyond.coerceAtMost(10)).coerceAtMost(LONGEST_WAIT_MILLIS)
        return copy(wrong = wrong + 1, waitUntil = if (wait == 0L) 0 else now + wait)
    }

    /** How long nobody may try at the time [now]. A clock that was turned back does not make it longer than it can be. */
    fun waits(now: Long) = (waitUntil - now).coerceIn(0, LONGEST_WAIT_MILLIS)

    companion object {
        /** A new key from these [digits], with a salt of its own. */
        @OptIn(ExperimentalUuidApi::class)
        fun of(digits: String): KeptKey = Uuid.random().toHexString().let { KeptKey(it, printOf(digits, it)) }

        /** Hashes many times over, which one try does not notice and a million tries do. */
        private fun printOf(digits: String, salt: String): String {
            val start = "$salt:$digits".encodeToByteArray()
            var print = sha256(start)
            repeat(ROUNDS) { print = sha256(print + start) }
            return print.toHexString()
        }

        private const val ROUNDS = 10_000
    }
}

/** Whether somebody would guess these digits first: all the same, or counted up or down. */
internal fun isEasyKey(digits: String) = digits.zipWithNext { a, b -> b - a }.distinct().singleOrNull() in -1..1

/** The first 32 bits of the fractional parts of the cube roots of the first 64 primes, as the standard gives them. */
private val K = ("428a2f98 71374491 b5c0fbcf e9b5dba5 3956c25b 59f111f1 923f82a4 ab1c5ed5 d807aa98 12835b01 243185be 550c7dc3 72be5d74 80deb1fe " +
    "9bdc06a7 c19bf174 e49b69c1 efbe4786 0fc19dc6 240ca1cc 2de92c6f 4a7484aa 5cb0a9dc 76f988da 983e5152 a831c66d b00327c8 bf597fc7 c6e00bf3 " +
    "d5a79147 06ca6351 14292967 27b70a85 2e1b2138 4d2c6dfc 53380d13 650a7354 766a0abb 81c2c92e 92722c85 a2bfe8a1 a81a664b c24b8b70 c76c51a3 " +
    "d192e819 d6990624 f40e3585 106aa070 19a4c116 1e376c08 2748774c 34b0bcb5 391c0cb3 4ed8aa4a 5b9cca4f 682e6ff3 748f82ee 78a5636f 84c87814 " +
    "8cc70208 90befffa a4506ceb bef9a3f7 c67178f2").split(' ').map { it.toUInt(16).toInt() }.toIntArray()

/** SHA-256 as FIPS 180-4 describes it. The platforms share no ready-made one, and a test compares this with the JVM's own. */
internal fun sha256(message: ByteArray): ByteArray {
    val whole = ByteArray((message.size + 9 + 63) / 64 * 64)
    message.copyInto(whole)
    whole[message.size] = 0x80.toByte()
    val bits = message.size * 8L
    for (i in 0..7) whole[whole.size - 1 - i] = (bits ushr (8 * i)).toByte()
    val h = intArrayOf(0x6a09e667, 0xbb67ae85.toInt(), 0x3c6ef372, 0xa54ff53a.toInt(), 0x510e527f, 0x9b05688c.toInt(), 0x1f83d9ab, 0x5be0cd19)
    val w = IntArray(64)
    for (block in whole.indices step 64) {
        for (i in 0..15) w[i] = (0..3).fold(0) { word, k -> (word shl 8) or (whole[block + 4 * i + k].toInt() and 0xff) }
        for (i in 16..63) {
            val a = w[i - 15]
            val b = w[i - 2]
            w[i] = w[i - 16] + (a.rotateRight(7) xor a.rotateRight(18) xor (a ushr 3)) + w[i - 7] + (b.rotateRight(17) xor b.rotateRight(19) xor (b ushr 10))
        }
        val v = h.copyOf()
        for (i in 0..63) {
            val e = v[4]
            val a = v[0]
            val one = v[7] + (e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)) + ((e and v[5]) xor (e.inv() and v[6])) + K[i] + w[i]
            val two = (a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)) + ((a and v[1]) xor (a and v[2]) xor (v[1] and v[2]))
            v.copyInto(v, 1, 0, 7)
            v[4] += one
            v[0] = one + two
        }
        for (i in h.indices) h[i] += v[i]
    }
    return ByteArray(32) { (h[it / 4] ushr (24 - it % 4 * 8)).toByte() }
}
