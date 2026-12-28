package com.cucer.bank

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.euros
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The field for money, typed into the way people do. */
@OptIn(ExperimentalTestApi::class)
class ControlsTest {
    private var amount by mutableStateOf<Cents?>(null)

    private fun typing(canBeOverdrawn: Boolean = false, steps: ComposeUiTest.(SemanticsNodeInteraction) -> Unit) = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalType provides loadType()) { MoneyField("Amount", amount, { amount = it }, canBeOverdrawn = canBeOverdrawn) }
        }
        steps(onNode(hasSetTextAction()))
    }

    /** While it is not clear what is meant there is no amount at all, so nothing can be done with it. */
    @Test fun anUnclearAmountIsNoAmount() = typing { field ->
        for ((text, meant) in listOf("12" to 12.euros, "12,5" to Cents(1250), "1.234,56" to Cents(123_456), "12,3456" to null, "0,500" to null, "abc" to null, "-5" to null, "" to Cents.Zero)) {
            field.performTextReplacement(text)
            waitForIdle()
            assertEquals(meant, amount, text)
            onAllNodesWithText("Write it like 1234.56").assertCountEquals(if (meant == null) 1 else 0)
        }
    }

    /** The text is not rewritten under the fingers of the person, but it follows a slider. */
    @Test fun theTextFollowsOnlyWhatChangedOutside() = typing { field ->
        field.performTextReplacement("5,50")
        field.assertTextEquals("5,50")
        amount = Cents(123_450)
        waitForIdle()
        field.assertTextEquals("1,234.50")
    }

    @Test fun aBalanceCanBeNegative() = typing(canBeOverdrawn = true) { field ->
        field.performTextReplacement("80")
        onNodeWithContentDescription("Switch between plus and minus").performClick()
        waitForIdle()
        assertEquals(-(80.euros), amount)
        field.performTextReplacement("−")
        waitForIdle()
        assertNull(amount)
        onAllNodesWithText("Write it like 1234.56").assertCountEquals(0)
    }
}
