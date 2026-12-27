/*
 * The frame of the app: which tab is open, what stands above and below it, and how the page adapts to the width
 * of the window. Every platform starts here and shows the same screens.
 */
package com.cucer.bank

import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.background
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cucer.bank.engine.Cents
import kotlin.time.Clock
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.todayIn

/**
 * The six sections of the app, in the order of their buttons. All of them are about the account that is
 * selected, and the sky stays above them on every tab.
 */
enum class Tab { Today, Simulate, Month, Habits, Accounts, Activity }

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
    val lock = remember { Lock(device) }
    // Leaving the app locks it, so that the figures are hidden when somebody else opens it next.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { lock.close() }
    val state = remember { BankState(today(), device.vault) }
    val scope = rememberCoroutineScope()
    val files = remember { device.documents?.let { Files(scope, it) } }
    // An app left open overnight must not go on calling yesterday "today".
    LaunchedEffect(state) { while (true) { delay(CLOCK_CHECK_MILLIS); state.turnTo(today()) } }
    if (lock.isOpen) App(state, files = files, lock = lock)
    else CompositionLocalProvider(LocalType provides loadType()) { LockedScreen(lock) }
}

/**
 * The app around a given [state]. Tests use this one to draw any moment on any date.
 *
 * [animate] turns off the opening animation of the sky, and [first] chooses the tab to start on. Without
 * [files] or [lock], the buttons that need them are not shown.
 */
@Composable
fun App(state: BankState, animate: Boolean = true, first: Tab = Tab.Today, files: Files? = null, lock: Lock? = null) {
    // Saved, so that unlocking the app returns to the tab it was locked on.
    var tab by rememberSaveable { mutableStateOf(first) }
    CompositionLocalProvider(LocalType provides loadType()) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Palette.Ground)) {
            // Two columns need room. Below this width the same content stands in one column, as on a phone.
            val wide = maxWidth >= 900.dp
            val skyHeight = if (wide) (maxHeight * 0.42f).coerceIn(280.dp, 520.dp) else (maxHeight * 0.27f).coerceIn(190.dp, 300.dp)
            Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())) {
                Column(
                    Modifier.fillMaxWidth().background(Palette.Red)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
                ) {
                    Page { Header(state, wide) }
                }
                Sky(state, trying = tab == Tab.Simulate, animate, Modifier.fillMaxWidth().height(skyHeight))
                Page {
                    Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()).selectableGroup(), Arrangement.spacedBy(6.dp)) {
                        for (each in Tab.entries) {
                            Chip(each.name, { tab = each }, selected = each == tab, margin = 14.dp)
                        }
                    }
                    state.notice?.let { Small(it, Modifier.padding(top = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }) }
                    Spacer(Modifier.height(if (wide) 32.dp else 18.dp))
                    when (tab) {
                        Tab.Today -> Columns(wide, { Attention(state) }, { Goals(state) })
                        Tab.Simulate -> Columns(wide, { Payment(state) }, { WhatIfPanel(state) })
                        Tab.Month -> Columns(wide, { MonthlyScale(state) }, { MonthlyItems(state) })
                        Tab.Habits -> Columns(wide, { Statements(state, files) }, { Honesty(state) })
                        Tab.Accounts -> Columns(wide, { Accounts(state); lock?.let { LockSetting(it) } }, { MoveAndOpen(state) })
                        Tab.Activity -> Columns(wide, { ComingUp(state) }, { History(state, files) })
                    }
                    Footer(state)
                }
            }
            // Keeps the clock of a phone readable when the page scrolls under it.
            Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.safeDrawing).background(Palette.Red))
        }
    }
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
 * that is free to spend. The words "Demo, fictional money" stay in sight for as long as the figures are
 * invented.
 */
@Composable
private fun Header(state: BankState, wide: Boolean) {
    val type = LocalType.current
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        BasicText("Cucer Bank", Modifier.semantics { heading() }, type.title(28.sp))
        BasicText(if (state.showsOwn) "Your figures, simulated" else "Demo, fictional money", style = type.body())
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
            BasicText("${state.selected.name} balance", style = type.body())
            BasicText(type.money(state.balance, decimals = true), style = type.title(if (wide) 72.sp else 38.sp))
        }
        Column {
            BasicText("Free to spend", style = type.body())
            BasicText(type.money(state.free), style = type.title(if (wide) 48.sp else 38.sp))
        }
    }
}

/**
 * States under every tab what the simulation is and what it is not. The number of futures and days comes from
 * the simulation itself, so the sentence cannot drift away from what the app does.
 */
@Composable
private fun Footer(state: BankState) {
    val whose = if (state.showsOwn) "A simulation of the figures you gave it. The app keeps them on this device and sends them nowhere."
    else "A demo, not a bank: no real accounts, people or payments."
    Small(
        "$whose “Free to spend” is the largest payment today that keeps the balance above zero in 95% of " +
            "${state.outlook.count} simulated futures, over ${state.outlook.days} days. It is not financial advice.",
        Modifier.padding(top = 40.dp, bottom = 32.dp).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
    )
}
