package com.cucer.bank

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun Pill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val active = (pressed || hovered) && enabled
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.45f)
            .background(
                when {
                    primary -> if (active) Palette.RedPressed else Palette.Red
                    else -> if (active) Palette.DoorPressed else Palette.Door
                },
                shape,
            )
            .border(2.dp, if (focused) Palette.Cream else Color.Transparent, shape)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text, style = LocalType.current.body(weight = if (primary) FontWeight.SemiBold else FontWeight.Normal))
    }
}

/** A slider over whole steps, for touch, mouse, arrow keys and screen readers. */
@Composable
fun StepSlider(value: Int, last: Int, label: String, spoken: String, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val now by rememberUpdatedState(value)
    val change by rememberUpdatedState { step: Int -> onChange(step.coerceIn(0, last)) }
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
