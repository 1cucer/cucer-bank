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

object Palette {
    // As bright as it can be while cream text on it keeps the 4.5:1 contrast that small text needs.
    val Red = Color(0xFFDB1217)
    val RedPressed = Color(0xFFB80E12)
    val Ground = Color(0xFF1A0B09)
    val Door = Color(0xFF2B1511)
    val DoorPressed = Color(0xFF40211B)
    val Rule = Color(0xFF3C221C)
    val Track = Color(0xFF5A332B)
    val Cream = Color(0xFFFFF1E8)
    val Wrong = Color(0xFFFF8A7A)
    val Muted = Color(0xFFD9B9AE)
    // The futures: one that stays above zero, one that does not, and the part of it that is under the ground.
    val Hope = Color(0x73FFF1E8)
    val Doomed = Color(0xC7280303)
    val Sunk = Color(0xE6E71419)
}

@Immutable
class Type(val display: FontFamily, val text: FontFamily) {
    fun title(size: TextUnit) = TextStyle(Palette.Cream, size, fontFamily = display, lineHeight = size * 1.05)
    fun body(size: TextUnit = 16.sp, color: Color = Palette.Cream, weight: FontWeight = FontWeight.Normal) =
        TextStyle(color, size, weight, fontFamily = text, lineHeight = size * 1.4)

    /** Italiana has no euro or minus sign, so those two come from the text font, a little smaller. */
    fun money(amount: Cents, decimals: Boolean = false) = buildAnnotatedString {
        val (signs, digits) = amount.format(decimals).let { it.substringBefore('€') + '€' to it.substringAfter('€') }
        withStyle(SpanStyle(fontFamily = text, fontSize = 0.8.em)) { append(signs) }
        append(digits)
    }
}

val LocalType = staticCompositionLocalOf<Type> { error("No type") }

@Composable
fun loadType() = Type(
    display = FontFamily(Font(Res.font.italiana)),
    text = FontFamily(
        Font(Res.font.instrument_regular, FontWeight.Normal),
        Font(Res.font.instrument_semibold, FontWeight.SemiBold),
    ),
)
