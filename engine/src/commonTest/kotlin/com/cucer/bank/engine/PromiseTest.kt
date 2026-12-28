/*
 * Holds the app to its most important promise: whoever spends the free amount stays above zero.
 */
package com.cucer.bank.engine

import kotlin.test.Test
import kotlin.test.assertTrue

class PromiseTest {
    /** Fewer futures than in the app make this quick. The result hardly changes with more. */
    private val luck = Luck.draw(count = 1000, seed = 5)

    private fun grade(kind: Kind) {
        for ((seen, days) in listOf("a few months" to 92..180, "most of a year" to 181..364, "over a year" to 365..490)) {
            val broken = kind.brokenPromises(400, days, luck)
            println("Free to spend, ${kind.name}, $seen: broken for ${(broken * 1000).toInt() / 10.0} of 100")
            // The last part is what chance alone adds with 400 people (one standard error at 5 in 100).
            assertTrue(broken <= 1 - Outlook.PROMISE + 0.011, "${kind.name}, $seen: $broken")
        }
    }

    @Test fun freeToSpendHoldsForThePeopleItWasBuiltWith() = familiar.forEach(::grade)

    @Test fun freeToSpendHoldsForStrangers() = strangers.forEach(::grade)
}
