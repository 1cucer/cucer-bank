package com.cucer.bank

import com.cucer.bank.engine.Category
import com.cucer.bank.engine.Recurring
import com.cucer.bank.engine.Wish
import com.cucer.bank.engine.endingAfter
import com.cucer.bank.engine.euros
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/** Loans, wishes, limits and the backup, from the press to what is kept. */
class PlansTest {
    private val today = LocalDate(2026, 12, 26)
    private fun own(vault: Vault = Vault.InMemory()) = BankState(today, vault = vault).apply { showOwn(); begin(5000.euros, 2000.euros, 15, 600.euros, 20.euros) }

    @Test fun aLoanIsReckonedAndCanBeTakenBack() {
        val state = own()
        state.putRecurring(null, Recurring(5, "Monitor", -(36.euros), interest = 8.64).endingAfter(36, today))
        val debt = state.debts.single()
        assertEquals(36, debt.payments)
        assertTrue(debt.owed < (36 * 36).euros && debt.interest.value > 0)
        assertEquals(LocalDate(2029, 12, 5), debt.ends)
        state.undo()
        assertTrue(state.debts.isEmpty())
    }

    @Test fun plansSurviveARestart() {
        val vault = Vault.InMemory()
        val state = own(vault)
        val wish = Wish("Headphones", 300.euros, today)
        state.addWish(wish)
        state.setLimit(Category.Food, 250.euros)
        val later = BankState(today, vault = vault)
        assertEquals(setOf(wish), later.holding.wishes.toSet())
        assertEquals(mapOf(Category.Food to 250.euros), later.holding.limits)
        later.removeWish(wish)
        later.setLimit(Category.Food, null)
        assertTrue(later.holding.wishes.isEmpty() && later.holding.limits.isEmpty())
    }

    @Test fun aBackupOpensOnAnotherDevice() {
        val first = own().apply { addWish(Wish("Headphones", 300.euros, today)) }
        val second = BankState(today)
        second.restore(first.backup())
        assertTrue(second.showsOwn)
        assertEquals(first.bank, second.bank)
    }

    /** A wrong file must never cost anybody their figures. */
    @Test fun aWrongFileChangesNothing() {
        val state = own()
        val before = state.bank
        assertFailsWith<IllegalArgumentException> { state.restore(BankState(today).backup()) }
        assertFailsWith<IllegalArgumentException> { state.restore("Date;Amount") }
        assertEquals(before, state.bank)
    }
}
