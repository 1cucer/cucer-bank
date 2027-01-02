/*
 * The frame of the app: which tab is open, what stands above and below it, and how the page adapts to the width
 * of the window. Every platform starts here and shows the same screens.
 */
package com.cucer.bank

import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.cucer.bank.engine.Outlook
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn

/**
 * The sections of the app, in the order of their buttons. All of them are about the account that is selected, and
 * the sky stays above them on every tab.
 *
 * To the person they are the offices of one private house. The [title] is the name on the door, and [plain] says in
 * everyday words what happens behind it, so that no name has to be guessed. The first office needs no such line,
 * because it opens with that very question.
 * Buttons and forms keep to everyday words.
 *
 * Only four are offered at first, so that a new person is not met by everything at once. The [isFurther] ones are
 * behind [More].
 */
enum class Tab(val title: String, val plain: String, val isFurther: Boolean = false) {
    Today("Private Office", "Can I pay for it?"),
    Simulate("Risk Office", "Try a payment before you make it."),
    Ask("Concierge", "Two robots answer: one about your money, one about the app."),
    More("The House", "Every other office, and the language of the app."),
    Goals("Capital Goals", "What you are saving for, and what you would like to buy.", true),
    Credit("Credit Office", "Loans and instalments, when they end and what they cost.", true),
    Month("Treasury", "Income, bills and daily spending behind the forecast.", true),
    Habits("Audit Office", "Bank statements, where your money goes, and how good the forecasts were.", true),
    Accounts("Account Registry", "Your accounts, transfers, key, notices and backup.", true),
    Activity("General Ledger", "What happened and what is coming up.", true),
}

/** How long after its last move a slider counts as resting. */
private const val SLIDER_RESTS_MILLIS = 400L

/** How often an open app looks at the clock: once a minute. */
private const val CLOCK_CHECK_MILLIS = 60_000L

/**
 * Today's date where the person is, not in some fixed time zone, because a payment falls due on their own
 * calendar.
 */
private fun today() = Clock.System.todayIn(TimeZoneContext.System.currentTimeZone())

/**
 * The app as each platform starts it, with the real clock and with what that [device] offers: storage, file
 * windows and a screen lock.
 *
 * This is the only place that knows about time passing and about the app leaving the screen. Everything below
 * it only draws a [BankState].
 */
@Composable
fun App(device: Device) {
    val lock = remember { Speech.open(device.vault); Lock(device) }
    val nudges = remember { Nudges(device) }
    // With a key, the figures cannot be read before somebody has opened it. From then on they outlive the lock.
    var wasOpen by remember { mutableStateOf(lock.isOpen) }
    if (lock.isOpen && !wasOpen) wasOpen = true
    val state = if (wasOpen) remember { BankState(today(), device.vault) } else null
    // Leaving the app locks it, so that the figures are hidden when somebody else opens it next.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { lock.close(); state?.let { it.keep(); nudges.refresh(it) } }
    val scope = rememberCoroutineScope()
    val files = remember { device.documents?.let { Files(scope, it) } }
    // What the person was doing outlives the lock: the tab, what was typed, how far the page was scrolled, and the conversation.
    val kept = rememberSaveableStateHolder()
    val talk = state?.let { rememberTalk(it, device.mind, device.vault) }
    if (state != null) {
        // A slider that is still moving is not written down. Once it has rested this long, it is.
        LaunchedEffect(state.bank) { delay(SLIDER_RESTS_MILLIS); state.keep() }
        // An app left open overnight must not go on calling yesterday "today".
        LaunchedEffect(state) { while (true) { delay(CLOCK_CHECK_MILLIS); state.turnTo(today()) } }
    }
    val outside = !lock.isOpen || lock.isNew || lock.errand != null
    if (!outside && state != null && talk != null) LocksWhenLeftAlone(lock) {
        kept.SaveableStateProvider("app") { App(state, device.drawing, files = files, lock = lock, vault = device.vault, nudges = nudges, talk = talk, doors = device.doors) }
    } else CompositionLocalProvider(LocalType provides loadType(), LocalDrawing provides device.drawing) {
        Entrance(lock, today(), Clock.System.now().toLocalDateTime(TimeZoneContext.System.currentTimeZone()).hour, device.vault) {
            // What was typed on the tabs belongs to the figures and goes with them.
            val erased = if (state != null && talk != null) talk.erase() && state.eraseOwn() else eraseUnread(device.vault)
            if (erased) { kept.removeState("app"); if (state != null) nudges.refresh(state) else nudges.silence() }
            erased
        }
    }
}

/** Deletes the figures and the requests without opening them, for somebody who forgot the key. False when the device refused. */
private fun eraseUnread(vault: Vault): Boolean = try {
    for (name in listOf(Vault.BANK, Vault.UNREADABLE, Vault.aside(Vault.BANK), Requests.NAME)) vault.remove(name)
    true
} catch (_: Exception) {
    false
}

/** Locks an app that is open on a desk and that nobody has touched for a while. A phone does this itself, a computer often does not. */
@Composable
private fun LocksWhenLeftAlone(lock: Lock, content: @Composable () -> Unit) {
    val touches = remember { intArrayOf(0) }
    LaunchedEffect(lock.guards) {
        var seen = -1
        var quiet = 0L
        while (lock.guards) {
            delay(ALONE_CHECK_MILLIS)
            quiet = if (touches[0] == seen) quiet + ALONE_CHECK_MILLIS else 0
            seen = touches[0]
            if (quiet >= ALONE_MILLIS) { lock.close(); break }
        }
    }
    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent { touches[0]++; false }
            .pointerInput(Unit) { awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); touches[0]++ } } },
    ) { content() }
}

/** An open app locks after this long without a touch. */
private const val ALONE_MILLIS = 5 * 60_000L
private const val ALONE_CHECK_MILLIS = 15_000L

/**
 * The app around a given [state]. Tests use this one to draw any moment on any date.
 *
 * [animate] turns off the opening animation of the sky, and [first] chooses the tab to start on. Without
 * [files] or [lock], the buttons that need them are not shown. Requests to the makers are kept in the [vault].
 */
@Composable
fun App(state: BankState, drawing: Drawing = Drawing(), first: Tab = Tab.Today, files: Files? = null, lock: Lock? = null, mind: Mind? = null, vault: Vault = Vault.InMemory(), nudges: Nudges? = null, talk: Talk = rememberTalk(state, mind, vault), doors: Doors = Doors()) {
    // Saved, so that unlocking the app returns to the tab it was locked on.
    var tab by rememberSaveable { mutableStateOf(first) }
    CompositionLocalProvider(LocalType provides loadType(), LocalDrawing provides drawing) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Palette.Ground)) {
            // Two columns need room. Below this width the same content stands in one column, as on a phone.
            val wide = maxWidth >= 900.dp
            val skyHeight = if (wide) (maxHeight * 0.42f).coerceIn(280.dp, 520.dp) else (maxHeight * 0.27f).coerceIn(190.dp, 300.dp)
            val scroll = rememberScrollState()
            val thread = remember { RedThread() }
            Arrive(thread, drawing.calm)
            // Other figures begin at the top of the page, where their sky is. The first showing stays where it was left.
            val whose = state.showsOwn to state.needsFigures
            var shown by rememberSaveable { mutableStateOf(whose.toString()) }
            LaunchedEffect(whose) { if (shown != whose.toString()) { shown = whose.toString(); scroll.scrollTo(0) } }
            // How far the page must be scrolled before the sky is out of sight.
            var skyEnd by remember { mutableIntStateOf(Int.MAX_VALUE) }
            // Another office begins at its door. Whoever had scrolled past the sky would otherwise land in the middle of it.
            var opened by remember { mutableStateOf(tab) }
            LaunchedEffect(tab) { if (opened != tab) { opened = tab; if (scroll.value > skyEnd) scroll.scrollTo(skyEnd) } }
            Column(Modifier.fillMaxSize().imePadding()) {
            Column(Modifier.weight(1f).fillMaxWidth().stopsWhenPressed(scroll).verticalScroll(scroll)) {
                Column(
                    Modifier.fillMaxWidth().background(Palette.Red)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
                ) {
                    Page { Header(state, wide) }
                }
                Sky(
                    state, trying = tab == Tab.Simulate, alive = { scroll.value < skyEnd },
                    Modifier.fillMaxWidth().height(skyHeight).onPlaced { skyEnd = it.positionInParent().y.roundToInt() + it.size.height }, thread,
                )
                Page {
                    // On a phone the doors are in the dock below. Here they wrap instead of scrolling, so that none is out of sight.
                    if (wide) FlowRow(Modifier.padding(top = 10.dp).selectableGroup(), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) {
                        for (each in Tab.entries.filterNot { it.isFurther }) {
                            Chip(say(each.title), { tab = each }, selected = each == tab || each == Tab.More && tab.isFurther, margin = 14.dp)
                        }
                    }
                    if (wide && tab.isFurther) FlowRow(Modifier.padding(top = 8.dp).selectableGroup(), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) {
                        for (each in Tab.entries.filter { it.isFurther }) Chip(say(each.title), { tab = each }, selected = each == tab, margin = 14.dp)
                    }
                    if (!wide && tab != Tab.Today) Title(say(tab.title), Modifier.padding(top = 16.dp))
                    if (tab != Tab.Today) Small(say(tab.plain), Modifier.padding(top = if (wide) 12.dp else 6.dp))
                    state.notice?.let { Small(it, Modifier.padding(top = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }) }
                    if (state.isLocked) Buttons { Pill(say("Give up on them and start afresh"), state::startAfresh) }
                    Spacer(Modifier.height(if (wide) 32.dp else 18.dp))
                    Arriving(tab) { when (tab) {
                        Tab.Today -> if (state.needsFigures) Start(state, files) { tab = it } else Columns(wide, { Start(state, files, nudges) { tab = it } }, { Attention(state) })
                        Tab.More -> { More(vault) { tab = it }; FamilyLine(thread, doors, Modifier.padding(top = 36.dp)) }
                        Tab.Goals -> Columns(wide, { Goals(state) }, { WishList(state) { tab = it } })
                        Tab.Credit -> Columns(wide, { Debts(state) { tab = it } }, { NewDebt(state) })
                        Tab.Ask -> Columns(wide, { Conversation(talk, state) { tab = Tab.Simulate } }, { RequestList(talk, files) })
                        Tab.Simulate -> Columns(wide, { Payment(state) }, { WhatIfPanel(state); Endurance(state) })
                        Tab.Month -> Columns(wide, { MonthlyScale(state); Limits(state) }, { MonthlyItems(state) })
                        Tab.Habits -> Columns(wide, { Statements(state, files) }, { Honesty(state) })
                        Tab.Accounts -> Columns(wide, { Accounts(state); files?.let { Backup(state, it) }; lock?.let { LockSetting(it) }; nudges?.let { NudgeSetting(it, state) } }, { MoveAndOpen(state) })
                        Tab.Activity -> Columns(wide, { ComingUp(state) }, { History(state, files) })
                    } }
                    Footer(state, wide)
                }
            }
            if (!wide) Dock(tab) { tab = it }
            }
            // Keeps the clock of a phone readable when the page scrolls under it.
            Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.safeDrawing).background(Palette.Red))
            ThreadOverlay(thread)
        }
    }
}

/** Lets the content of a new [tab] rise into its place. It can be read and pressed from the first moment. */
@Composable
private fun Arriving(tab: Tab, content: @Composable () -> Unit) {
    val calm = LocalDrawing.current.calm
    // The tab that the app opens with is simply there.
    val opening = remember { tab }
    var moved by remember { mutableStateOf(false) }
    if (tab != opening) moved = true
    val here = remember(tab) { Animatable(if (calm || !moved) 1f else 0f) }
    LaunchedEffect(here) { here.animateTo(1f, tween(220, easing = LinearOutSlowInEasing)) }
    Column(Modifier.graphicsLayer { alpha = 0.3f + 0.7f * here.value; translationY = (1 - here.value) * 14.dp.toPx() }) { content() }
}

/**
 * Gives every section the same side margins and the same greatest width, so that lines of text stay readable on
 * a large monitor.
 */
@Composable
private fun Page(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 1240.dp).fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = 20.dp),
            content = content,
        )
    }
}

/** Side by side on a wide window, one after the other on a phone. */
@Composable
private fun Columns(wide: Boolean, first: @Composable ColumnScope.() -> Unit, second: @Composable ColumnScope.() -> Unit) {
    if (wide) {
        Row(horizontalArrangement = Arrangement.spacedBy(72.dp)) {
            Column(Modifier.weight(1f), content = first)
            Column(Modifier.weight(1f), content = second)
        }
    } else {
        Column { first(); Spacer(Modifier.height(44.dp)); second() }
    }
}

/**
 * What is always visible at the top: whose money this is, the choice of account, its balance, and the amount
 * that is free to spend, called free capital. The words "Demo, fictional money" stay in sight for as long as the figures are
 * invented.
 */
@Composable
private fun Header(state: BankState, wide: Boolean) {
    val type = LocalType.current
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        BasicText("Cucer Bank", Modifier.semantics { heading() }, type.title(28.sp))
        BasicText(if (state.showsOwn) say("Your figures, simulated") else say("Demo, fictional money"), style = type.body())
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        for (account in state.bank.accounts) {
            Chip(account.name, { state.select(account) }, look = Look.OnRed, selected = account == state.selected)
        }
    }
    FlowRow(
        Modifier.padding(top = 14.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(if (wide) 64.dp else 28.dp), itemVerticalAlignment = Alignment.Bottom,
    ) {
        Column {
            BasicText(if (state.likely == state.balance) say("{0} balance", state.selected.name) else say("{0} balance, estimated", state.selected.name), style = type.body())
            BasicText(type.money(state.likely, decimals = true), style = type.title(if (wide) 72.sp else 38.sp))
        }
        Column {
            BasicText(say("Free capital"), style = type.body())
            BasicText(type.money(state.free), style = type.title(if (wide) 48.sp else 38.sp))
        }
    }
}

/**
 * The four doors at the lower edge of a phone, where the thumb is. The sun stands over the one that is open. It makes
 * room for the keyboard, which needs the place more.
 */
@Composable
private fun Dock(tab: Tab, onOpen: (Tab) -> Unit) {
    if (WindowInsets.ime.getBottom(LocalDensity.current) > 0) return
    val doors = Tab.entries.filterNot { it.isFurther }
    val here = doors.indexOf(if (tab.isFurther) Tab.More else tab)
    val at by animateFloatAsState(here.toFloat(), if (LocalDrawing.current.calm) snap() else spring(stiffness = 420f, dampingRatio = 0.82f))
    Row(
        Modifier.fillMaxWidth().background(Palette.Ground)
            .drawBehind {
                drawLine(Palette.Track, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
                val width = size.width / doors.size
                // Half above the line, like a sun on the horizon.
                drawCircle(Palette.Red, 7.dp.toPx(), Offset(width * (at + 0.5f), 0f))
            }
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).selectableGroup(),
    ) {
        for ((index, door) in doors.withIndex()) Box(
            Modifier.weight(1f).heightIn(min = 58.dp).selectable(index == here, role = Role.Tab) { onOpen(door) }.padding(horizontal = 4.dp, vertical = 10.dp),
            Alignment.Center,
        ) {
            BasicText(
                say(door.title), maxLines = 2,
                style = LocalType.current.body(13.sp, if (index == here) Palette.Cream else Palette.Muted, if (index == here) FontWeight.SemiBold else FontWeight.Normal).copy(textAlign = TextAlign.Center, lineHeight = 16.sp),
            )
        }
    }
}

/**
 * States under every tab what the simulation is and what it is not. The number of futures and days comes from
 * the simulation itself, so the sentence cannot drift away from what the app does.
 */
@Composable
private fun Footer(state: BankState, wide: Boolean) {
    val whose = if (state.showsOwn) say("Not a bank, but a simulation of the figures you gave it. The app keeps them on this device and sends them nowhere.")
    else say("A demo, not a bank: no real accounts, people or payments.")
    Small(
        whose + " " + say("“Free capital” is the largest payment today that leaves at most {0}% of {1} simulated futures below zero within {2} days. It is not financial advice.", (Outlook.ACCEPTED_RISK * 100).toInt(), state.outlook.count, state.outlook.days),
        Modifier.padding(top = 40.dp, bottom = 32.dp).then(if (wide) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) else Modifier),
    )
}

/**
 * Stops a page that still glides from the wheel as soon as somebody presses. Otherwise a button could slip away from under
 * the pointer between press and release, and the press would be lost.
 */
private fun Modifier.stopsWhenPressed(scroll: ScrollState) = pointerInput(scroll) {
    coroutineScope {
        awaitPointerEventScope {
            while (true) {
                // The page hears of the press before the button does.
                if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) {
                    launch { scroll.stopScroll(MutatePriority.UserInput) }
                }
            }
        }
    }
}
