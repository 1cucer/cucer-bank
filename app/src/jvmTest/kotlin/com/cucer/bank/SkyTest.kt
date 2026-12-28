package com.cucer.bank

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.euros
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The places on the sky. Whoever looks at it reads a balance from the height of a line. */
class SkyTest {
    private val size = Size(1000f, 500f)
    private fun scale(top: Int, bottom: Int) = Scale(size, 50f, 150, top.euros, if (bottom < 0) -((-bottom).euros) else bottom.euros)

    /** Money is above the horizon, debt is below it, and equal amounts have equal heights. */
    @Test fun theHorizonIsZero() {
        val scale = scale(3000, -1000)
        assertEquals(scale.zero, scale.y(Cents.Zero))
        assertEquals(scale.zero - scale.y(500.euros), scale.y(-(500.euros)) - scale.zero, 0.01f)
        assertTrue(scale.y(2000.euros) < scale.y(1000.euros))
    }

    /** Whatever the amounts are, both ends of the likely futures stay in the picture, with some sky and some ground. */
    @Test fun nothingLikelyIsCutOff() {
        for (top in listOf(1, 100, 5_000, 9_000_000)) for (bottom in listOf(100, 0, -1, -4_000, -9_000_000)) {
            val scale = scale(top, bottom)
            assertTrue(scale.y(top.euros) >= 0f, "$top $bottom")
            if (bottom < 0) assertTrue(scale.y(-((-bottom).euros)) <= size.height, "$top $bottom")
            assertTrue(scale.zero in 149f..401f, "$top $bottom: ${scale.zero}")
        }
    }

    @Test fun theDaysFillTheWidth() {
        val scale = scale(1000, 0)
        assertEquals(50f, scale.x(0), 0.01f)
        assertEquals(950f, scale.x(150), 0.01f)
        assertEquals(scale.x(75), (scale.x(0) + scale.x(150)) / 2, 0.01f)
    }

    /** The sun is the handle of the picture, so it can always be grasped. */
    @Test fun theSunStaysInReach() {
        val scale = scale(1000, 0)
        val density = Density(2f)
        assertEquals(listOf(56f, 250f, 444f), listOf(-900f, 250f, 9000f).map { scale.keepSun(density, it) })
    }
}
