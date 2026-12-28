/*
 * The look of the app: its colours and its two typefaces.
 */
package com.cucer.bank

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.cucer.bank.engine.Cents
import com.cucer.bank.resources.Res
import com.cucer.bank.resources.instrument_regular
import com.cucer.bank.resources.instrument_semibold
import com.cucer.bank.resources.italiana
import org.jetbrains.compose.resources.Font

/**
 * The colours of the app; only the middle line of the sky is plain white. The names say what a colour is for,
 * so that a change here reaches every screen. A test checks the contrast of text against its background.
 */
object Palette {
    // As bright as it can be while cream text on it keeps the 4.5:1 contrast that small text needs.
    val Red = Color(0xFFDB1217)
    /** The red of a button while it is pressed, and of the buttons that lie on the sky. */
    val RedPressed = Color(0xFFB80E12)
    /** The dark ground: debt in the sky, and the background of everything below it. */
    val Ground = Color(0xFF1A0B09)
    /** Buttons, fields and account doors on the ground. */
    val Door = Color(0xFF2B1511)
    /** The same while it is pressed. */
    val DoorPressed = Color(0xFF40211B)
    /** Thin lines between the rows of a list. */
    val Rule = Color(0xFF3C221C)
    /** The empty part of a slider or a bar, and the edge of a field. */
    val Track = Color(0xFF5A332B)
    /** All normal text, and the sun. */
    val Cream = Color(0xFFFFF1E8)
    /** The edge of a field whose content is not clear. */
    val Wrong = Color(0xFFFF8A7A)
    /** Text that matters less, such as notes and labels. */
    val Muted = Color(0xFFD9B9AE)
    // The futures: one that stays above zero, one that does not, and the part of it that is under the ground.
    val Hope = Color(0x73FFF1E8)
    /** A future that goes below zero, while it is still above it. */
    val Doomed = Color(0xC7280303)
    /** A future below zero, bright red against the dark ground. */
    val Sunk = Color(0xE6E71419)
}

/**
 * The two typefaces and the sizes made from them. [display] is for headings and large figures, [text] for
 * everything that is read.
 */
@Immutable
class Type(val display: FontFamily, val text: FontFamily) {
    /** A large figure, or a name without special letters. */
    fun title(size: TextUnit) = TextStyle(Palette.Cream, size, fontFamily = display, lineHeight = size * 1.05)

    /** Words in large. Italiana has no ă, ș or ț, so Romanian headings use the text font, a little smaller. */
    fun heading(size: TextUnit) = if (Speech.language == Language.Romanian) title(size * 0.86).copy(fontFamily = text) else title(size)

    /** Ordinary text, 16 sp and cream unless something else is asked for. */
    fun body(size: TextUnit = 16.sp, color: Color = Palette.Cream, weight: FontWeight = FontWeight.Normal) =
        TextStyle(color, size, weight, fontFamily = text, lineHeight = size * 1.4)

    /** Italiana has no euro or minus sign, so those two come from the text font, a little smaller. */
    fun money(amount: Cents, decimals: Boolean = false) = buildAnnotatedString {
        val (signs, digits) = amount.format(decimals).let { it.substringBefore('€') + '€' to it.substringAfter('€') }
        withStyle(SpanStyle(fontFamily = text, fontSize = 0.8.em)) { append(signs) }
        append(digits)
    }
}

/** Hands the typefaces to every part of the screen without passing them along by hand. */
val LocalType = staticCompositionLocalOf<Type> { error("No type") }

/** Loads both typefaces from the app's own files. Nothing is fetched from the internet. */
@Composable
fun loadType() = Type(
    display = FontFamily(Font(Res.font.italiana)),
    text = FontFamily(
        Font(Res.font.instrument_regular, FontWeight.Normal),
        Font(Res.font.instrument_semibold, FontWeight.SemiBold),
    ),
)
