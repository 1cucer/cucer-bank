/*
 * The moving sky: that it moves, that it stands still for whoever asked for that, and that its scale follows the
 * money.
 */
package com.cucer.bank

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Spending
import com.cucer.bank.engine.euros
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

class LifeTest {
    private val today = LocalDate(2026, 12, 26)

    /** Draws the app for three seconds, two of them with a mouse over the sky, and returns two pictures a moment apart. */
    private fun film(drawing: Drawing): Pair<ByteArray, ByteArray> {
        val state = BankState(today).apply { tryAmount(1400.euros); tryDay(12) }
        val scene = ImageComposeScene(1180, 900, Density(1f)) { App(state, drawing, first = Tab.Simulate) }
        try {
            fun until(from: Int, to: Int) = (from..to).map { Thread.sleep(2); scene.render(it * 16_666_667L) }.last().encodeToData()!!.bytes
            until(0, 100)
            scene.sendPointerEvent(PointerEventType.Move, Offset(520f, 330f))
            val one = until(101, 170)
            File("build/screenshots/${if (drawing.calm) "calm" else "alive"}.png").apply { parentFile.mkdirs() }.writeBytes(one)
            return one to until(171, 180)
        } finally {
            scene.close()
        }
    }

    @Test fun theSkyMoves() = film(Drawing()).let { (one, two) -> assertFalse(one.contentEquals(two)) }

    /** Layers that are kept as pictures must show the same life. */
    @Test fun theSkyMovesInKeptPictures() = film(Drawing(keepsPictures = true)).let { (one, two) -> assertFalse(one.contentEquals(two)) }

    /** Whoever asked the device for less motion gets a sky that stands still. */
    @Test fun aCalmSkyStandsStill() = film(Drawing(calm = true)).let { (one, two) -> assertContentEquals(one, two) }

    /** A payment must not move the scale, but a mistyped balance must not leave the lines squeezed for good. */
    @Test fun theScaleHoldsStillButFollowsTheMoney() {
        val top = KeptTop()
        assertEquals(6000.euros, top.follow(6000.euros))
        assertEquals(6000.euros, top.follow(4500.euros))
        assertEquals(100_000.euros, top.follow(100_000.euros))
        assertEquals(1200.euros, top.follow(1200.euros))
        assertEquals(500.euros, top.follow(Cents.Zero), "cents never look like mountains")
    }

    /** Writing the whole history at every step of a slider would hold it up. Once the slider rests, all is kept. */
    @Test fun aSliderIsWrittenDownOnceItRests() {
        val vault = Vault.InMemory()
        val state = BankState(today, vault)
        repeat(20) { state.setSpending(Spending(it.euros)) }
        assertTrue(state.unsaved)
        state.keep()
        assertFalse(state.unsaved)
        assertEquals(19.euros, BankState(today, vault).holding.spending.daily)
    }
}
