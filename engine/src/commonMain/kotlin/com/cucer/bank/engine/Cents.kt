package com.cucer.bank.engine

import kotlin.jvm.JvmInline
import kotlin.math.absoluteValue

/** Money, in whole cents. There is no way in from a floating point number, so nothing is ever rounded away. */
@JvmInline
value class Cents(val value: Long) : Comparable<Cents> {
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
        val Zero = Cents(0)
    }
}

val Int.euros get() = Cents(this * 100L)

fun Iterable<Cents>.sum() = Cents(sumOf { it.value })
