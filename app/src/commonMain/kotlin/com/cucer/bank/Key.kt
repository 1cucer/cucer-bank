/*
 * The key of six digits with which a person opens the app. This file decides what counts as a key, how it is kept
 * and how often it may be tried. The screen around it is in Entrance.kt.
 */
package com.cucer.bank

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
 * What is kept of a key: never the key itself, and the count of [wrong] tries, so that closing the app does not give
 * new ones.
 *
 * The figures are encrypted with a long random secret. The [safe] holds that secret, encrypted with what the six
 * digits become after [rounds] slow rounds. So there is nothing here that says whether digits are right, except that
 * they open the safe.
 *
 * Six digits are a million keys, and somebody who copied this text to a strong computer can try them all. Where the
 * device has a [SealedVault], they would need the device's own secret too. Where it has none, as on Windows and Linux,
 * the digits only slow such a person down.
 */
@Serializable
internal data class KeptKey(val salt: String, val rounds: Int, val safe: String, val wrong: Int = 0, val waitUntil: Long = 0) {
    /** Begins to try these digits. */
    fun attempt(digits: String) = Attempt(digits, salt, rounds)

    /** The secret, when the digits behind this finished [attempt] are the right ones. */
    fun secret(attempt: Attempt): ByteArray? = Lockbox(attempt.key).unseal(SAFE, safe)?.hexToByteArray()

    /** The same key after one more wrong try at the time [now]. */
    fun afterWrong(now: Long): KeptKey {
        val beyond = wrong + 1 - FREE_TRIES
        val wait = if (beyond < 0) 0 else (FIRST_WAIT_MILLIS shl beyond.coerceAtMost(10)).coerceAtMost(LONGEST_WAIT_MILLIS)
        return copy(wrong = wrong + 1, waitUntil = if (wait == 0L) 0 else now + wait)
    }

    /** How long nobody may try at the time [now]. A clock that was turned back does not make it longer than it can be. */
    fun waits(now: Long) = (waitUntil - now).coerceIn(0, LONGEST_WAIT_MILLIS)

    /** Six digits on their slow way to becoming a key. */
    class Attempt(val digits: String, val salt: String, val rounds: Int) {
        private val slow = SlowKey(digits.encodeToByteArray(), salt.encodeToByteArray(), rounds)
        /** Takes a small part of the way. True at the end of it. */
        fun step() = slow.forward(ROUNDS_BETWEEN_PICTURES)
        /** What the digits have become. Goes the rest of the way first. */
        val key: ByteArray get() { slow.forward(); return slow.key }
    }

    companion object {
        /** Begins to make a new key from these [digits], with a salt of its own. */
        fun begin(digits: String) = Attempt(digits, unforeseen(16).toHexString(), ROUNDS)

        /** The kept form of the digits behind [attempt], which from now on guard this [secret]. */
        fun of(attempt: Attempt, secret: ByteArray) = KeptKey(attempt.salt, attempt.rounds, Lockbox(attempt.key).seal(SAFE, secret.toHexString()))

        /** About a quarter of a second on a phone. It is kept beside each key, so a later version can ask for more. */
        private const val ROUNDS = 200_000
        private const val ROUNDS_BETWEEN_PICTURES = 25_000
        private const val SAFE = "safe"
    }
}

/** Whether somebody would guess these digits first: all the same, or counted up or down. */
internal fun isEasyKey(digits: String) = digits.zipWithNext { a, b -> b - a }.distinct().singleOrNull() in -1..1
