package com.cucer.bank.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class WhatIfTest {
    private val account = Account("Everyday", own = true)
    private val plan = Holding(account, Spending(40.euros), listOf(Recurring(1, "Pay", 2000.euros), Recurring(3, "Rent", Cents(-90_001))))

    @Test fun noQuestionChangesNothing() {
        assertFalse(WhatIf().isOn)
        assertEquals(plan, WhatIf.None.applyTo(plan))
    }

    /** What is gone completely must not stay behind as an item of nothing, which no plan allows. */
    @Test fun whatShrinksToNothingIsLeftOut() {
        val without = WhatIf(income = -100, spending = -100).applyTo(plan)
        assertEquals(listOf("Rent"), without.recurring.map { it.label })
        assertEquals(Cents.Zero, without.spending.daily)
        assertFailsWith<IllegalArgumentException> { WhatIf(bills = -101) }
    }

    /** A bill keeps its day, its sign and is exact to the cent. */
    @Test fun aChangeIsRoundedToTheCent() {
        val dearer = WhatIf(bills = 10).applyTo(plan).recurring.last()
        assertEquals(Recurring(3, "Rent", Cents(-99_001)), dearer)
        assertEquals(plan.recurring.first(), WhatIf(bills = 10).applyTo(plan).recurring.first())
    }
}
