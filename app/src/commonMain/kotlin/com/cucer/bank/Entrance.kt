/*
 * The entrance of the app: the first greeting, the making of a key, and the key that opens the app every day.
 *
 * It is the sky of the app before sunrise. One line leaves the sun and lies still over the horizon. Every digit opens
 * the line into more futures and lets the red of the day rise behind them. The right key is the sunrise, and behind it
 * stands the app under the same sky. A wrong key sends all futures below the horizon.
 */
package com.cucer.bank

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.cucer.bank.engine.Demo
import com.cucer.bank.engine.Luck
import com.cucer.bank.engine.Outlook
import com.cucer.bank.engine.Walks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlinx.datetime.LocalDate

/** Where the person stands on the way in. */
private enum class Step { Welcome, Name, Choose, Repeat, Enter, Forgotten }

/** So many of the simulated futures are drawn here. They move with every digit, so there are fewer than in the app. */
private const val DRAWN = 90

/** The sky of the entrance, as it moves. Nothing in it depends on which digits were typed, only on how many. */
@Stable
private class Dawn(private val calm: Boolean) {
    /** From one still line at 0 to all futures under a red sky at 1. */
    val light = Animatable(0f)
    /** From 0, where the futures are, to 1, where all of them have gone below the horizon. */
    val fall = Animatable(0f)
    /** How far the line has come from the sun to the right edge. */
    val drawn = Animatable(if (calm) 1f else 0f)
    /** How much of the words under the horizon is still to be seen while the door opens. */
    val words = Animatable(1f)

    suspend fun begin() { if (!calm) drawn.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
    suspend fun rise(digits: Int) {
        val to = digits / KEY_LENGTH.toFloat() * HELD_BACK
        if (calm) light.snapTo(to) else light.animateTo(to, spring(stiffness = 260f))
    }
    /** The sunrise. */
    suspend fun open() {
        if (calm) return
        words.animateTo(0f, tween(160))
        light.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
    }
    /** All futures sink, and the line begins anew. */
    suspend fun sink() {
        if (calm) { light.snapTo(0f); return }
        fall.animateTo(1f, tween(420, easing = FastOutLinearInEasing))
        light.snapTo(0f); fall.snapTo(0f); drawn.snapTo(0f)
        drawn.animateTo(1f, tween(500, easing = FastOutSlowInEasing))
    }

    private companion object {
        /** Six digits are not yet the right six. The last of the light comes with the open door. */
        const val HELD_BACK = 0.8f
    }
}

/** The greeting that fits the [hour] of the day. */
internal fun greeting(hour: Int): String = when (hour) {
    in 5..11 -> say("Good morning")
    in 12..17 -> say("Good afternoon")
    else -> say("Good evening")
}

/**
 * The whole way in. It is shown to somebody new, while the app is locked, and when a key is to be changed.
 *
 * The futures in its sky are those of the invented demo of [today], never the person's own, because everybody can see
 * this screen. The language is chosen here too, and kept in the [vault]. [erase] deletes the person's own figures, for when the key is forgotten.
 */
@Composable
fun Entrance(lock: Lock, today: LocalDate, hour: Int, vault: Vault, erase: () -> Boolean) {
    val calm = LocalDrawing.current.calm
    val scope = rememberCoroutineScope()
    val dawn = remember { Dawn(calm) }
    // Only as many futures as are drawn. Simulating all of them would hold up the first picture.
    val outlook = remember(today) {
        val demo = Demo.bank(today)
        val first = demo.holding(demo.accounts.first())
        Outlook(Walks.simulate(today, first.recurring, first.spending, Luck.draw(count = DRAWN)), demo.balance(demo.accounts.first()), first.scheduled)
    }
    var step by remember { mutableStateOf(if (!lock.isOpen) Step.Enter else when (lock.errand) { Errand.Create -> Step.Choose; null -> Step.Welcome; else -> Step.Enter }) }
    var digits by remember { mutableStateOf("") }
    /** The digits that were chosen first and have to be repeated. */
    var chosen by remember { mutableStateOf("") }
    var news by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var wait by remember { mutableLongStateOf(lock.waits()) }
    val focus = remember { FocusRequester() }
    val typing = step == Step.Choose || step == Step.Repeat || step == Step.Enter

    fun go(next: Step, why: String? = null) { step = next; digits = ""; news = why; scope.launch { dawn.rise(0) } }

    /** Six digits are there: what they mean depends on the step. */
    suspend fun complete() {
        val typed = digits
        busy = true
        // The sixth mark is seen before anything happens.
        if (!calm) delay(140)
        when (step) {
            Step.Choose -> if (isEasyKey(typed)) go(Step.Choose, say("Too easy to guess. Choose other digits.")) else { chosen = typed; go(Step.Repeat) }
            Step.Repeat -> if (typed != chosen) { dawn.sink(); go(Step.Choose, say("They were not the same. Choose again.")) }
                else { dawn.open(); if (!lock.makeKey(typed, ::yield)) { dawn.words.snapTo(1f); go(Step.Choose, say(BankState.CANNOT_SAVE)) } }
            else -> if (!lock.check(typed, ::yield)) {
                dawn.sink()
                wait = lock.waits()
                digits = ""
                news = say("That is not the key.")
            } else when (lock.errand) {
                Errand.Change -> go(Step.Choose)
                Errand.Remove -> { dawn.open(); if (!lock.removeKey()) { dawn.words.snapTo(1f); go(Step.Enter, say(BankState.CANNOT_SAVE)) } }
                else -> { dawn.open(); lock.comeIn() }
            }
        }
        busy = false
    }
    fun press(digit: Char) {
        if (busy || wait > 0 || digits.length == KEY_LENGTH) return
        news = null
        digits += digit
        scope.launch { dawn.rise(digits.length) }
        if (digits.length == KEY_LENGTH) scope.launch { complete() }
    }
    fun delete() { if (!busy && digits.isNotEmpty()) { digits = digits.dropLast(1); scope.launch { dawn.rise(digits.length) } } }

    LaunchedEffect(Unit) {
        dawn.begin()
        // The app behind the door needs all futures. They are drawn now, while nothing moves, so that it opens at once.
        withContext(Dispatchers.Default) { Luck.Standard }
    }
    LaunchedEffect(typing) { if (typing) focus.requestFocus() }
    LaunchedEffect(wait > 0) { while (wait > 0) { delay(250); wait = lock.waits() } }
    // Not before the app is in front again: a question asked in the background is never seen.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (!lock.isOpen) scope.launch { lock.greet() } }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(Palette.Ground).imePadding().focusRequester(focus)
            .onKeyEvent {
                if (!typing || it.type != KeyEventType.KeyDown) return@onKeyEvent false
                val digit = it.utf16CodePoint.takeIf { code -> code in 48..57 }?.toChar()
                when {
                    digit != null -> press(digit)
                    it.key == Key.Backspace -> delete()
                    else -> return@onKeyEvent false
                }
                true
            }
            .focusable(),
    ) {
        val wide = maxWidth >= 760.dp
        val margin = if (wide) 48.dp else 24.dp
        // The words and the keys get the room they need, and the sky gets the rest.
        val horizon = (maxHeight - if (wide) 380.dp else 492.dp).coerceIn(132.dp, maxHeight * 0.62f)
        Horizon(dawn, outlook, horizon, margin)
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(horizontal = margin, vertical = 14.dp),
            Arrangement.SpaceBetween, Alignment.CenterVertically,
        ) { BasicText("Cucer Bank", style = LocalType.current.title(28.sp)) }
        if (typing) Marks(digits.length, horizon, margin)
        Box(
            Modifier.fillMaxSize().padding(top = horizon + 20.dp).graphicsLayer { alpha = dawn.words.value }.verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(start = margin, end = margin, top = 12.dp, bottom = 20.dp),
        ) {
            val words: @Composable ColumnScope.() -> Unit = {
                Words(step, lock, hour, wide, news ?: if (wait > 0) say("Too many tries. Wait {0} seconds.", (wait + 999) / 1000) else null, wait > 0)
            }
            val below: @Composable () -> Unit = {
                Spacer(Modifier.height(if (typing && !wide) 0.dp else 10.dp))
                Ways(step, lock, vault, onStep = ::go, onDevice = { scope.launch { lock.open() } }, onErase = {
                    if (lock.startOver(erase)) go(Step.Welcome) else news = say(BankState.CANNOT_SAVE)
                })
            }
            val keys: @Composable (Modifier) -> Unit = { space ->
                Keys(::press, ::delete, enabled = wait == 0L, canDelete = digits.isNotEmpty(), space)
            }
            if (wide) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(64.dp)) {
                Column(Modifier.weight(1f)) { words(); below() }
                if (typing) keys(Modifier.width(330.dp))
            } else Column {
                words()
                if (typing) keys(Modifier.fillMaxWidth().padding(top = 10.dp))
                below()
            }
        }
    }
}

/** What is said on each step: one heading and one line under it, or what just went wrong. */
@Composable
private fun Words(step: Step, lock: Lock, hour: Int, wide: Boolean, news: String?, waiting: Boolean) {
    val type = LocalType.current
    val title = when (step) {
        Step.Welcome -> say("One account. 2,000 futures.")
        Step.Name -> say("How may we greet you?")
        Step.Choose -> say("Choose your key")
        Step.Repeat -> say("And once more")
        Step.Enter -> greeting(hour) + (if (lock.owner.isEmpty()) "." else ", ${lock.owner}.")
        Step.Forgotten -> say("Without your key")
    }
    val line = when (step) {
        Step.Welcome -> say("See what a payment does to your next five months, before you make it. A demo, not a bank.")
        Step.Name -> say("The name stays on this device. Anybody who opens the app can read it at the door.")
        Step.Choose -> say("Six digits, asked for each time you open the app. They encrypt your figures on this device.")
        Step.Repeat -> say("The same six digits again.")
        Step.Enter -> if (!lock.hasKey) say("Locked") else if (lock.errand != null) say("Enter your present key first.") else say("Enter your key.")
        Step.Forgotten -> say("Nobody can tell you a forgotten key, not even its makers. You can start over, and that deletes your own figures from this device for good.")
    }
    // The display font knows the letters of the three languages, and a name may have others.
    val large = (if (wide) 60.sp else 34.sp).let { if (title.all { letter -> letter.code < 0x100 || letter in "ăĂșȘțȚ" }) type.heading(it) else type.title(it * 0.86).copy(fontFamily = type.text) }
    // On a phone the two halves of the promise stand under each other.
    BasicText(if (step == Step.Welcome && !wide) title.replace(". ", ".\n") else title, Modifier.semantics { heading() }, large)
    BasicText(
        news ?: line, Modifier.padding(top = 8.dp).widthIn(max = 460.dp).semantics { if (news != null) liveRegion = if (waiting) LiveRegionMode.Polite else LiveRegionMode.Assertive },
        type.body(if (wide) 18.sp else 16.sp, if (news != null) Palette.Cream else Palette.Muted),
    )
}

/** The buttons of each step, and the field for the name. */
@Composable
private fun Ways(step: Step, lock: Lock, vault: Vault, onStep: (Step) -> Unit, onDevice: () -> Unit, onErase: () -> Unit) {
    var name by remember { mutableStateOf(lock.owner) }
    /** Deleting for good takes two presses. */
    var sure by remember(step) { mutableStateOf(false) }
    when (step) {
        Step.Welcome -> {
            Buttons {
                Pill(say("Make my key"), { onStep(Step.Name) }, primary = true)
                Pill(say("Look around first"), lock::finish)
            }
            Spacer(Modifier.height(22.dp))
            // Quieter than the two ways in, which are the question here.
            Row(Modifier.selectableGroup(), Arrangement.spacedBy(24.dp)) {
                for (language in Language.entries) {
                    val chosen = language == Speech.language
                    Box(Modifier.heightIn(min = 48.dp).selectable(chosen, role = Role.RadioButton) { Speech.choose(language, vault) }, Alignment.Center) {
                        BasicText(language.title, style = LocalType.current.body(16.sp, if (chosen) Palette.Cream else Palette.Muted, if (chosen) FontWeight.SemiBold else FontWeight.Normal))
                    }
                }
            }
        }
        Step.Name -> {
            fun next() { lock.greetAs(name); onStep(Step.Choose) }
            Field(say("Your name"), name, { name = it }, Modifier.padding(top = 16.dp).widthIn(max = 420.dp), longest = 24, onDone = ::next)
            Buttons {
                Pill(say("Go on"), ::next, primary = true, enabled = name.isNotBlank())
                Pill(say("Without a name"), { name = ""; next() })
            }
        }
        Step.Choose, Step.Repeat -> Buttons {
            // Somebody new goes back to the greeting, and somebody from inside goes back inside.
            Pill(say("Not now"), { if (lock.isNew) onStep(Step.Welcome) else lock.finish() })
        }
        Step.Enter -> Buttons {
            if (lock.errand != null) Pill(say("Back"), lock::finish)
            else {
                lock.label?.takeIf { lock.isOn }?.let { Pill(say("Open with {0}", say(it)), onDevice, primary = !lock.hasKey) }
                if (lock.hasKey) Pill(say("I forgot my key"), { onStep(Step.Forgotten) })
            }
        }
        Step.Forgotten -> Buttons {
            Pill(say("Back"), { onStep(Step.Enter) })
            Pill(if (sure) say("Yes, delete them for good") else say("Delete my figures and start over"), { if (sure) onErase() else sure = true }, primary = sure)
        }
    }
}

/** Ten digits and a way back. The digits stand free, like the figures of the app, and light up under the finger. */
@Composable
private fun Keys(onDigit: (Char) -> Unit, onDelete: () -> Unit, enabled: Boolean, canDelete: Boolean, modifier: Modifier = Modifier) {
    Column(modifier) {
        for (row in listOf("123", "456", "789", " 0<")) Row(Modifier.fillMaxWidth()) {
            for (sign in row) when (sign) {
                ' ' -> Spacer(Modifier.weight(1f))
                '<' -> OneKey(say("Delete"), { onDelete() }, enabled && canDelete, Modifier.weight(1f), small = true)
                else -> OneKey(sign.toString(), { onDigit(sign) }, enabled, Modifier.weight(1f))
            }
        }
    }
}

/** One key of the pad. It is wide enough to be hit without looking. */
@Composable
private fun OneKey(text: String, onPress: () -> Unit, enabled: Boolean, modifier: Modifier, small: Boolean = false) {
    val type = LocalType.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(32.dp)
    Box(
        modifier.padding(3.dp).height(60.dp).clip(shape)
            .background(if (!enabled) Color.Transparent else if (pressed) Palette.Red else if (hovered) Palette.Door else Color.Transparent)
            .border(2.dp, if (focused) Palette.Cream else Color.Transparent, shape)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onPress),
        Alignment.Center,
    ) { BasicText(text, Modifier.graphicsLayer { alpha = if (enabled) 1f else 0.35f }, if (small) type.body() else type.title(34.sp)) }
}

/** Six marks on the horizon, one for each digit, like the days on the horizon of the app. */
@Composable
private fun Marks(count: Int, horizon: Dp, margin: Dp) {
    val said = say("{0} of {1} digits", count, KEY_LENGTH)
    val means = say("Your key")
    Canvas(Modifier.padding(top = horizon - 12.dp, start = margin, end = margin).fillMaxWidth().height(24.dp).semantics { contentDescription = means; stateDescription = said; liveRegion = LiveRegionMode.Polite }) {
        val radius = 7.dp.toPx()
        val gap = 32.dp.toPx()
        for (at in 0 until KEY_LENGTH) {
            val centre = Offset(radius + at * gap, center.y)
            drawCircle(Palette.Ground, radius + 3.dp.toPx(), centre)
            if (at < count) drawCircle(Palette.Cream, radius, centre)
            else drawCircle(Palette.Cream, radius - 1.dp.toPx(), centre, style = Stroke(1.5.dp.toPx()))
        }
    }
}

/** The sky down to the [horizon], with the sun at its left and the futures that leave it. */
@Composable
private fun Horizon(dawn: Dawn, outlook: Outlook, horizon: Dp, margin: Dp) {
    // Worked out once: the picture only stretches and moves them.
    val futures = remember(outlook) { List(minOf(DRAWN, outlook.count)) { future -> FloatArray(outlook.days + 1) { outlook.balance(future, it).value.toFloat() } } }
    val middle = remember(outlook) { FloatArray(outlook.days + 1) { outlook.band(it).middle.value.toFloat() } }
    val top = remember(outlook) { (0..outlook.days).maxOf { outlook.band(it).high.value }.toFloat() }
    Canvas(Modifier.fillMaxSize().clipToBounds()) {
        val zero = horizon.toPx()
        val light = dawn.light.value
        drawRect(Color.Black, size = Size(size.width, zero))
        // The red comes up from the horizon.
        drawRect(Palette.Red, Offset(0f, zero * (1 - light)), Size(size.width, zero * light))
        val left = margin.toPx() + sunRadius()
        val perDay = (size.width - left) / outlook.days
        val rest = zero * 0.72f
        val perCent = zero * 0.66f / top
        val drop = dawn.fall.value * size.height
        // The line at rest, the real future in full light, and everything between.
        fun y(balance: Float, middle: Float): Float {
            val still = rest + (zero - middle * perCent - rest) * light
            return still - (balance - middle) * perCent * light
        }
        fun path(future: FloatArray) = Path().apply {
            moveTo(left, y(future[0], middle[0]))
            // Each falls in its own time, the later days first.
            for (day in 1..outlook.days) lineTo(left + day * perDay, y(future[day], middle[day]) + drop * day / outlook.days)
        }
        val hair = Stroke(Stroke.HairlineWidth)
        val edge = left + (size.width - left) * dawn.drawn.value
        val paths = if (light > 0.001f) futures.map(::path) else emptyList()
        val line = path(middle)
        val bold = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        clipRect(0f, 0f, edge, zero) {
            for (path in paths) drawPath(path, Palette.Hope, style = hair)
            drawPath(line, Color.White, style = bold)
        }
        if (dawn.fall.value > 0f) clipRect(0f, zero, edge, size.height) {
            for (path in paths) drawPath(path, Palette.Sunk, style = hair)
            drawPath(line, Palette.Red, style = bold)
        }
        drawLine(Palette.Red, Offset(0f, zero), Offset(size.width, zero), 1.5.dp.toPx())
        drawCircle(Palette.Cream, sunRadius(), Offset(left, y(middle[0], middle[0])))
    }
}
