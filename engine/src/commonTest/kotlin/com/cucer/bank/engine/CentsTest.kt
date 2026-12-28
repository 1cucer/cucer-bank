package com.cucer.bank.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.random.Random

class CentsTest {
    /** Written the European or the American way, with or without cents, a thousand random amounts come back exactly. */
    @Test fun everyWayOfWritingAnAmountGivesTheSameAmount() {
        val random = Random(7)
        repeat(1000) {
            val amount = Cents(random.nextLong(0, Cents.Largest.value + 1))
            val american = amount.format().drop(1)
            assertEquals(amount, Cents.parse(american), american)
            val european = american.map { if (it == ',') '.' else if (it == '.') ',' else it }.joinToString("")
            assertEquals(amount, Cents.parse("$european €"), european)
            assertEquals(amount, Cents.parse(american.filter { it != ',' }))
        }
    }

    /** Nobody writes five hundred as "0,500". It could be half a euro as well, and guessing with money is worse than asking. */
    @Test fun aNumberThatBeginsWithZeroHasNoThousands() {
        for (text in listOf("0,500", "0.999", "00.500", "012,345")) assertNull(Cents.parse(text), text)
        assertEquals(Cents(50), Cents.parse("0,50"))
        assertEquals(500.euros, Cents.parse("500"))
        assertEquals(Cents.Zero, Cents.parse("0"))
    }

    /** An amount above the limit is refused and never cut down to it. */
    @Test fun theLargestAmountIsTheLast() {
        assertEquals(Cents.Largest, Cents.parse("10,000,000.00"))
        assertNull(Cents.parse("10,000,000.01"))
        assertNull(Cents.parse("99999999999999999999"))
    }

    /** Cents are dropped and never rounded up, so that the app cannot promise money that is not there. */
    @Test fun aShortAmountIsNeverMoreThanTheRealOne() {
        assertEquals("€1", Cents(199).format(decimals = false))
        assertEquals("−€1,999", Cents(-199_999).format(decimals = false))
        assertEquals("−€0.05", Cents(-5).format())
    }

    @Test fun amountsAddUp() {
        assertEquals(Cents(30), listOf(Cents(10), Cents(20)).sum())
        assertEquals(Cents.Zero, emptyList<Cents>().sum())
        assertTrue(Cents(-1) < Cents.Zero)
    }
}
