package com.cucer.bank

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import java.io.File
import java.net.URI
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/** The six tests that every product of the house owes the others, and what is special about this one. */
@OptIn(ExperimentalTestApi::class)
class FamilyTest {
    private val family = Family.fromText(File("src/commonMain/composeResources/files/family.json").readText())
    private val opened = mutableListOf<String>()
    private val makers = Doors(development = true)

    @AfterTest fun nobodyIsArriving() = Arrival.done()

    /** Opens The House. [missing] are addresses that no app or page answers to. */
    private fun use(doors: Doors = Doors(), calm: Boolean = true, missing: String? = null, steps: ComposeUiTest.() -> Unit) = runComposeUiTest {
        val links = object : UriHandler {
            override fun openUri(uri: String) { require(missing == null || missing !in uri); opened += uri }
        }
        setContent {
            CompositionLocalProvider(LocalUriHandler provides links) {
                App(BankState(LocalDate(2026, 12, 26)), Drawing(calm), first = Tab.More, doors = doors)
            }
        }
        waitUntil { onAllNodes(hasText("CUCER on GitHub")).fetchSemanticsNodes().isNotEmpty() }
        steps()
    }

    /** 1. Every node with an address is a link, every node without one is not. */
    @Test fun aNodeIsALinkExactlyWhenItLeadsSomewhere() = use {
        onNodeWithText("CUCER on GitHub").performScrollTo().assertHasClickAction().assertHeightIsAtLeast(44.dp)
        onNodeWithText("You are here.").assertHasNoClickAction()
        onAllNodes(hasText("The House of Cucer") and hasClickAction()).fetchSemanticsNodes().let { assertTrue(it.isEmpty(), "it runs only on the makers' computer") }
    }

    /** 2. What people get shows no address that works only on the computer of the makers. */
    @Test fun theFinishedAppShowsNoLocalAddress() {
        val links = family.nodes(Doors()).flatMap { listOfNotNull(it.app, it.web) }
        assertEquals(listOf("https://github.com/thecucer?from=bank"), links)
        val house = family.nodes(makers).single { it.name == "The House of Cucer" }
        assertEquals("cucerhouse://open?from=bank" to "http://127.0.0.1:3000?from=bank", house.app to house.web)
    }

    /** 3. A name that is not in the family changes nothing on the screen. */
    @Test fun anUnknownNameChangesNothing() {
        for (name in listOf("somebody", "", "HOUSE", "bank", "https://example.com")) assertNull(family.known(name), name)
        assertNull(family.known(null))
        assertEquals("house", family.known("house"))
        val thread = RedThread()
        Arrival.from("somebody")
        thread.sun = Offset(50f, 50f)
        runComposeUiTest {
            setContent { Arrive(thread, calm = false) }
            waitUntil { Arrival.from == null }
            assertFalse(thread.hasArrived)
        }
    }

    /** 4. An arrival is used up once it was shown. The web page also takes it out of its address, see launch/check/family.test.mjs. */
    @Test fun anArrivalHappensOnce() {
        val thread = RedThread().apply { sun = Offset(50f, 50f) }
        Arrival.at("cucerbank://open?from=house")
        runComposeUiTest {
            setContent { Arrive(thread, calm = false) }
            waitUntil(timeoutMillis = 5000) { Arrival.from == null }
            assertTrue(thread.hasArrived)
            assertFalse(thread.isComing)
        }
    }

    /** 5. Whoever wants less motion is taken there at once, and sees nothing travel on arrival. */
    @Test fun lessMotionMeansNoTravelling() {
        use {
            onNodeWithText("CUCER on GitHub").performScrollTo()
            mainClock.autoAdvance = false
            onNodeWithText("CUCER on GitHub").performClick()
            assertEquals(listOf("https://github.com/thecucer?from=bank"), opened)
        }
        val thread = RedThread().apply { sun = Offset(50f, 50f) }
        Arrival.from("house")
        runComposeUiTest {
            setContent { Arrive(thread, calm = true) }
            waitUntil { Arrival.from == null }
            assertFalse(thread.hasArrived)
        }
    }

    /** 6. A link says where somebody came from and nothing else. */
    @Test fun aLinkCarriesOneWord() {
        for (address in family.nodes(makers).flatMap { listOfNotNull(it.app, it.web) }) assertEquals("from=bank", URI(address).query, address)
    }

    /** With motion the spark leaves first, but never for longer than the family agreed on. */
    @Test fun theSparkLeavesBeforeTheLinkOpens() = use(calm = false) {
        onNodeWithText("CUCER on GitHub").performScrollTo()
        mainClock.autoAdvance = false
        onNodeWithText("CUCER on GitHub").performClick()
        mainClock.advanceTimeBy(200)
        assertTrue(opened.isEmpty())
        mainClock.advanceTimeBy(320)
        assertEquals(1, opened.size)
    }

    /** An app that is not installed is replaced by its page, also where only the attempt shows it. */
    @Test fun aMissingAppIsReplacedByItsPage() {
        use(makers, missing = "cucerhouse") {
            onNode(hasText("The House of Cucer") and hasClickAction()).performScrollTo().performClick()
            waitForIdle()
            assertEquals(listOf("http://127.0.0.1:3000?from=bank"), opened)
        }
        val asked = family.nodes(Doors(development = true) { false }).single { it.name == "The House of Cucer" }
        assertNull(asked.app)
        assertNotNull(asked.web)
    }

    /** Any app and any page can call the address of this one, so only the exact form counts. */
    @Test fun onlyTheAgreedAddressIsRead() {
        assertEquals("house", Family.fromIn("cucerbank://open?from=house"))
        assertEquals("house", Family.fromIn("cucerbank://open/?from=house"))
        val others = listOf(
            "cucerbank://pay?from=house", "cucerbank://open?from=house&amount=500", "cucerbank://open?amount=500&from=house", "cucerbank://open",
            "cucerbank://open?from=", "cucerbank://open?from=<b>", "https://open?from=house", "cucerbank://open?from=house#pay", "cucerbank://open?from=" + "a".repeat(41),
        )
        for (address in others) assertNull(Family.fromIn(address), address)
        Arrival.at(null)
        assertNull(Arrival.from)
    }

    /** The lines of the family file are shown in the language of the person as well. */
    @Test fun everyLineOfTheFamilyIsTranslated() = assertEquals(emptyList(), family.products.map { it.line }.filter { it !in TRANSLATIONS })
}
