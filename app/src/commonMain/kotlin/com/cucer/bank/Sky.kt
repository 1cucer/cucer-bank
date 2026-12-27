package com.cucer.bank

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Outlook
import kotlin.math.roundToInt

/** How many of the simulated futures are drawn. The numbers always use all of them. */
private const val SHOWN = 200
private const val LEFT = 0.05f
private const val RIGHT = 0.98f
private const val HORIZON = 0.8f

/**
 * The futures of the account. Red sky is money, the dark ground is debt, the horizon is zero.
 *
 * A payment shifts everything after its day straight down. So each future is turned into a path once,
 * and is then drawn in two halves: as it is before the day, and moved down after it. Dragging the sun
 * or the amount never rebuilds a path.
 */
@Composable
fun Sky(state: BankState, animate: Boolean, modifier: Modifier = Modifier) {
    val type = LocalType.current
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val outlook = state.outlook
    val top = remember { (0..outlook.days).maxOf { outlook.band(it).high } }

    val shift = remember { Animatable(state.amount.value.toFloat()) }
    val sun = remember { Animatable(state.day.toFloat()) }
    val dawn = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) { dawn.animateTo(1f, tween(1400, easing = FastOutSlowInEasing)) }
    // Once a payment is made it is part of the futures, so the trial shift must go away in the same frame.
    LaunchedEffect(state.bank) { shift.snapTo(state.amount.value.toFloat()) }
    LaunchedEffect(state.amount) { shift.animateTo(state.amount.value.toFloat(), spring(stiffness = 500f)) }
    LaunchedEffect(state.day) { sun.animateTo(state.day.toFloat(), spring(stiffness = 900f)) }

    val drag by rememberUpdatedState { x: Float, width: Float ->
        state.tryDay(((x / width - LEFT) / (RIGHT - LEFT) * outlook.days).roundToInt())
    }
    Canvas(
        modifier
            .clipToBounds()
            .semantics { contentDescription = "Simulated futures of the Everyday balance. The horizon is zero." }
            .pointerInput(Unit) { detectTapGestures { drag(it.x, size.width.toFloat()) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ -> change.consume(); drag(change.position.x, size.width.toFloat()) }
            }
            .drawWithCache {
                val scale = Scale(size, outlook.days, maxOf(top, (0..outlook.days).maxOf { outlook.band(it).high }))
                val futures = List(minOf(SHOWN, outlook.count)) { future -> scale.path { outlook.balance(future, it) } }
                val middle = scale.path { outlook.band(it).middle }
                val hair = Stroke(Stroke.HairlineWidth)
                val bold = Stroke(2.5.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round)
                onDrawBehind {
                    val day = sun.value.roundToInt().coerceIn(0, outlook.lastDay)
                    val amount = Cents(shift.value.toLong())
                    val dayX = scale.x(day)
                    val fall = shift.value * scale.perCent
                    drawRect(Palette.Red)
                    drawRect(Palette.Ground, Offset(0f, scale.zero), Size(size.width, size.height - scale.zero))

                    val (doomed, safe) = futures.withIndex().partition { outlook.sinks(it.index, amount, day) }
                    // One clip per half, not per line: the graphics card can then draw the lines in one batch.
                    fun lines(from: Float, to: Float, fall: Float) {
                        if (to <= from) return
                        clipRect(from, 0f, to, scale.zero) {
                            translate(top = fall) {
                                for ((_, path) in safe) drawPath(path, Palette.Hope, style = hair)
                                for ((_, path) in doomed) drawPath(path, Palette.Doomed, style = hair)
                            }
                        }
                        clipRect(from, scale.zero, to, size.height) {
                            translate(top = fall) { for ((_, path) in doomed) drawPath(path, Palette.Sunk, style = hair) }
                        }
                        clipRect(from, 0f, to, size.height) {
                            translate(top = fall) { drawPath(middle, Color.White, style = bold) }
                        }
                    }
                    val edge = size.width * dawn.value
                    // On the first day there is nothing before the payment to draw.
                    lines(0f, if (day > 0) minOf(dayX, edge) else 0f, 0f)
                    lines(if (day > 0) dayX else 0f, edge, fall)
                    if (day > 0 && dayX < edge) {
                        val before = scale.y(outlook.band(day).middle)
                        drawLine(Color.White, Offset(dayX, before), Offset(dayX, before + fall), bold.width)
                    }
                    drawRect(
                        Brush.verticalGradient(listOf(Color.Transparent, Palette.Ground), size.height - 36.dp.toPx(), size.height),
                        Offset(0f, size.height - 36.dp.toPx()),
                    )
                    months(outlook, scale, measurer, type)
                    val y = scale.y(outlook.band(day).middle) + fall
                    val rise = (1 - dawn.value) * (size.height - y)
                    sun(Offset(scale.x(sun.value), minOf(y, size.height - 26.dp.toPx()) + rise))
                }
            },
    ) {}
}

private class Scale(size: Size, days: Int, top: Cents) {
    val zero = size.height * HORIZON
    val perCent = size.height * 0.74f / top.value
    private val left = size.width * LEFT
    private val perDay = size.width * (RIGHT - LEFT) / days
    private val days = days

    fun x(day: Int) = x(day.toFloat())
    fun x(day: Float) = left + day * perDay
    fun y(balance: Cents) = zero - balance.value * perCent
    fun path(balance: (Int) -> Cents) = Path().apply {
        moveTo(x(0), y(balance(0)))
        for (day in 1..days) lineTo(x(day), y(balance(day)))
    }
}

private fun DrawScope.months(outlook: Outlook, scale: Scale, measurer: TextMeasurer, type: Type) {
    val style = type.body(14.sp)
    val y = scale.zero + 5.dp.toPx()
    val zero = measurer.measure("Zero", style)
    drawText(zero, topLeft = Offset(scale.x(0), y))
    var free = scale.x(0) + zero.size.width + 10.dp.toPx()
    for (day in 1..outlook.days) {
        val date = outlook.date(day)
        if (date.day != 1) continue
        val label = measurer.measure(date.spoken().substringAfter(' ').take(3), style)
        val x = scale.x(day)
        if (x < free || x + label.size.width + 12.dp.toPx() > size.width) continue
        drawLine(Palette.Cream, Offset(x, scale.zero), Offset(x, scale.zero + 8.dp.toPx()), 1.dp.toPx())
        drawText(label, topLeft = Offset(x + 5.dp.toPx(), y))
        free = x + label.size.width + 16.dp.toPx()
    }
}

private fun DrawScope.sun(centre: Offset) {
    drawCircle(Palette.Cream, (size.width * 0.03f).coerceIn(18.dp.toPx(), 28.dp.toPx()), centre)
    val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    for (side in listOf(-1, 1)) {
        val arrow = Path().apply {
            moveTo(centre.x + side * 6.dp.toPx(), centre.y - 5.dp.toPx())
            lineTo(centre.x + side * 10.dp.toPx(), centre.y)
            lineTo(centre.x + side * 6.dp.toPx(), centre.y + 5.dp.toPx())
        }
        drawPath(arrow, Palette.Red, style = stroke)
    }
}
