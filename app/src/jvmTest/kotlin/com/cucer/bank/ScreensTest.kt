package com.cucer.bank

import com.cucer.bank.engine.Demo
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onFirst
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Goal
import com.cucer.bank.engine.Recurring
import com.cucer.bank.engine.Standing
import com.cucer.bank.engine.euros
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/**
 * The app used the way a person uses it: typing into the fields and pressing the buttons on the real
 * screens. The other tests call the state directly and cannot see a button that does nothing.
 */
@OptIn(ExperimentalTestApi::class)
class ScreensTest {
    private val state = BankState(LocalDate(2026, 12, 26))

    /** Opens the app on [tab] and carries out [steps] on it. */
    private fun use(tab: Tab, steps: ComposeUiTest.() -> Unit) = runComposeUiTest {
        setContent { App(state, Drawing(calm = true), first = tab) }
        steps()
    }

    /** Scrolls to the button with this text and clicks it with a mouse. */
    private fun ComposeUiTest.press(text: String) { onNodeWithText(text).performScrollTo().performMouseInput { click() }; waitForIdle() }
    /** The text field with this label. */
    private fun ComposeUiTest.field(label: String) = onNode(hasContentDescription(label) and hasSetTextAction()).performScrollTo()

    /** Two items in a row, one of each kind, through the same form. */
    @Test fun addingIncomeAndABill() {
        state.showOwn()
        use(Tab.Month) {
            onNodeWithText("Add").performScrollTo().assertIsNotEnabled()
            press("Comes in", last = true)
            field("Name").performTextInput("Wage")
            field("Amount").performTextInput("2.000")
            field("Day, 1 to 31").performTextReplacement("15")
            press("Add")
            assertEquals(listOf(Recurring(15, "Wage", 2000.euros)), state.holding.recurring)

            // The form is empty again and ready for the next one.
            onNodeWithText("Add").performScrollTo().assertIsNotEnabled()
            press("Goes out", last = true)
            field("Name").performTextInput("Flat")
            field("Amount").performTextInput("750,50")
            press("Add")
            assertEquals(Recurring(15, "Flat", -Cents(75050)), state.holding.recurring.last())
        }
    }

    /** From a typed question to the payment on the sky, without a model, as on a phone. */
    @Test fun askingARobot() = use(Tab.Ask) {
        onNodeWithText("Send").performScrollTo().assertIsNotEnabled()
        field("Your question").performTextInput("Can I pay 450 on 15 February?")
        press("Send")
        press("See it on the sky")
        assertEquals(450.euros, state.amount)
        assertEquals(LocalDate(2027, 2, 15), state.outlook.date(state.day))
        // It opened the Risk Office, and the conversation is still there afterwards.
        press("Concierge")
        onNodeWithText("Can I pay 450 on 15 February?").assertExists()
    }

    /** A wish goes to the Secretariat, and is kept only after a yes. */
    @Test fun leavingARequest() = use(Tab.Ask) {
        press("Secretariat")
        field("Your question").performTextInput("Zebra stripes please")
        press("Send")
        press("Keep it")
        onNodeWithText("Kept on this device. It was not sent.").assertExists()
        press("Delete")
        onNodeWithText("Delete").assertDoesNotExist()
    }

    /** People press a button while the page is still gliding from the wheel. That press must count. */
    @Test fun aButtonAnswersWhileThePageIsStillScrolling() = pressWhileScrolling(-3f)

    /** Linux scrolls further with every step of the wheel. A quick page must not carry the button away from the pointer. */
    @Test fun aButtonAnswersWhileThePageScrollsFast() = pressWhileScrolling(-20f)

    private fun pressWhileScrolling(steps: Float) {
        state.showOwn()
        use(Tab.Accounts) {
            field("Name").performTextInput("Holiday")
            val button = onNodeWithText("Open account").performScrollTo()
            mainClock.autoAdvance = false
            button.performMouseInput { moveTo(center); scroll(steps) }
            mainClock.advanceTimeByFrame()
            val before = button.fetchSemanticsNode().positionInRoot.y
            mainClock.advanceTimeByFrame()
            assertTrue(button.fetchSemanticsNode().positionInRoot.y != before, "the page must be moving for this test to mean anything")
            button.performMouseInput { click() }
            mainClock.autoAdvance = true
            waitForIdle()
            assertEquals("Holiday", state.selected.name)
        }
    }

    /** Five fields lead a new person to their own answer. */
    @Test fun startingWithOnesOwnFigures() = use(Tab.Today) {
        press("Use my own figures")
        onNodeWithText("Show my futures").performScrollTo().assertIsNotEnabled()
        field("In your account now").performTextInput("1500")
        field("Comes in each month").performTextInput("2400")
        field("On day, 1 to 31").performTextReplacement("27")
        field("Rent and other bills each month").performTextInput("1100")
        field("Food and everything else on a usual day").performTextInput("25")
        press("Show my futures")
        assertEquals(1500.euros, state.balance)
        assertEquals(listOf(Recurring(27, "Income", 2400.euros), Recurring(1, "Rent and bills", -(1100.euros))), state.holding.recurring)
        field("What it costs").performTextInput("20")
        onNodeWithText("Yes.").assertExists()
        field("What it costs").performTextReplacement("9000")
        onNodeWithText("No, it is more than you have.").assertExists()
        press("See it on the sky")
        assertEquals(9000.euros, state.amount)
    }

    /** Everything that is not on the first screen is one step away. */
    @Test fun findingTheOtherSections() = use(Tab.Today) {
        press("The House")
        press("Open Treasury")
        onNodeWithText("Cash Flow").assertExists()
        press("General Ledger")
        onNodeWithText("Payment Calendar").assertExists()
    }

    /** A week later the app asks, and one press sets the balance it expected. */
    @Test fun confirmingTheBalanceAfterAWeek() {
        state.showOwn()
        state.begin(1000.euros, 2000.euros, 1, 0.euros, 20.euros)
        state.turnTo(LocalDate(2027, 1, 4))
        use(Tab.Today) {
            press("That is right")
            onNodeWithText("Is this still right?").assertDoesNotExist()
        }
        assertEquals(LocalDate(2027, 1, 4), state.holding.checkedOn)
        assertEquals(1000.euros + 2000.euros - 180.euros, state.balance)
    }

    /** A yearly bill asks for its month, and is listed among what is coming up. */
    @Test fun addingAYearlyBill() {
        state.showOwn()
        use(Tab.Month) {
            press("Every year")
            press("Mar")
            field("Name").performTextInput("Insurance")
            field("Amount").performTextInput("520")
            field("Day, 1 to 31").performTextReplacement("2")
            press("Add")
            assertEquals(Recurring(2, "Insurance", -(520.euros), every = 12, month = 3), state.holding.recurring.single())
            onNodeWithText("Every year, next on 2 March").assertExists()
            press("General Ledger")
            onNodeWithText("2 March, every year").assertExists()
        }
    }

    /** The buttons next to an item act on that item. */
    @Test fun changingAndRemovingAnItem() {
        val rent = state.holding.recurring.single { it.label == "Rent" }
        use(Tab.Month) {
            // The list is sorted by day, and the rent on the 1st comes first.
            onAllNodesWithText("Change")[0].performScrollTo().performMouseInput { click() }
            field("Amount").performTextReplacement("1200")
            press("Save")
            assertEquals(rent.copy(amount = -(1200.euros)), state.holding.recurring.single { it.label == "Rent" })
            onAllNodesWithText("Remove")[0].performScrollTo().performMouseInput { click() }
            waitForIdle()
            assertTrue(state.holding.recurring.none { it.label == "Rent" })
        }
    }

    /** After an undo the field shows the old balance again, and not what was typed. */
    @Test fun settingABalanceFollowedByUndo() = use(Tab.Accounts) {
        val before = state.balance
        field("Balance of Principal").performTextReplacement("1.850,50")
        press("Set balance")
        assertEquals(Cents(185050), state.balance)
        press("Undo")
        assertEquals(before, state.balance)
        onNode(hasSetTextAction() and hasContentDescription("Balance of Principal") and hasText(before.format().drop(1))).assertExists()
    }

    /** The button stays off, and the field says how to write it. */
    @Test fun anUnclearAmountCannotBeUsed() = use(Tab.Accounts) {
        field("Balance of Principal").performTextReplacement("12.3456")
        onNodeWithText("Set balance").performScrollTo().assertIsNotEnabled()
        onNodeWithText("Write it like 1234.56").assertExists()
    }

    /** A transfer arrives on the other account, and a new account is shown at once. */
    @Test fun movingMoneyAndOpeningAnAccount() = use(Tab.Accounts) {
        field("Amount").performTextInput("200")
        press("Move to Reserve")
        assertEquals(6200.euros, state.bank.balance(Demo.Reserve))
        field("Name").performTextInput("Holiday")
        field("Balance").performTextInput("75")
        press("Open account")
        assertEquals("Holiday", state.selected.name)
        assertEquals(75.euros, state.balance)
    }

    /** The whole way of a risky payment, and the empty form that follows it. */
    @Test fun payingWithAConfirmation() = use(Tab.Simulate) {
        val before = state.balance
        press("Pay €890 now")
        assertEquals(before, state.balance)
        press("Pay €890 anyway")
        assertEquals(before - 890.euros, state.balance)
        assertEquals("Camera lens", state.bank.ledger.entries.last().label)
        onNodeWithText("Set an amount").performScrollTo().assertIsNotEnabled()
        field("Exact amount").performTextInput("12,30")
        onNodeWithText("Pay €12.30 now").performScrollTo().assertIsEnabled()
    }

    /** From a file to a graded forecast, using only the buttons. */
    @Test fun importingAStatement() = use(Tab.Habits) {
        press("Try an invented statement")
        field("What Principal holds now, as your bank shows it").performTextReplacement("1.750,25")
        press("Add to Principal")
        assertEquals(Cents(175025), state.balance)
        press("Use this in my plan")
        assertTrue(!state.canLearn)
        onNodeWithText("forecasts held", substring = true).assertExists()
        onNodeWithText("Corner Market", substring = true).assertExists()
    }

    /** Six months ahead is where the slider starts. */
    @Test fun addingAGoal() = use(Tab.Goals) {
        field("What for").performTextInput("Bike")
        field("Have on Principal").performTextInput("3000")
        press("Add goal")
        assertEquals(Goal("Bike", 3000.euros, LocalDate(2027, 6, 26)), state.holding.goals.single())
        press("Remove goal")
        assertTrue(state.holding.goals.isEmpty())
    }

    /** A standing transfer can be started and stopped. */
    @Test fun movingMoneyEveryMonth() = use(Tab.Accounts) {
        press("Every month")
        field("Amount").performTextInput("150")
        field("Day, 1 to 31").performTextReplacement("16")
        press("Move to Reserve")
        assertEquals(Standing(16, "To Reserve", Demo.Principal, Demo.Reserve, 150.euros), state.bank.standing.single())
        press("Stop")
        assertTrue(state.bank.standing.isEmpty())
    }

    /** A ready-made question sets its sliders, and one button takes it back. */
    @Test fun askingWhatIfAndGoingBack() = use(Tab.Simulate) {
        press("Income stops")
        assertEquals(-100, state.whatIf.income)
        press("Back to now")
        assertTrue(!state.whatIf.isOn)
    }

    /** A promise can be taken back from the list of what is coming up. */
    @Test fun cancellingAScheduledPayment() {
        state.tryDay(state.betterDay!!)
        state.commit()
        assertEquals(1, state.holding.scheduled.size)
        use(Tab.Activity) {
            press("Cancel payment")
            assertTrue(state.holding.scheduled.isEmpty())
        }
    }

    /** "Comes in" and "Goes out" name both a figure under the scale and a button in the form; the button is the [last]. */
    private fun ComposeUiTest.press(text: String, last: Boolean) {
        val nodes = onAllNodesWithText(text)
        nodes[if (last) nodes.fetchSemanticsNodes().lastIndex else 0].performScrollTo().performMouseInput { click() }
        waitForIdle()
    }

    /** An account may be below zero. The field shows that, and the button beside it changes it without a minus key. */
    @Test fun aBalanceBelowZero() {
        state.showOwn()
        state.setBalance(-(250.euros))
        use(Tab.Accounts) {
            field("Balance of Principal").assertTextContains("-250")
            field("Balance of Principal").performTextReplacement("−300,50")
            press("Set balance")
            assertEquals(-Cents(30050), state.balance)
            onAllNodesWithText("±").onFirst().performScrollTo().performMouseInput { click() }
            press("Set balance")
            assertEquals(Cents(30050), state.balance)
        }
    }

    /** The conversation holds figures of one account, so it does not follow the person to another one. */
    @Test fun anotherAccountStartsAnotherConversation() = use(Tab.Ask) {
        field("Your question").performTextInput("Can I pay 457?")
        press("Send")
        onNodeWithText("Can I pay 457?").assertExists()
        runOnUiThread { state.select(Demo.GrandTour) }
        waitForIdle()
        onNodeWithText("Can I pay 457?").assertDoesNotExist()
    }

    /** The file window of a phone sends the app to the background. The person must come back to where they were. */
    @Test fun unlockingReturnsToTheSamePlace() = runComposeUiTest {
        val covered = mutableListOf<Boolean>()
        val reader = object : ScreenLock {
            override val label = "Test ID"
            override suspend fun ask() = ScreenLock.Answer.Yes
            override fun cover(on: Boolean) { covered += on }
        }
        val owner = object : LifecycleOwner { override val lifecycle = LifecycleRegistry.createUnsafe(this) }
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        val device = Device(Vault.InMemory(mutableMapOf("lock" to "on")), lock = reader, drawing = Drawing(calm = true))
        setContent { CompositionLocalProvider(LocalLifecycleOwner provides owner) { App(device) } }
        waitForIdle()
        press("Concierge")
        field("Your question").performTextInput("Can I pay 457?")
        press("Send")
        runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.CREATED }
        waitForIdle()
        onNodeWithText("Locked").assertExists()
        onNodeWithText("Can I pay 457?").assertDoesNotExist()
        runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        waitForIdle()
        onNodeWithText("Can I pay 457?").assertExists()
        assertEquals(listOf(true), covered, "the system may take no picture of the figures")
    }
}
