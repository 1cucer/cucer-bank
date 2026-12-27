package com.cucer.bank

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.test.Test
import kotlin.test.assertTrue

/** Every pair of text and background in the app, checked against the 4.5:1 of WCAG AA for small text. */
class PaletteTest {
    /** The contrast of two colours as WCAG defines it, from 1 (the same) to 21 (black on white). */
    private fun contrast(a: Color, b: Color): Double {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05) / (dark + 0.05)
    }

    /** Fails when somebody changes a colour and makes text hard to read. */
    @Test fun textCanBeRead() {
        val pairs = listOf(
            Palette.Cream to Palette.Red, Palette.Cream to Palette.RedPressed, Palette.Cream to Palette.Ground,
            Palette.Cream to Palette.Door, Palette.Cream to Palette.DoorPressed,
            Palette.Muted to Palette.Ground, Palette.Muted to Palette.Door,
        )
        for ((text, behind) in pairs) assertTrue(contrast(text, behind) >= 4.5, "$text on $behind: ${contrast(text, behind)}")
    }
}
