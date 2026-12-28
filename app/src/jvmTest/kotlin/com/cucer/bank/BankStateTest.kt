package com.cucer.bank

import com.cucer.bank.engine.Demo
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Goal
import com.cucer.bank.engine.Outlook
import com.cucer.bank.engine.Recurring
import com.cucer.bank.engine.Spending
import com.cucer.bank.engine.WhatIf
import com.cucer.bank.engine.euros
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** What a person can do in the app, without drawing it. */
class BankStateTest {
    private val today = LocalDate(2026, 12, 26)
    private val vault = Vault.InMemory()
    private val state = BankState(today, vault)

    /** The app closed and opened again on [date], with the same storage. */
    private fun reopened(date: LocalDate = today) = BankState(date, vault)

    /** Presses the button as often as a payment of this risk needs. */
    private fun BankState.commitForSure() { commit(); if (asksToConfirm) commit() }

    /** The risk shown before paying is the risk that remains after it. */
    @Test fun payingChangesNothingAboutTheFuturesItWasTriedOn() {
        val risk = state.risk
        state.commitForSure()
        assertEquals(Cents.Zero, state.amount)
        assertEquals(risk, state.risk)
    }

    /** The first press only asks, and any change to the payment takes the question back. */
    @Test fun aRiskyPaymentNeedsASecondPress() {
        val before = state.bank
        state.commit()
        assertTrue(state.asksToConfirm)
        assertEquals(before, state.bank)
        state.tryDay(3)
        assertFalse(state.asksToConfirm, "a changed payment is a new question")
        state.tryDay(0)
        state.commit()
        state.commit()
        assertEquals(before.balance(state.selected) - 890.euros, state.balance)
    }

    /** Nobody is asked twice about a payment that is fine. */
    @Test fun aSafePaymentNeedsOnlyOne() {
        val before = state.balance
        state.tryAmount(100.euros, "Shoes")
        state.commit()
        assertEquals(before - 100.euros, state.balance)
        assertEquals("Shoes", state.bank.ledger.entries.last().label)
    }

    /** Four different changes, taken back one by one, end at the very same bank. */
    @Test fun undoBringsEverythingBack() {
        val before = state.bank
        state.commitForSure()
        state.topUp()
        state.setBalance(5.euros)
        state.open("Holiday", 10.euros)
        repeat(4) { state.undo() }
        assertEquals(before, state.bank)
        assertEquals(Demo.Principal, state.selected)
        assertFalse(state.canUndo)
    }

    /** A drag makes many small changes, but for the person it was one. */
    @Test fun oneDragOfTheSpendingSliderIsOneUndo() {
        val before = state.bank
        for (euros in 40..60) state.setSpending(Spending(euros.euros, true))
        state.undo()
        assertEquals(before, state.bank)
        assertFalse(state.canUndo)
    }

    /** Undoing a payment days later must not take back the rent that was due in between. */
    @Test fun undoDoesNotTurnBackTheCalendar() {
        state.commitForSure()
        state.turnTo(LocalDate(2027, 1, 2))
        state.undo()
        assertEquals(LocalDate(2027, 1, 2), state.today)
        assertEquals("Rent", state.bank.ledger.entries.last().label)
    }

    /** Taking the advice about a better day brings the risk within the limit. */
    @Test fun waitingForTheBetterDayMakesItFine() {
        assertTrue(state.risk > Outlook.ACCEPTED_RISK)
        state.tryDay(assertNotNull(state.betterDay))
        assertTrue(state.risk <= Outlook.ACCEPTED_RISK)
        assertNull(state.betterDay)
    }

    /** A plan on one account must not change what another one shows. */
    @Test fun everyAccountHasItsOwnFutures() {
        state.select(Demo.Reserve)
        assertEquals(6000.euros, state.balance)
        assertEquals(6000.euros, state.free, "nothing regular leaves Reserve")
        assertEquals(Cents.Zero, state.amount)
        state.putRecurring(null, Recurring(1, "Savings plan", 200.euros))
        assertEquals(6000.euros + (200 * 5).euros, state.outlook.balance(0, 150))
        state.select(Demo.Principal)
        assertEquals(Cents(26437), state.free, "a change on Reserve must not touch Principal")
    }

    /** A what-if changes only what is shown. The plan and the file stay as they are. */
    @Test fun aWhatIfIsNeverSavedOrAppliedToThePlan() {
        val before = state.bank
        val now = state.risk
        state.tryWhatIf(WhatIf(income = -100))
        assertTrue(state.risk > now)
        assertEquals(now, state.outlookNow.risk(state.amount, state.day))
        assertEquals(before, state.bank)
        assertFalse(reopened().whatIf.isOn)
    }

    /** Editing replaces an item where it stands instead of adding a second one. */
    @Test fun changingAnItemKeepsItsPlaceAndTheOthers() {
        val items = state.holding.recurring
        val raise = Recurring(15, "Salary", 3900.euros)
        state.putRecurring(items.first(), raise)
        assertEquals(listOf(raise) + items.drop(1), state.holding.recurring)
        state.removeRecurring(raise)
        assertEquals(items.drop(1), state.holding.recurring)
    }

    /** Opens the invented statement of the demo, as its button does. */
    private fun readInvented() = state.read(Demo.statement(today).encodeToByteArray())

    /** Reading a file changes nothing until the person agrees, and the same file cannot be added twice. */
    @Test fun aStatementIsShownBeforeItIsBooked() {
        val before = state.bank
        readInvented()
        val reading = assertNotNull(state.reading)
        assertEquals(before, state.bank)
        assertEquals(reading.statement.lines, reading.fresh)
        state.dropStatement()
        assertNull(state.reading)
        readInvented()
        state.acceptStatement(1500.euros)
        assertEquals(1500.euros, state.balance)
        assertNull(state.reading)
        readInvented()
        assertTrue(assertNotNull(state.reading).fresh.isEmpty(), "the same file a second time has nothing new")
        state.undo()
        assertEquals(before, state.bank)
    }

    /** The plan takes over what the statement teaches, and it is still there after closing the app. */
    @Test fun learningReplacesTheGuessAndSurvivesARestart() {
        assertFalse(state.canLearn)
        readInvented()
        state.acceptStatement(state.balance)
        assertTrue(state.canLearn)
        state.learn()
        assertFalse(state.canLearn)
        assertEquals(listOf("Rent", "Car loan", "Phone and streaming", "Salary", "Energy"), state.holding.recurring.map { it.label })
        assertNotNull(state.holding.spending.rhythm)
        assertEquals("Phone and streaming", state.habits?.priceChanges?.single()?.label)
        assertTrue(state.checks.size > 10)
        val again = reopened()
        assertEquals(state.bank, again.bank)
        assertEquals(state.free, again.free)
    }

    /** Saying that a payment is yearly plans it, takes it out of the daily spending, and can be undone. */
    @Test fun aYearlyBillIsPlannedOnceThePersonSaysSo() {
        val csv = "Date;Name;Amount\n" + (1..200).joinToString("\n") {
            "${today.plus(-it, DateTimeUnit.DAY)};${if (it == 100) "Insurance;-520.00" else "Shop;-20.00"}"
        }
        state.showOwn()
        state.read(csv.encodeToByteArray())
        state.acceptStatement(3000.euros)
        val before = state.holding
        val item = assertNotNull(state.habits).seenOnce.single()
        state.comesEveryYear(item)
        assertTrue(item in state.holding.recurring)
        assertTrue(state.holding.spending.daily < before.spending.daily)
        assertFalse(state.canLearn)
        assertTrue(assertNotNull(state.habits).seenOnce.isEmpty())
        state.undo()
        assertEquals(before, state.holding)
    }

    /** Without a plan there is nothing to protect, so the first statement becomes the plan. */
    @Test fun anEmptyAccountLearnsAtOnce() {
        state.showOwn()
        readInvented()
        state.acceptStatement(2000.euros)
        assertEquals(5, state.holding.recurring.size)
        assertFalse(state.canLearn)
    }

    /** The wrong file leaves a message, and the next good file removes it. */
    @Test fun aFileThatIsNoStatementIsExplained() {
        state.read("hello".encodeToByteArray())
        assertNull(state.reading)
        assertNotNull(state.fileNews)
        readInvented()
        assertNull(state.fileNews)
    }

    /** The first part leaves today, the others are scheduled, and one undo takes back all of them. */
    @Test fun aPaymentInPartsIsPaidNowAndPromisedForLater() {
        val before = state.balance
        state.tryParts(3)
        assertEquals(state.riskByParts[3], state.risk, "the sky and the choice must tell the same story")
        val risk = state.risk
        state.commitForSure()
        assertEquals(before - Cents(29668), state.balance)
        assertEquals(listOf(Cents(29666), Cents(29666)), state.holding.scheduled.map { it.amount })
        assertEquals("Camera lens, part 2 of 3", state.holding.scheduled.first().label)
        assertEquals(risk, state.risk)
        assertEquals(1, state.parts)
        state.undo()
        assertEquals(before, state.balance)
        assertTrue(state.holding.scheduled.isEmpty())
    }

    /** A chosen day and monthly parts exclude each other. */
    @Test fun choosingADayMeansPayingAtOnce() {
        state.tryParts(2)
        state.tryDay(5)
        assertEquals(1, state.parts)
        state.tryParts(4)
        assertEquals(0, state.day)
    }

    /** Pressing the button of a warning leaves exactly the risk that the button promised. */
    @Test fun theDangerGoesAwayWithItsRemedy() {
        state.commitForSure()
        val danger = assertNotNull(state.danger)
        assertEquals(state.outlookNow.risk(), danger.risk)
        val remedy = danger.remedies.first()
        state.apply(remedy)
        assertEquals(remedy.risk, state.outlookNow.risk())
        state.undo()
        assertEquals(danger, state.danger)
    }

    /** The proposed monthly transfer really reaches the goal, also when the months have passed. */
    @Test fun savingWhatAGoalNeedsMakesItSure() {
        state.select(Demo.GrandTour)
        val goal = Goal("Bike", 2000.euros, LocalDate(2027, 6, 26))
        state.addGoal(goal)
        val reach = assertNotNull(state.reach(goal))
        assertEquals(0.0, reach.odds)
        state.saveFor(goal, Demo.Principal, reach.perMonth)
        assertEquals(16, state.bank.standing.single().dayOfMonth, "the day after the salary")
        assertEquals(1.0, state.reach(goal)?.odds)
        val later = reopened(LocalDate(2027, 6, 26))
        assertNull(later.reach(goal))
        assertTrue(later.balance >= goal.target)
    }

    /** The bank and the selected account come back as they were left. */
    @Test fun everythingIsStillThereAfterClosingTheApp() {
        state.commitForSure()
        state.open("Holiday", 75.euros)
        val again = reopened()
        assertEquals(state.bank, again.bank)
        assertEquals("Holiday", again.selected.name)
        assertNull(again.notice)
    }

    /** A promise is kept on its day, even if nobody opened the app. */
    @Test fun aScheduledPaymentIsMadeWhileTheAppIsClosed() {
        val balance = state.balance
        state.tryDay(2)
        state.tryAmount(100.euros, "Gift")
        state.commitForSure()
        val later = reopened(LocalDate(2026, 12, 28))
        assertEquals(balance - 100.euros, later.balance)
        assertTrue(later.holding.scheduled.isEmpty())
    }

    /** Changing or erasing one leaves the other exactly as it was. */
    @Test fun ownFiguresAndTheDemoNeverTouchEachOther() {
        val demo = state.bank
        state.showOwn()
        assertEquals(Cents.Zero, state.balance)
        assertEquals(0.0, state.risk, "an empty account is at zero, not below it")
        state.setBalance(1234.euros)
        state.showDemo()
        assertEquals(demo, state.bank)
        state.startOver()
        state.showOwn()
        assertEquals(1234.euros, state.balance)
        assertEquals(1234.euros, reopened().balance)
        state.startOver()
        assertEquals(Cents.Zero, state.balance)
    }

    /** A text that cannot be read is kept under another name, and the person is told. */
    @Test fun damagedFiguresAreSetAsideAndNotLost() {
        for (damaged in listOf("not json", "{}", """{"version":99}""")) {
            vault.write(Vault.BANK, damaged)
            val fresh = reopened()
            assertNotNull(fresh.notice)
            assertEquals(Demo.Principal, fresh.selected)
            assertEquals(damaged, vault.read(Vault.UNREADABLE))
        }
    }

    /** Without storage the app still works, but it does not pretend to remember. */
    @Test fun aDeviceThatRefusesToSaveIsReported() {
        val refusing = object : Vault {
            override fun read(name: String): String? = error("no")
            override fun write(name: String, text: String) = error("no")
            override fun remove(name: String) = error("no")
        }
        val other = BankState(today, refusing)
        other.commitForSure()
        assertEquals(BankState.CANNOT_SAVE, other.notice)
        assertTrue(other.canUndo, "the app still works")
    }

    /** Writing twice leaves one file with the latest text and no leftovers. */
    @Test fun filesKeepTheTextAndReplaceIt() {
        val folder = Files.createTempDirectory("vault").toFile()
        try {
            val files = FileVault(folder.resolve("new"))
            assertNull(files.read("bank"))
            files.write("bank", "one €")
            files.write("bank", "two €")
            assertEquals("two €", files.read("bank"))
            assertEquals(listOf("bank.json"), folder.resolve("new").list()!!.toList())
        } finally {
            folder.deleteRecursively()
        }
    }

    /** The desktop app closed and opened again, with real files in between. */
    @Test fun theDesktopAppFindsItsFiguresInItsFiles() {
        val folder = Files.createTempDirectory("vault").toFile()
        try {
            val first = BankState(today, FileVault(folder))
            first.tryAmount(100.euros, "Shoes")
            first.commitForSure()
            val second = BankState(today, FileVault(folder))
            assertEquals(first.balance, second.balance)
            assertEquals("Shoes", second.bank.ledger.entries.last().label)
        } finally {
            folder.deleteRecursively()
        }
    }

    /** Whenever the demo is opened, its first payment is risky and waiting helps. */
    @Test fun theDemoTellsTheSameStoryOnAnyDate() {
        for (days in 0..360 step 9) {
            val other = BankState(LocalDate(2027, 1, 1).plus(days, DateTimeUnit.DAY))
            assertEquals(Cents(26437), other.free, "${other.today}")
            assertTrue(other.risk > 0.2, "${other.today}: ${other.risk}")
            assertNotNull(other.betterDay, "${other.today}")
        }
    }

    /** "None" is said only when it is really none. */
    @Test fun smallRisksAreNotHidden() {
        assertEquals("none", outOf100(0.0))
        assertEquals("fewer than 1", outOf100(0.0005))
        assertEquals("more than 99", outOf100(0.9995))
        assertEquals("43", outOf100(0.43))
    }

    /** 11th, 12th and 13th are the exceptions that such code usually gets wrong. */
    @Test fun daysAreSpokenAsPeopleSayThem() {
        val spoken = listOf(1, 2, 3, 4, 11, 12, 13, 21, 22, 23, 30, 31).map { monthDay(it).substringBefore(' ') }
        assertEquals(listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "22nd", "23rd", "30th", "31st"), spoken)
    }

    /** The button that moves money over must not empty an account that needs its money for its own bills. */
    @Test fun helpComesOnlyFromAnAccountThatCanSpareIt() {
        val state = BankState(today)
        val fullest = state.bank.accounts.filter { it != state.selected }.maxBy(state.bank::balance)
        assertEquals(fullest, state.helper)
        val everyday = state.selected
        state.select(fullest)
        state.putRecurring(null, Recurring(state.outlookNow.date(3).day, "Tax", -state.balance))
        state.select(everyday)
        assertTrue(state.helper != fullest, "its money is spoken for")
    }

    /** The shocks are about the plan. Trying things on the same screen does not move them. */
    @Test fun shocksIgnoreWhatIsOnlyTried() {
        val state = BankState(today)
        val before = state.shocks
        assertEquals(4, before.risks.size)
        state.tryAmount(2000.euros)
        state.tryWhatIf(WhatIf(income = -100))
        assertEquals(before, state.shocks)
        state.setBalance(100_000.euros)
        assertEquals(before.risks.keys, state.shocks.withstood)
    }
}
