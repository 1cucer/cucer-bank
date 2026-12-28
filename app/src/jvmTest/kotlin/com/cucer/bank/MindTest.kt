package com.cucer.bank

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The check that keeps invented figures off the screen. */
class MindTest {
    private fun passes(answer: String, vararg sources: String) = onlyKnownNumbers(answer, sources.toList())

    @Test fun theSameNumberInAnotherStyleIsKnown() {
        for (style in listOf("€1,234.50", "1.234,50 €", "1234.50", "1'234.50", "1\u00A0234,50")) {
            assertTrue(passes("You have $style.", "Balance €1,234.50"), style)
        }
        assertTrue(passes("About €1,234.", "Balance €1,234.50"), "without the cents")
        assertTrue(passes("Pay €890.00", "Pay €890"))
        assertTrue(passes("On the 5th", "2027-01-05"))
    }

    @Test fun anythingElseIsNot() {
        assertFalse(passes("€1,235", "Balance €1,234.50"), "rounded up")
        assertFalse(passes("You have €12.34", "Balance €1,234.50"), "the same digits, a hundred times less")
        assertFalse(passes("€12.5", "125 days"))
        assertFalse(passes("€1,234.00", "Balance €1,234.50"))
        assertFalse(passes("€100 and €7", "€100"), "one wrong number is enough")
        assertFalse(passes("€5"))
    }

    /** An answer without numbers cannot have a wrong one. */
    @Test fun wordsAlonePass() = assertTrue(passes("That is fine."))
}
