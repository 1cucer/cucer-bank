/*
 * The picture at the top of the app: the simulated futures of one account, drawn as lines over a horizon that
 * stands for zero.
 */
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
import androidx.compose.ui.geometry.CornerRadius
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Outlook
import com.cucer.bank.engine.euros
import kotlin.math.roundToInt

/**
 * How many of the simulated futures are drawn. More lines would only merge into one surface. The figures always
 * use all of them.
 */
private const val SHOWN = 200
/** Where today lies, as a share of the width. It leaves room for the sun. */
private const val LEFT = 0.05f

/** Room kept free on the right for the amounts, so that they never cover a line. */
private val Gutter = 62.dp

/** Where the horizon lies, as a share of the height, when hardly any future goes below zero. */
private const val LOWEST_HORIZON = 0.8f
/** Where the horizon lies at most, when the futures go far below zero. */
private const val HIGHEST_HORIZON = 0.3f

/** The scale never shows less than this, so that an empty account does not turn cents into mountains. */
private val SmallestTop = 500.euros

/**
 * The futures of the account. Red sky is money, the dark ground is debt, and the horizon is zero.
 *
 * While [trying], they show the payment from the Simulate tab. Otherwise they show the plan as it stands,
 * because beside a warning or a goal, a payment tried on another tab would tell a different story. [animate]
 * turns the opening animation on.
 *
 * A payment moves everything after its day straight down. So each future is turned into a path once, and is
 * then drawn in two halves: as it is before the day, and moved down after it. Dragging the sun or changing the
 * amount of a single payment never rebuilds a path.
 */
@Composable
fun Sky(state: BankState, trying: Boolean, animate: Boolean, modifier: Modifier = Modifier) {
    val type = LocalType.current
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val outlook = if (trying) state.outlook else state.outlookNow
    val amount = if (trying) state.firstPart else Cents.Zero
    val day = if (trying) state.day else 0
    // Kept while the account stays the same, so that a payment visibly lowers the lines and not the scale.
    val top = remember(state.selected, state.showsOwn) { (0..outlook.days).maxOf { outlook.band(it).high } }

    // What is on the screen right now, which runs a little behind the real figures so that changes are seen as
    // movement.
    val shift = remember { Animatable(amount.value.toFloat()) }
    val sun = remember { Animatable(day.toFloat()) }
    val dawn = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) { dawn.animateTo(1f, tween(1400, easing = FastOutSlowInEasing)) }
    // Once a payment is made it is part of the futures, so the trial shift must go away in the same frame.
    LaunchedEffect(state.bank, trying) { shift.snapTo(amount.value.toFloat()) }
    LaunchedEffect(amount) { shift.animateTo(amount.value.toFloat(), spring(stiffness = 500f)) }
    LaunchedEffect(day) { sun.animateTo(day.toFloat(), spring(stiffness = 900f)) }

    val gutter = with(LocalDensity.current) { Gutter.toPx() }
    // Turns the place of the finger into a day. Outside the Simulate tab there is no payment to move.
    val drag by rememberUpdatedState { x: Float, width: Float ->
        if (!trying) return@rememberUpdatedState
        val left = width * LEFT
        state.tryDay(((x - left) / (width - gutter - left) * outlook.days).roundToInt())
    }
    Canvas(
        modifier
            .clipToBounds()
            .semantics { contentDescription = "Simulated futures of the ${state.selected.name} balance. The horizon is zero." }
            .pointerInput(Unit) { detectTapGestures { drag(it.x, size.width.toFloat()) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ -> change.consume(); drag(change.position.x, size.width.toFloat()) }
            }
            .drawWithCache {
                val scale = Scale(
                    size, gutter, outlook.days,
                    top = maxOf(SmallestTop, top, (0..outlook.days).maxOf { outlook.band(it).high }),
                    bottom = (0..outlook.days).minOf { outlook.band(it).low },
                )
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

                    // A future that sinks is drawn dark along its whole length, so that its colour says how it
                    // ends and not only where it is.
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
                    amounts(scale, measurer, type)
                    months(outlook, scale, measurer, type)
                    val y = scale.y(outlook.band(day).middle) + fall
                    val rise = (1 - dawn.value) * (size.height - y)
                    sun(Offset(scale.x(sun.value), y.coerceIn(28.dp.toPx(), size.height - 28.dp.toPx()) + rise), trying)
                }
            },
    ) {}
}

/**
 * Turns days and money into places on the canvas. The horizon rises when the likely futures go deep below
 * zero, so that debt gets room on the screen and is not cut off at the edge.
 */
private class Scale(size: Size, gutter: Float, days: Int, val top: Cents, bottom: Cents) {
    /** How far below zero the picture must reach. */
    private val depth = maxOf(-bottom.value, 0L).toFloat()
    /**
     * Where the horizon lies, as a share of the height. It keeps within limits, so that there is always some
     * sky and some ground.
     */
    private val share = (top.value / (top.value + depth)).coerceIn(HIGHEST_HORIZON, LOWEST_HORIZON)
    val zero = size.height * share
    /** Height in pixels for one cent, the same above and below the horizon. */
    val perCent = minOf(
        size.height * (share - 0.06f) / top.value,
        if (depth > 0) size.height * (0.96f - share) / depth else Float.MAX_VALUE,
    )
    private val left = size.width * LEFT
    /** Width in pixels for one day. */
    private val perDay = (size.width - gutter - left) / days
    private val days = days

    /** Where a day lies across the picture. */
    fun x(day: Int) = x(day.toFloat())
    fun x(day: Float) = left + day * perDay
    /** Where a balance lies in the picture. More money is higher up. */
    fun y(balance: Cents) = zero - balance.value * perCent
    /** One future as a line from today to the last day. */
    fun path(balance: (Int) -> Cents) = Path().apply {
        moveTo(x(0), y(balance(0)))
        for (day in 1..days) lineTo(x(day), y(balance(day)))
    }
}

/** A label with its background behind it, so that no line of the chart ever runs through the letters. */
private fun DrawScope.tag(text: TextLayoutResult, at: Offset, behind: Color) {
    val room = Offset(4.dp.toPx(), 1.dp.toPx())
    drawRoundRect(
        behind, at - room, Size(text.size.width + 2 * room.x, text.size.height + 2 * room.y), CornerRadius(4.dp.toPx()),
    )
    drawText(text, topLeft = at)
}

/** Round amounts along the right side, above zero and below it. The step is the first of 1, 2, 5, 10, 20... that leaves room. */
private fun DrawScope.amounts(scale: Scale, measurer: TextMeasurer, type: Type) {
    val style = type.body(13.sp)
    val room = 44.dp.toPx()
    val step = generateSequence(100L) { it * 10 }.flatMap { listOf(it, it * 2, it * 5) }.first { it * scale.perCent >= room }
    fun mark(amount: Long, behind: Color) {
        val y = scale.y(Cents(amount))
        val text = measurer.measure(Cents(amount).format(decimals = false), style)
        drawLine(Palette.Cream.copy(alpha = 0.28f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        tag(text, Offset(size.width - text.size.width - 8.dp.toPx(), y - text.size.height / 2), behind)
    }
    var amount = step
    while (scale.y(Cents(amount)) > 12.dp.toPx()) { mark(amount, Palette.Red); amount += step }
    amount = -step
    while (scale.y(Cents(amount)) < size.height - 24.dp.toPx()) { mark(amount, Palette.Ground); amount -= step }
}

/** The horizon's own names: "€0" where it starts, then the first letters of each month on its first day. */
private fun DrawScope.months(outlook: Outlook, scale: Scale, measurer: TextMeasurer, type: Type) {
    val style = type.body(14.sp)
    val y = scale.zero + 7.dp.toPx()
    val zero = measurer.measure("€0", style)
    tag(zero, Offset(scale.x(0), y), Palette.Ground)
    var free = scale.x(0) + zero.size.width + 10.dp.toPx()
    for (day in 1..outlook.days) {
        val date = outlook.date(day)
        if (date.day != 1) continue
        val label = measurer.measure(date.spoken().substringAfter(' ').take(3), style)
        val x = scale.x(day)
        if (x < free) continue
        drawLine(Palette.Cream, Offset(x, scale.zero), Offset(x, scale.zero + 8.dp.toPx()), 1.dp.toPx())
        tag(label, Offset(x + 5.dp.toPx(), y), Palette.Ground)
        free = x + label.size.width + 16.dp.toPx()
    }
}

/** The sun stands on the day of the payment. Its arrows appear only where it can be [dragged]. */
private fun DrawScope.sun(centre: Offset, dragged: Boolean) {
    drawCircle(Palette.Cream, (size.width * 0.03f).coerceIn(18.dp.toPx(), 28.dp.toPx()), centre)
    if (!dragged) return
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
