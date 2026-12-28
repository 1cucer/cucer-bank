/*
 * The controls of the app: button, slider and text field. They are drawn here and not taken from a ready-made
 * kit, so that they look the same on every platform. Each of them works by touch, mouse and keyboard, and tells
 * a screen reader what it is.
 */
package com.cucer.bank

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cucer.bank.engine.Cents
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest

/** An ordinary button. [primary] marks the main action of a group in red. */
@Composable
fun Pill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true) =
    Chip(text, onClick, modifier, if (primary) Look.Primary else Look.Plain, enabled)

/** How a button is coloured. [OnRed] sits on the red sky, where the plain door colour would look like a hole. */
enum class Look { Plain, Primary, OnRed }

/**
 * The one button of the app, from which all others are made.
 *
 * With [selected] set it becomes one choice of several, and says so to a screen reader. [margin] is the room
 * left and right of the text. The height is at least 48 dp, which a finger can hit safely.
 */
@Composable
fun Chip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    look: Look = Look.Plain,
    enabled: Boolean = true,
    selected: Boolean? = null,
    margin: Dp = 20.dp,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val keyboard = LocalSoftwareKeyboardController.current
    // Pressed and hovered look alike: both say that something will happen here.
    val active = (pressed || hovered) && enabled
    val shape = RoundedCornerShape(24.dp)
    val light = remember { Animatable(0f) }
    var touched by remember { mutableStateOf(Offset.Unspecified) }
    val calm = LocalDrawing.current.calm
    // A light spreads from the place of the finger and fades once it is gone.
    LaunchedEffect(source, calm) {
        if (!calm) source.interactions.collectLatest {
            if (it is PressInteraction.Press) { touched = it.pressPosition; light.snapTo(0.4f); light.animateTo(1f, tween(260)) }
            else if (it is PressInteraction.Release || it is PressInteraction.Cancel) light.animateTo(0f, tween(320))
        }
    }
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.45f)
            .background(
                when {
                    look == Look.OnRed -> if (selected == true) Palette.Ground else if (active) Palette.Door else Palette.RedPressed
                    look == Look.Primary || selected == true -> if (active) Palette.RedPressed else Palette.Red
                    else -> if (active) Palette.DoorPressed else Palette.Door
                },
                shape,
            )
            .clip(shape)
            .drawBehind {
                if (light.value > 0f && touched.isSpecified) {
                    val reach = 20.dp.toPx() + size.width * 0.8f * light.value
                    drawCircle(Brush.radialGradient(listOf(Palette.Cream.copy(alpha = 0.35f * light.value), Color.Transparent), touched, reach), reach, touched)
                }
            }
            .border(2.dp, if (focused) Palette.Cream else Color.Transparent, shape)
            .clickable(source, indication = null, enabled = enabled, role = if (selected == null) Role.Button else Role.RadioButton) {
                // A phone's number pad has no key to close it, and it would cover the answer to the press.
                keyboard?.hide()
                onClick()
            }
            .semantics { if (selected != null) this.selected = selected }
            .heightIn(min = 48.dp)
            .padding(horizontal = margin, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text, maxLines = 1, style = LocalType.current.body(weight = if (look == Look.Primary || selected == true) FontWeight.SemiBold else FontWeight.Normal))
    }
}

/**
 * A slider over the whole steps from 0 to [last], for touch, mouse, arrow keys and screen readers.
 *
 * [label] says what it changes and [spoken] says the current value in words, both for people who cannot see it.
 * [onChange] is called with the new step while the finger is still moving, so the answer follows it at once.
 */
@Composable
fun StepSlider(value: Int, last: Int, label: String, spoken: String, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    // The gestures below are set up once and live on. These two let them always see the latest value and the
    // latest action.
    val now by rememberUpdatedState(value)
    val change by rememberUpdatedState { step: Int -> onChange(step.coerceIn(0, last)) }
    // The step that lies under the finger. The knob stops one radius before each end, so the usable width is a
    // little less than the whole.
    fun at(x: Float, width: Int, radius: Float) = ((x - radius) / (width - 2 * radius) * last).roundToInt()

    Canvas(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .semantics {
                contentDescription = label
                stateDescription = spoken
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), 0f..last.toFloat(), last - 1)
                setProgress { change(it.roundToInt()); true }
            }
            .onKeyEvent {
                val step = when (it.key) {
                    Key.DirectionRight -> 1
                    Key.DirectionLeft -> -1
                    else -> return@onKeyEvent false
                }
                if (it.type == KeyEventType.KeyDown) change(now + step)
                true
            }
            .focusable(interactionSource = source)
            .pointerInput(last) { detectTapGestures { change(at(it.x, size.width, 14.dp.toPx())) } }
            .pointerInput(last) {
                detectHorizontalDragGestures { event, _ -> event.consume(); change(at(event.position.x, size.width, 14.dp.toPx())) }
            },
    ) {
        val radius = 14.dp.toPx()
        val x = radius + (size.width - 2 * radius) * value / last
        val y = center.y
        val thick = 4.dp.toPx()
        drawLine(Palette.Track, Offset(thick / 2, y), Offset(size.width - thick / 2, y), thick, StrokeCap.Round)
        drawLine(Palette.Red, Offset(thick / 2, y), Offset(x, y), thick, StrokeCap.Round)
        drawCircle(Palette.Cream, radius, Offset(x, y))
        if (focused) drawCircle(Palette.Cream, radius + 4.dp.toPx(), Offset(x, y), style = Stroke(2.dp.toPx()))
    }
}

/**
 * A line of text to fill in, with its [label] above it and an optional [hint] while it is empty.
 *
 * Text beyond [longest] letters is cut off. [wrong] marks the content as unclear and shows how to write an amount. [onDone] runs when the person presses
 * the done key of the keyboard.
 */
@Composable
fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: String = "",
    keyboard: KeyboardType = KeyboardType.Text,
    wrong: Boolean = false,
    longest: Int = MAX_TYPED,
    onDone: () -> Unit = {},
) {
    val type = LocalType.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(14.dp)
    Column(modifier) {
        BasicText(label, Modifier.padding(bottom = 6.dp), type.body(14.sp, Palette.Muted))
        BasicTextField(
            value, { onChange(it.take(longest)) },
            Modifier.fillMaxWidth().semantics { contentDescription = label },
            textStyle = type.body(18.sp),
            singleLine = true,
            interactionSource = source,
            cursorBrush = SolidColor(Palette.Cream),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, keyboardType = keyboard, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions { onDone(); defaultKeyboardAction(ImeAction.Done) },
            decorationBox = { text ->
                val edge = if (wrong) Palette.Wrong else if (focused) Palette.Cream else Palette.Track
                Box(
                    Modifier.fillMaxWidth().background(Palette.Door, shape).border(if (focused || wrong) 2.dp else 1.dp, edge, shape)
                        .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                    Alignment.CenterStart,
                ) {
                    if (value.isEmpty()) BasicText(hint, maxLines = 1, style = type.body(18.sp, Palette.Muted))
                    text()
                }
            },
        )
        if (wrong) BasicText(say("Write it like 1234.56"), Modifier.padding(top = 4.dp), type.body(14.sp))
    }
}

/** Longer text is cut off here. It is more than any amount or name needs. */
private const val MAX_TYPED = 40

/**
 * A [Field] for money. [onAmount] gets null while the text is not a clear amount, so that a half-typed
 * figure can never be acted on. When [amount] changes from outside, as by a slider, the text follows it.
 *
 * A balance [canBeOverdrawn]. The number keyboard of a phone has no minus, so a button beside the field sets it.
 */
@Composable
fun MoneyField(label: String, amount: Cents?, onAmount: (Cents?) -> Unit, modifier: Modifier = Modifier, canBeOverdrawn: Boolean = false, onDone: () -> Unit = {}) {
    // The amount the way it stands in the field: without the euro sign, and with cents only when there are
    // some.
    fun Cents?.typed() = if (this == null || this == Cents.Zero) ""
        else if (this < Cents.Zero) "-" + (-this).format(decimals = value % 100 != 0L).drop(1) else format(decimals = value % 100 != 0L).drop(1)
    fun read(text: String): Cents? {
        val plain = text.trim()
        return if (canBeOverdrawn && plain.firstOrNull() in MINUS) Cents.parse(plain.drop(1))?.let { -it } else Cents.parse(plain)
    }
    var text by remember { mutableStateOf(amount.typed()) }
    val parsed = read(text)
    // An empty field and a zero mean the same here, so neither is overwritten while the person types.
    if (amount != null && amount != (parsed ?: Cents.Zero)) text = amount.typed()
    fun type(typed: String) { text = typed; onAmount(if (typed.isBlank()) Cents.Zero else read(typed)) }
    val field = @Composable { space: Modifier ->
        Field(
            label, text, ::type, space,
            hint = "€0", keyboard = KeyboardType.Decimal, onDone = onDone,
            // A minus alone is not wrong yet, only unfinished.
            wrong = text.isNotBlank() && parsed == null && !(canBeOverdrawn && text.trim().singleOrNull() in MINUS),
        )
    }
    if (!canBeOverdrawn) field(modifier)
    else Row(modifier, Arrangement.spacedBy(8.dp), Alignment.Bottom) {
        field(Modifier.weight(1f))
        val means = say("Switch between plus and minus")
        Chip("±", { type(if (text.trim().firstOrNull() in MINUS) text.trim().drop(1) else "-" + text.trim()) }, Modifier.semantics { contentDescription = means }, margin = 16.dp)
    }
}

/** The minus of a keyboard, and the longer one that banks and this app print. */
private val MINUS = setOf('-', '−')
