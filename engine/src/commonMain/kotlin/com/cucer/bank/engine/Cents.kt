/*
 * Money as whole cents: calculating with it, showing it, and reading what a person typed.
 */
package com.cucer.bank.engine

import kotlin.jvm.JvmInline
import kotlin.math.absoluteValue
import kotlinx.serialization.Serializable

/** Money, in whole cents. There is no way in from a floating point number, so nothing is ever rounded away. */
@Serializable
@JvmInline
value class Cents(val value: Long) : Comparable<Cents> {
    // Adding and subtracting whole numbers is exact.
    operator fun plus(other: Cents) = Cents(value + other.value)
    operator fun minus(other: Cents) = Cents(value - other.value)
    operator fun unaryMinus() = Cents(-value)
    override fun compareTo(other: Cents) = value.compareTo(other.value)

    /** `€1,234.56`, or `€1,234` without [decimals] (the cents are dropped, never rounded up). */
    fun format(decimals: Boolean = true): String = buildString {
        if (value < 0) append('−')
        append('€')
        append((value / 100).absoluteValue.toString().reversed().chunked(3).joinToString(",").reversed())
        if (decimals) append('.').append((value % 100).absoluteValue.toString().padStart(2, '0'))
    }

    override fun toString() = format()

    companion object {
        /** No money. */
        val Zero = Cents(0)

        /** The largest amount a person can type, ten million euros. It keeps every later sum far from overflowing. */
        val Largest = Cents(1_000_000_000)

        /**
         * Reads an amount the way people type it, or returns null when it is not clear what they meant.
         *
         * Europeans write `1.234,56` and Americans `1,234.56`, so neither sign has a fixed meaning. The last
         * separator is the decimal one when one or two digits follow it. Any other separator must split the
         * number into groups of three. `12.3456` fits neither reading, and guessing with money is worse than asking.
         */
        fun parse(text: String): Cents? {
            val typed = text.filterNot { it.isWhitespace() || it == '€' }
            if (typed.isEmpty() || typed.any { it !in '0'..'9' && it != '.' && it != ',' }) return null
            val last = typed.indexOfLast { it == '.' || it == ',' }
            val hasDecimals = last >= 0 && typed.length - last - 1 in 1..2
            val whole = if (hasDecimals) typed.take(last) else typed
            val decimals = if (hasDecimals) typed.drop(last + 1).padEnd(2, '0') else "00"

            val separators = whole.filter { it == '.' || it == ',' }.toSet()
            // Thousands use one sign throughout, and never the sign that already marks the decimals.
            if (separators.size > 1 || (hasDecimals && typed[last] in separators)) return null
            val groups = whole.split('.', ',')
            if (groups.size > 1 && (groups.first().length !in 1..3 || groups.drop(1).any { it.length != 3 })) return null
            // "0,500" is half a euro to some and nothing anybody would write for five hundred.
            if (groups.size > 1 && groups.first().startsWith('0')) return null
            val digits = groups.joinToString("")
            if (digits.isEmpty() || digits.length > 10) return null
            return Cents(digits.toLong() * 100 + decimals.toLong()).takeIf { it <= Largest }
        }
    }
}

/** Lets the code say `890.euros`. */
val Int.euros get() = Cents(this * 100L)

/** Adds amounts up to the exact cent. */
fun Iterable<Cents>.sum() = Cents(sumOf { it.value })
