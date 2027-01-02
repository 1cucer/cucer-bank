/*
 * The small pieces every tab is built from, so that all of them look and read alike.
 */
package com.cucer.bank

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// The small pieces every tab is built from, so that all four look and read alike.

/** The heading of a section. A screen reader can jump from one to the next. */
@Composable
fun Title(text: String, modifier: Modifier = Modifier) =
    BasicText(text, modifier.semantics { heading() }, LocalType.current.heading(30.sp))

/** A section under its formal [name], with one [plain] sentence below that says what it is in everyday words. */
@Composable
fun Heading(name: String, plain: String, modifier: Modifier = Modifier) {
    Title(name, modifier)
    Small(plain, Modifier.padding(top = 6.dp))
}

/** A quieter line, for explanations and notes. */
@Composable
fun Small(text: String, modifier: Modifier = Modifier) = BasicText(text, modifier, LocalType.current.body(14.sp, Palette.Muted))

/** A label on the left and its current value on the right, above a slider. */
@Composable
fun Setting(label: String, value: @Composable () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        // A long label takes a second line. Otherwise it would push its buttons out of the screen.
        BasicText(label, Modifier.weight(1f).padding(end = 12.dp), LocalType.current.body())
        value()
    }

/** A row of buttons that continues on the next line when the screen is too narrow. */
@Composable
fun Buttons(content: @Composable () -> Unit) =
    FlowRow(Modifier.padding(top = 14.dp), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(10.dp)) { content() }

/** A row of buttons of which exactly one is chosen. */
@Composable
fun <T> Choices(options: List<T>, chosen: T?, name: (T) -> String, onChoose: (T) -> Unit) =
    FlowRow(
        Modifier.padding(top = 10.dp).selectableGroup(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp),
    ) { for (option in options) Chip(name(option), { onChoose(option) }, selected = option == chosen) }

/** One row of a list: what it is, a quieter note under it, the amount, and what can be done with it. */
@Composable
fun Line(label: String, note: String, amount: String, actions: (@Composable () -> Unit)? = null) {
    Column(Modifier.padding(top = 11.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Rule))
        Row(Modifier.fillMaxWidth().padding(top = 11.dp), Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f)) {
                BasicText(label, style = LocalType.current.body())
                Small(note)
            }
            BasicText(amount, style = LocalType.current.body())
        }
        if (actions != null) Buttons(actions)
    }
}

/** A [share] from 0 to 1 as a bar. The figure always stands next to it, so a screen reader can pass it by. It turns red when [over]. */
@Composable
fun Bar(share: Float, modifier: Modifier = Modifier, over: Boolean = false) = Canvas(modifier.fillMaxWidth().height(10.dp)) {
    val thick = size.height
    val first = Offset(thick / 2, center.y)
    drawLine(Palette.Track, first, Offset(size.width - thick / 2, center.y), thick, StrokeCap.Round)
    if (share > 0) drawLine(if (over) Palette.Red else Palette.Cream, first, Offset(thick / 2 + (size.width - thick) * share, center.y), thick, StrokeCap.Round)
}
