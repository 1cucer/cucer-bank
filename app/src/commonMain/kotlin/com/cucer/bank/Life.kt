/*
 * What moves in the sky: lights that travel along the futures, a sun that breathes, embers over the ground, and
 * the answer to a finger. None of it carries a figure, so the app says the same with all of it switched off.
 */
package com.cucer.bank

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cucer.bank.engine.Outlook
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay

/** Lights on their way through the futures. */
private const val LIGHTS = 64
/** Sparks that rise from the ground towards the horizon. */
private const val EMBERS = 36
/** The days a light travels in a second. The slowest and the fastest differ, so that they never march in step. */
private val PACE = 7f..19f
/** How many days of its path a light leaves glowing behind it. */
private const val TAIL = 4f

/** A resting sky is drawn about 30 times a second. That looks alive and costs half of what 60 would. */
private const val RESTING_FRAME_NANOS = 30_000_000L
/** After this long without a touch or a change the sky comes to rest, so that an open app does not drain a battery. */
private const val AWAKE_SECONDS = 30f
/** It slows down over this long before it stops, and speeds up as gently. */
private const val DROWSY_SECONDS = 3f

/** How long a wave needs to cross the sky. */
private const val WAVE_SECONDS = 1.4f

/** How far the light of a finger reaches, and how far it pushes the lights away. */
private val Reach = 90.dp
private val Push = 26.dp

/** The moving part of the sky. It keeps its own time, which stands still whenever nobody can see it. */
internal class Life {
    /** One light: the future it follows, where it is, and how fast it goes. Its future changes on every journey. */
    private class Light(var future: Int, var day: Float, val pace: Float)

    // The same seed everywhere, as for the futures themselves.
    private val random = Random(7)
    private val lights = List(LIGHTS) { Light(random.nextInt(SHOWN), random.nextFloat() * 150, PACE.start + random.nextFloat() * (PACE.endInclusive - PACE.start)) }
    /** Where each ember starts, as shares of the width and of the way up, and how fast it rises. */
    private val embers = List(EMBERS) { Triple(random.nextFloat(), random.nextFloat(), 0.03f + random.nextFloat() * 0.06f) }

    /** Seconds this sky has been moving. Drawing reads it, so each new value draws the lights again. */
    private var time by mutableFloatStateOf(0f)
    private var lastTouch = 0f
    private var waveStart = -WAVE_SECONDS
    /** Where the finger or the mouse is, or null when there is none. */
    private var finger: Offset? = null
    /** How strongly the finger shines, 0 to 1. It fades after the finger is gone. */
    private var glow = 0f
    private var glowAt = Offset.Zero

    /** Starts moving again after a rest. */
    private fun wake() { lastTouch = time }

    /** Sends a wave of light out from the sun. */
    fun wave() { wake(); waveStart = time }

    /** Watches the finger or the mouse without taking anything away from the gestures of the sky. */
    suspend fun follow(input: PointerInputScope) = input.awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.first()
            // A mouse stays where it is after a click. A finger is gone.
            val gone = event.type == PointerEventType.Exit || event.type == PointerEventType.Release && change.type != PointerType.Mouse
            finger = change.position.takeUnless { gone }
            finger?.let { glowAt = it }
            wake()
        }
    }

    /** The clock of the sky. It runs only while the app is on the screen, the sky is in sight, and it was not left alone too long. */
    @Composable
    fun Run(alive: () -> Boolean) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(lifecycle) {
            var last = 0L
            while (true) {
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) || !alive() || time - lastTouch > AWAKE_SECONDS) {
                    // Nothing to draw, so there is no need for frames. Looking now and then is enough.
                    delay(150)
                    last = 0L
                    continue
                }
                withFrameNanos { now ->
                    val touched = finger != null || glow > 0.01f || time - waveStart < WAVE_SECONDS
                    if (last == 0L) last = now
                    if (!touched && now - last < RESTING_FRAME_NANOS) return@withFrameNanos
                    // A long gap, as after another app was in front, must not make the lights jump.
                    step(((now - last) / 1e9f).coerceIn(0f, 0.1f))
                    last = now
                }
            }
        }
    }

    /** Moves everything on by [seconds]. */
    private fun step(seconds: Float) {
        val awake = ((AWAKE_SECONDS - (time - lastTouch)) / DROWSY_SECONDS).coerceIn(0.05f, 1f)
        for (light in lights) {
            light.day += light.pace * seconds * awake
            if (light.day > 150 + TAIL) { light.day = 0f; light.future = random.nextInt(SHOWN) }
        }
        val target = if (finger == null) 0f else 1f
        glow += (target - glow) * (1 - exp(-8 * seconds))
        time += seconds
    }

    /** Draws the lights for a payment on [day] that moves the futures down by [fall]. */
    fun DrawScope.draw(outlook: Outlook, scale: Scale, day: Float, fall: Float) {
        val now = time // Read first: this is what makes the layer draw again.
        embers(scale, now)
        val sun = Offset(scale.x(day), scale.keepSun(this, scale.y(outlook.band(day.roundToInt().coerceIn(0, outlook.lastDay)).middle) + fall))
        halo(sun, now)
        wave(sun, now)
        lights(outlook, scale, day, fall)
        val light = within(glowAt.y, Reach.toPx())
        if (glow > 0.01f && light > 1f) drawCircle(
            Brush.radialGradient(listOf(Palette.Cream.copy(alpha = 0.16f * glow), Color.Transparent), glowAt, light), light, glowAt,
        )
    }

    /** How far a light at the height [y] may reach, up to [most], without being cut off by the edge of the sky. */
    private fun DrawScope.within(y: Float, most: Float) = minOf(most, y, size.height - y)

    /** The lights follow real simulated futures: cream while there is money, bright red once there is none. */
    private fun DrawScope.lights(outlook: Outlook, scale: Scale, day: Float, fall: Float) {
        val rich = ArrayList<Offset>(LIGHTS)
        val poor = ArrayList<Offset>()
        val richTails = ArrayList<Offset>(LIGHTS * 2)
        val poorTails = ArrayList<Offset>()
        val end = outlook.days.toFloat()
        fun place(light: Light, at: Float): Offset {
            val before = at.toInt().coerceIn(0, outlook.days - 1)
            val from = scale.y(outlook.balance(light.future, before))
            val to = scale.y(outlook.balance(light.future, before + 1))
            val y = from + (to - from) * (at - before) + if (at >= day) fall else 0f
            return aside(Offset(scale.x(at), y))
        }
        for (light in lights) {
            if (light.future >= outlook.count) continue
            val head = place(light, light.day.coerceAtMost(end))
            val sunk = head.y > scale.zero
            if (light.day <= end) (if (sunk) poor else rich) += head
            var from = head
            var at = light.day
            // From day to day, so that the tail bends exactly where its future does.
            while (at > light.day - TAIL && at > 0) {
                at = maxOf(ceil(at) - 1, light.day - TAIL, 0f)
                if (at >= end) continue
                val next = place(light, at)
                (if (sunk) poorTails else richTails).let { it += from; it += next }
                from = next
            }
        }
        // Square ends on purpose. Round ones look the same at this width, but made every frame five times slower on Android.
        val thin = 1.5.dp.toPx()
        drawPoints(richTails, PointMode.Lines, Palette.Cream.copy(alpha = 0.45f), thin, StrokeCap.Butt)
        drawPoints(poorTails, PointMode.Lines, Palette.Sunk.copy(alpha = 0.6f), thin, StrokeCap.Butt)
        drawPoints(rich, PointMode.Points, Palette.Cream.copy(alpha = 0.18f), 11.dp.toPx(), StrokeCap.Round)
        drawPoints(rich, PointMode.Points, Color.White, 3.dp.toPx(), StrokeCap.Round)
        drawPoints(poor, PointMode.Points, Palette.Sunk.copy(alpha = 0.3f), 12.dp.toPx(), StrokeCap.Round)
        drawPoints(poor, PointMode.Points, Palette.Wrong, 3.dp.toPx(), StrokeCap.Round)
    }

    /** Where something at [place] is seen while a finger pushes it aside. Far from the finger nothing changes. */
    private fun DrawScope.aside(place: Offset): Offset {
        if (glow < 0.01f) return place
        val away = place - glowAt
        val distance = away.getDistance()
        if (distance < 1f || distance > Reach.toPx()) return place
        val near = 1 - distance / Reach.toPx()
        return place + away * (Push.toPx() * near * near * glow / distance)
    }

    /** The sun breathes, and two broken rings turn around it like the ring of an instrument. */
    private fun DrawScope.halo(sun: Offset, now: Float) {
        val radius = sunRadius()
        val breath = 1 + 0.08f * sin(now * 2 * PI.toFloat() / 4)
        val reach = maxOf(radius * 1.2f, within(sun.y, radius * 3.4f * breath))
        drawCircle(Brush.radialGradient(0.25f to Palette.Cream.copy(alpha = 0.42f), 1f to Color.Transparent, center = sun, radius = reach), reach, sun)
        fun ring(size: Float, turn: Float, sweep: Float, parts: Int) = repeat(parts) {
            drawArc(
                Palette.Cream.copy(alpha = 0.55f), turn + it * 360f / parts, sweep, useCenter = false,
                topLeft = sun - Offset(size, size), size = Size(size * 2, size * 2), style = Stroke(1.dp.toPx()),
            )
        }
        ring(radius * 1.35f, now * 24, 62f, 3)
        ring(radius * 1.6f, -now * 15, 8f, 12)
    }

    /** A ring that grows from the sun across the whole sky and fades on the way. */
    private fun DrawScope.wave(sun: Offset, now: Float) {
        val part = (now - waveStart) / WAVE_SECONDS
        if (part !in 0f..1f) return
        val eased = 1 - (1 - part) * (1 - part)
        val left = 1 - part
        drawCircle(Palette.Cream.copy(alpha = 0.5f * left), size.width * 1.1f * eased, sun, style = Stroke((1 + 5 * left).dp.toPx()))
        drawCircle(Palette.Cream.copy(alpha = 0.2f * left), size.width * 0.85f * eased, sun, style = Stroke(1.dp.toPx()))
    }

    /** Embers rise from the ground and go out at the horizon. */
    private fun DrawScope.embers(scale: Scale, now: Float) {
        val depth = size.height - scale.zero
        val faint = ArrayList<Offset>()
        val bright = ArrayList<Offset>()
        embers.forEachIndexed { at, (x, start, pace) ->
            val way = (start + now * pace) % 1f
            val sway = sin(now * 0.7f + at) * 6.dp.toPx()
            (if (way in 0.25f..0.7f) bright else faint) += aside(Offset(x * size.width + sway, size.height - way * depth))
        }
        drawPoints(faint, PointMode.Points, Palette.Sunk.copy(alpha = 0.3f), 2.dp.toPx(), StrokeCap.Round)
        drawPoints(bright, PointMode.Points, Palette.Sunk.copy(alpha = 0.75f), 2.dp.toPx(), StrokeCap.Round)
    }
}
