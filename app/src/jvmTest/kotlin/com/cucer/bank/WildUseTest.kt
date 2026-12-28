/*
 * Presses everything in every order, as nobody would on purpose, and checks after each press what must always
 * hold. It finds the mistakes that tests of single features miss.
 */
package com.cucer.bank

import com.cucer.bank.engine.Account
import com.cucer.bank.engine.Bank
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Goal
import com.cucer.bank.engine.Outlook
import com.cucer.bank.engine.Recurring
import com.cucer.bank.engine.Spending
import com.cucer.bank.engine.Standing
import com.cucer.bank.engine.WhatIf
import com.cucer.bank.engine.euros
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

class WildUseTest {
    /** Whatever is pressed, nothing crashes, no money appears or vanishes, and what is saved is what is shown. */
    @Test fun nothingBreaksUnderWildUse() = repeat(PEOPLE) { seed ->
        val random = Random(seed)
        val vault = Vault.InMemory()
        var clock = LocalDate(2026, 1, 1).plus(random.nextInt(700), DateTimeUnit.DAY)
        var state = BankState(clock, vault)
        val done = mutableListOf<String>()
        repeat(PRESSES) {
            fun money() = Cents(random.nextLong(1, listOf(500L, 200_000L, 900_000_000L).random(random)))
            fun account(): Account = state.bank.accounts.random(random)
            fun item() = Recurring(random.nextInt(1, 32), "Item ${random.nextInt(5)}", if (random.nextBoolean()) money() else -money(), Recurring.RHYTHMS.random(random), random.nextInt(1, 13))
            val presses = listOf<Pair<String, () -> Unit>>(
                "amount" to { state.tryAmount(money()) },
                "no amount" to { state.tryAmount(Cents.Zero) },
                "day" to { state.tryDay(random.nextInt(-5, 200)) },
                "parts" to { state.tryParts(BankState.PARTS.random(random)) },
                "what if" to { state.tryWhatIf(WhatIf(random.nextInt(-20, 21) * 5, random.nextInt(-20, 21) * 5, random.nextInt(-20, 21) * 5)) },
                "commit" to { state.commit() },
                "commit twice" to { state.commit(); state.commit() },
                "select" to { state.select(account()) },
                "move" to { state.move(account(), account(), money()) },
                "top up" to { state.topUp() },
                "balance" to { state.setBalance(if (random.nextBoolean()) money() else -money()) },
                "open" to { if (state.bank.accounts.size < 5) state.open(listOf("", " Principal ", "Pot ${random.nextInt(9)}").random(random), money()) },
                "spending" to { state.setSpending(Spending(Cents(random.nextLong(0, 30_000)), random.nextBoolean())) },
                "add item" to { if (state.holding.recurring.size < 9) state.putRecurring(null, item()) },
                "change item" to { state.holding.recurring.randomOrNull(random)?.let { state.putRecurring(it, item()) } },
                "remove item" to { state.holding.recurring.randomOrNull(random)?.let(state::removeRecurring) },
                "goal" to { if (state.holding.goals.size < 3) state.addGoal(Goal("Trip", money(), clock.plus(random.nextInt(1, 366), DateTimeUnit.DAY))) },
                "remove goal" to { state.holding.goals.randomOrNull(random)?.let(state::removeGoal) },
                "save for" to { state.holding.goals.randomOrNull(random)?.let { goal -> account().takeIf { it != state.selected }?.let { state.saveFor(goal, it, money()) } } },
                "stop" to { state.bank.standing.randomOrNull(random)?.let(state::stop) },
                "cancel" to { state.holding.scheduled.randomOrNull(random)?.let(state::cancel) },
                "remedy" to { state.danger?.remedies?.randomOrNull(random)?.let(state::apply) },
                "undo" to { state.undo() },
                "own" to { state.showOwn() },
                "demo" to { state.showDemo() },
                "start over" to { if (random.nextInt(4) == 0) state.startOver() },
                "read" to { state.read(statement(random, clock).encodeToByteArray()) },
                "accept" to { state.acceptStatement(money()) },
                "drop" to { state.dropStatement() },
                "learn" to { state.learn() },
                "yearly" to { state.habits?.seenOnce?.randomOrNull(random)?.let(state::comesEveryYear) },
                "days pass" to { clock = clock.plus(random.nextInt(1, 40), DateTimeUnit.DAY); state.turnTo(clock) },
                "reopen" to { state.keep(); state = BankState(clock, vault) },
            )
            val (name, press) = presses.random(random)
            done += name
            try {
                press()
                check(state, vault, clock)
            } catch (reason: Throwable) {
                throw AssertionError("Person $seed after ${done.takeLast(12)}: $reason", reason)
            }
        }
    }

    /** What must hold at any moment. Reading all of this is also what the screens do. */
    private fun check(state: BankState, vault: Vault, clock: LocalDate) {
        assertEquals(clock, state.today)
        assertTrue(state.selected in state.bank.accounts)
        // Every entry leaves one side and reaches another, so all accounts of the world together hold nothing.
        val everyone = state.bank.ledger.entries.flatMap { listOf(it.from, it.to) }.distinct()
        assertEquals(0L, everyone.sumOf { state.bank.balance(it).value })
        assertTrue(state.risk in 0.0..1.0 && state.free >= Cents.Zero)
        assertTrue(state.day in 0..state.outlook.lastDay)
        if (state.trial.isNotEmpty()) assertEquals(state.amount, Cents(state.trial.sumOf { it.amount.value }))
        state.betterDay?.let { assertTrue(state.outlook.risk(state.amount, it) <= Outlook.ACCEPTED_RISK) }
        if (state.free > Cents.Zero) assertTrue(state.outlookThen.risk(state.free) <= Outlook.ACCEPTED_RISK, "free to spend is not free")
        for (day in 0..state.outlook.days) state.outlook.band(day).let { assertTrue(it.low <= it.middle && it.middle <= it.high) }
        verdict(state.outlook, state.amount, state.day, state.risk, state.betterDay, state.parts)
        state.holding.goals.forEach { goal -> state.reach(goal)?.let { assertTrue(it.odds in 0.0..1.0 && it.perMonth >= Cents.Zero) } }
        state.danger?.let { danger -> assertTrue(danger.day in 0..state.outlook.days && danger.remedies.all { it.risk < danger.risk }) }
        state.nextIncome
        state.canLearn
        state.keep()
        val saved = Saved.fromText(vault.read(Vault.BANK) ?: return) // Nothing is written before the first change.
        assertEquals(state.bank, if (saved.showsOwn) saved.own else saved.demo)
    }

    /** An invented statement with a salary, a rent, shopping and one large payment. */
    private fun statement(random: Random, end: LocalDate) = "Date;Name;Amount\n" + (0..random.nextInt(1, 300)).joinToString("\n") {
        val date = end.plus(-it, DateTimeUnit.DAY)
        val (name, amount) = when {
            date.day == 1 -> "Rent" to "-900.00"
            date.day == 27 -> "Work" to "2,600.00"
            random.nextInt(80) == 0 -> "Repair ${random.nextInt(99)}" to "-640.00"
            else -> "Shop" to "-${random.nextInt(1, 60)}.${random.nextInt(10, 100)}"
        }
        "$date;$name;$amount"
    }

    private companion object {
        const val PEOPLE = 40
        const val PRESSES = 60
    }
}
