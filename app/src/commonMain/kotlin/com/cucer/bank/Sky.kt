/*
 * The picture at the top of the app: the simulated futures of one account, drawn as lines over a horizon that
 * stands for zero.
 */
package com.cucer.bank

import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.unit.Density
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy as StoredStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Outlook
import com.cucer.bank.engine.euros
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * How many of the simulated futures are drawn. More lines would only merge into one surface. The figures always
 * use all of them.
 */
internal const val SHOWN = 200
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

/** Room above the picture in the stored drawings, as a share of the height, for lines that a payment pulls into view. */
private const val ABOVE = 0.25f

/** The width of the middle line, and of the drop on the day of a payment. */
private val Bold = 2.5.dp

/**
 * The futures of the account. Red sky is money, the dark ground is debt, and the horizon is zero.
 *
 * While [trying], they show the payment from the Simulate tab. Otherwise they show the plan as it stands,
 * because beside a warning or a goal, a payment tried on another tab would tell a different story. [alive] says
 * whether the picture is in sight, so that nothing moves where nobody looks.
 *
 * The picture has three layers, one above the other: the futures, the moving lights of [Life], and the words with
 * the sun. The lights change all the time and the futures only now and then. Kept apart, a moving light does not
 * make the device draw two hundred futures again.
 */
@Composable
fun Sky(state: BankState, trying: Boolean, alive: () -> Boolean, modifier: Modifier = Modifier, thread: RedThread = remember { RedThread() }) {
    val type = LocalType.current
    val drawing = LocalDrawing.current
    val calm = drawing.calm
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val outlook = if (trying) state.outlook else state.outlookNow
    val amount = if (trying) state.firstPart else Cents.Zero
    val day = if (trying) state.day else 0
    // Kept while the account stays the same, so that a payment visibly lowers the lines and not the scale.
    val kept = remember(state.selected, state.showsOwn) { KeptTop() }
    val top = maxOf(kept.follow(state.outlookNow.peak()), outlook.peak())

    // What is on the screen right now, which runs a little behind the real figures so that changes are seen as
    // movement.
    val shift = remember { Animatable(amount.value.toFloat()) }
    val sun = remember { Animatable(day.toFloat()) }
    val dawn = remember { Animatable(if (calm) 1f else 0f) }
    // The futures unfold when the app opens, and once more when the spark of another product lands on the sun.
    LaunchedEffect(thread.isComing) { if (thread.isComing) dawn.snapTo(0f) else dawn.animateTo(1f, tween(1400, easing = FastOutSlowInEasing)) }
    // Once a payment is made it is part of the futures, so the trial shift must go away in the same frame.
    LaunchedEffect(state.bank, trying) { shift.snapTo(amount.value.toFloat()) }
    LaunchedEffect(amount) { if (calm) shift.snapTo(amount.value.toFloat()) else shift.animateTo(amount.value.toFloat(), spring(stiffness = 500f)) }
    LaunchedEffect(day) { if (calm) sun.snapTo(day.toFloat()) else sun.animateTo(day.toFloat(), spring(stiffness = 900f)) }

    val life = remember { Life() }
    if (!calm) life.Run(alive)
    // A changed bank sends a wave out from the sun: something real has happened.
    LaunchedEffect(state.bank) { life.wave() }

    val gutter = with(LocalDensity.current) { Gutter.toPx() }
    fun scaleOf(size: Size) = Scale(size, gutter, outlook.days, top = top, bottom = (0..outlook.days).minOf { outlook.band(it).low })
    fun sunHeight(scale: Scale) = scale.y(outlook.band(sun.value.roundToInt().coerceIn(0, outlook.lastDay)).middle) + shift.value * scale.perCent
    val density = LocalDensity.current
    // Turns the place of the finger into a day. Outside the Simulate tab there is no payment to move.
    val drag by rememberUpdatedState { x: Float, width: Float ->
        if (!trying) return@rememberUpdatedState
        val left = width * LEFT
        state.tryDay(((x - left) / (width - gutter - left) * outlook.days).roundToInt())
    }
    Box(
        modifier
            .clipToBounds()
            .semantics { contentDescription = say("Simulated futures of the {0} balance. The horizon is zero.", state.selected.name) }
            .onGloballyPositioned {
                val scale = scaleOf(it.size.toSize())
                val corner = it.positionInRoot()
                thread.sun = corner + Offset(scale.x(sun.value), scale.keepSun(density, sunHeight(scale)))
                thread.red = Rect(0f, 0f, corner.x + it.size.width, corner.y + scale.zero)
            }
            .pointerInput(Unit) { life.follow(this) }
            .pointerInput(Unit) { detectTapGestures { drag(it.x, size.width.toFloat()) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ -> change.consume(); drag(change.position.x, size.width.toFloat()) }
            },
    ) {
        val still = rememberStill { Shown(outlook, top, shift.value, sun.value, dawn.value) }
        Spacer(
            Modifier.fillMaxSize().ownLayer(drawing).then(if (calm || drawing.keepsPictures) Modifier else Modifier.restingAs(still)).drawWithCache {
                val futures = Futures(this, outlook, scaleOf(size), drawing)
                onDrawBehind {
                    val scale = futures.scale
                    val at = sun.value.roundToInt().coerceIn(0, outlook.lastDay)
                    drawRect(Palette.Red)
                    drawRect(Palette.Ground, Offset(0f, scale.zero), Size(size.width, size.height - scale.zero))
                    with(futures) { draw(Cents(shift.value.toLong()), at, fall = shift.value * scale.perCent, edge = size.width * dawn.value) }
                    drawRect(
                        Brush.verticalGradient(listOf(Color.Transparent, Palette.Ground), size.height - 36.dp.toPx(), size.height),
                        Offset(0f, size.height - 36.dp.toPx()),
                    )
                }
            },
        )
        if (!calm) {
            Spacer(
                Modifier.fillMaxSize().ownLayer(drawing).drawWithCache {
                    val scale = scaleOf(size)
                    onDrawBehind {
                        if (dawn.value == 1f) with(life) { draw(outlook, scale, sun.value, fall = shift.value * scale.perCent) }
                    }
                },
            )
        }
        Spacer(
            Modifier.fillMaxSize().ownLayer(drawing).drawWithCache {
                val scale = scaleOf(size)
                onDrawBehind {
                    amounts(scale, measurer, type)
                    months(outlook, scale, measurer, type)
                    val y = sunHeight(scale)
                    val rise = if (thread.hasArrived) 0f else (1 - dawn.value) * (size.height - y)
                    val grown = if (thread.hasArrived) (dawn.value * 5).coerceAtMost(1f) else 1f
                    sun(Offset(scale.x(sun.value), scale.keepSun(this, y) + rise), trying && grown == 1f, grown)
                }
            },
        )
    }
}

/** Everything that decides how the futures look. As long as it is the same, so is the picture. */
private data class Shown(val outlook: Outlook, val top: Cents, val shift: Float, val sun: Float, val dawn: Float)

/** The futures as one flat picture, for as long as nothing about them changes. See [rememberStill]. */
private class Still(val layer: GraphicsLayer, val shown: () -> Shown) {
    /** The room for the picture. When it changes, as with the window, a new picture is needed. */
    var size by mutableStateOf(IntSize.Zero)
    /** The picture, and what it shows. */
    var picture by mutableStateOf<Pair<Shown, ImageBitmap>?>(null)
}

/**
 * Takes a picture of the futures once they have stood still for a moment.
 *
 * Where a layer is not kept as a picture, every moving light would make the device draw all the futures again,
 * thirty times a second. Copying one picture instead costs almost nothing.
 */
@Composable
private fun rememberStill(shown: () -> Shown): Still {
    val layer = rememberGraphicsLayer()
    val now by rememberUpdatedState(shown)
    val still = remember { Still(layer) { now() } }
    LaunchedEffect(still) {
        snapshotFlow { still.shown() to still.size }.collectLatest { (shown, _) ->
            delay(STILL_AFTER_MILLIS)
            if (still.layer.size.width > 0 && still.layer.size.height > 0) still.picture = shown to still.layer.toImageBitmap()
        }
    }
    return still
}

/** How long the futures must stand still before a picture of them is taken. */
private const val STILL_AFTER_MILLIS = 600L

/** Shows the picture of [still] while it is true, and what is drawn below this modifier otherwise. */
private fun Modifier.restingAs(still: Still) = onSizeChanged { still.size = it }.drawWithContent {
    val picture = still.picture
    if (picture != null && picture.first == still.shown() && picture.second.width == size.width.roundToInt() && picture.second.height == size.height.roundToInt()) {
        drawImage(picture.second)
    } else {
        still.layer.record { this@drawWithContent.drawContent() }
        drawLayer(still.layer)
    }
}

/** The highest amount that 9 of 10 futures reach on any day. */
private fun Outlook.peak(): Cents = (0..days).maxOf { band(it).high }

/**
 * The top of the scale, which holds still while the futures change a little.
 *
 * It grows at once when the futures need more room. It shrinks only when they need less than half, as after a
 * mistyped balance was put right; otherwise the lines would stay squeezed against the horizon.
 */
internal class KeptTop {
    private var top = Cents.Zero

    /** The top to use now that the futures reach up to [peak]. */
    fun follow(peak: Cents): Cents {
        val needed = maxOf(SmallestTop, peak)
        if (needed > top || needed.value < top.value / 2) top = needed
        return top
    }
}

/**
 * The futures as drawings that are made once and then used again.
 *
 * A payment moves everything after its day straight down. So the picture is shown in two halves: as it is before
 * the day, and moved down after it. All futures are drawn in one colour, once. Those that sink are drawn again on
 * top of them, dark along their whole length, so that the colour says how a future ends and not only where it is.
 * Dragging the sun therefore draws only the few lines whose fate has changed.
 */
private class Futures(cache: CacheDrawScope, private val outlook: Outlook, val scale: Scale, drawing: Drawing) {
    private val paths = List(minOf(SHOWN, outlook.count)) { future -> scale.path { outlook.balance(future, it) } }
    private val middle = scale.path { outlook.band(it).middle }
    private val above = cache.size.height * ABOVE
    private val room = IntSize(ceil(cache.size.width).toInt(), ceil(cache.size.height + above).toInt())
    private val all = cache.obtainGraphicsLayer()
    /** The sinking futures while they are above the horizon, and the part of them that is below it. */
    private val doomed = cache.obtainGraphicsLayer()
    private val sunk = cache.obtainGraphicsLayer()
    /** Which futures the last two drawings show. */
    private var drawn: List<Int>? = null
    private val hair = Stroke(Stroke.HairlineWidth)

    init {
        for (layer in listOf(all, doomed, sunk)) if (drawing.keepsPictures) layer.compositingStrategy = StoredStrategy.Offscreen
        with(cache) { all.record(size = room) { lines(paths.indices.toList(), Palette.Hope) } }
    }

    private fun DrawScope.lines(which: List<Int>, colour: Color) =
        translate(top = above) { for (future in which) drawPath(paths[future], colour, style = hair) }

    /** Draws everything left of [edge], with [amount] paid on [day], which moves the futures down by [fall]. */
    fun DrawScope.draw(amount: Cents, day: Int, fall: Float, edge: Float) {
        val sinking = paths.indices.filter { outlook.sinks(it, amount, day) }
        if (sinking != drawn) {
            doomed.record(size = room) { lines(sinking, Palette.Doomed) }
            sunk.record(size = room) { lines(sinking, Palette.Sunk) }
            drawn = sinking
        }
        val bold = Stroke(Bold.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round)
        fun half(from: Float, to: Float, fall: Float) {
            if (to <= from) return
            clipRect(from, 0f, to, scale.zero) { translate(top = fall - above) { drawLayer(all); drawLayer(doomed) } }
            clipRect(from, scale.zero, to, size.height) { translate(top = fall - above) { drawLayer(sunk) } }
            clipRect(from, 0f, to, size.height) { translate(top = fall) { drawPath(middle, Color.White, style = bold) } }
        }
        val dayX = scale.x(day)
        // On the first day there is nothing before the payment to draw.
        half(0f, if (day > 0) minOf(dayX, edge) else 0f, 0f)
        half(if (day > 0) dayX else 0f, edge, fall)
        if (day > 0 && dayX < edge) {
            val before = scale.y(outlook.band(day).middle)
            drawLine(Color.White, Offset(dayX, before), Offset(dayX, before + fall), bold.width)
        }
    }
}

/** Gives a part of the picture a layer of its own, so that a change beside it does not draw it again. */
private fun Modifier.ownLayer(drawing: Drawing) = graphicsLayer { if (drawing.keepsPictures) compositingStrategy = CompositingStrategy.Offscreen }

/**
 * Turns days and money into places on the canvas. The horizon rises when the likely futures go deep below
 * zero, so that debt gets room on the screen and is not cut off at the edge.
 */
internal class Scale(private val size: Size, gutter: Float, days: Int, val top: Cents, bottom: Cents) {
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
    /** The height at which the sun stands: at [y], but never cut off by an edge of the picture. */
    fun keepSun(density: Density, y: Float) = with(density) { y.coerceIn(28.dp.toPx(), size.height - 28.dp.toPx()) }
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

/** The size of the sun, which follows the width of the picture within limits. */
internal fun DrawScope.sunRadius() = (size.width * 0.03f).coerceIn(18.dp.toPx(), 28.dp.toPx())

/** The sun stands on the day of the payment. Its arrows appear only where it can be [dragged]. [grown] is its share of the full size. */
private fun DrawScope.sun(centre: Offset, dragged: Boolean, grown: Float) {
    drawCircle(Palette.Cream, sunRadius() * grown, centre)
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
