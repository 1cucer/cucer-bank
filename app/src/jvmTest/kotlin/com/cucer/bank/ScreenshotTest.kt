package com.cucer.bank

import com.cucer.bank.engine.Demo
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.cucer.bank.engine.Goal
import com.cucer.bank.engine.WhatIf
import com.cucer.bank.engine.euros
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/**
 * Draws the real screens without a window and leaves the pictures in build/screenshots.
 *
 * It checks nothing by itself except that every screen can be drawn. The pictures are for people to look at.
 * They show invented figures only.
 */
class ScreenshotTest {
    /** Draws the app at this size in pixels, after [setup] has brought it to the moment that is wanted. */
    private fun shoot(name: String, width: Int, height: Int, density: Float, tab: Tab = Tab.Simulate, setup: BankState.() -> Unit = {}) {
        val state = BankState(LocalDate(2026, 12, 28)).apply(setup)
        println("$name: ${verdict(state.outlook, state.amount, state.day, state.risk, state.betterDay)}")
        val scene = ImageComposeScene(width, height, Density(density)) { App(state, Drawing(calm = true), first = tab) }
        try {
            var image = scene.render(0)
            // Fonts load in the background: give them a few frames.
            for (frame in 1..20) { Thread.sleep(10); image = scene.render(frame * 50_000_000L) }
            val file = File("build/screenshots/$name.png").apply { parentFile.mkdirs() }
            file.writeBytes(image.encodeToData()!!.bytes)
            assertTrue(file.length() > 5_000)
        } finally {
            scene.close()
        }
    }

    /** Brings in the invented statement and takes over what it teaches. */
    private fun BankState.learnFromTheDemo() { read(Demo.statement(today).encodeToByteArray()); acceptStatement(balance); learn() }

    @Test fun today() = shoot("today", 2560, 2200, 2f, Tab.Today) { commit(); commit(); addGoal(Goal("Summer in Portugal", 3000.euros, LocalDate(2027, 6, 26))) }
    @Test fun ask() = shoot("ask", 2560, 1900, 2f, Tab.Ask) {}
    @Test fun phoneAsk() = shoot("phone-ask", 1170, 3200, 3f, Tab.Ask) {}
    @Test fun phoneToday() = shoot("phone-today", 1170, 5200, 3f, Tab.Today) { commit(); commit(); addGoal(Goal("Summer in Portugal", 3000.euros, LocalDate(2027, 6, 26))) }
    @Test fun habits() = shoot("habits", 2560, 3000, 2f, Tab.Habits) { learnFromTheDemo() }
    @Test fun phoneHabits() = shoot("phone-habits", 1170, 6800, 3f, Tab.Habits) { learnFromTheDemo() }
    @Test fun parts() = shoot("parts", 2560, 2200, 2f) { tryParts(3) }
    @Test fun desktop() = shoot("desktop", 2560, 2000, 2f)
    @Test fun phone() = shoot("phone", 1170, 2532, 3f)
    @Test fun phoneWaiting() = shoot("phone-waiting", 1170, 2532, 3f) { tryDay(betterDay!!) }
    @Test fun phoneConfirming() = shoot("phone-confirming", 1170, 2532, 3f) { commit() }
    @Test fun riskOffice() = shoot("risk-office", 2560, 3200, 2f)
    @Test fun phoneRiskOffice() = shoot("phone-risk-office", 1170, 8000, 3f)
    @Test fun whatIf() = shoot("what-if", 2560, 2000, 2f) { tryWhatIf(WhatIf(income = -100)) }
    @Test fun balance() = shoot("balance", 2560, 2800, 2f, Tab.Month)
    @Test fun phoneBalance() = shoot("phone-balance", 780, 4000, 2f, Tab.Month)
    @Test fun accounts() = shoot("accounts", 2560, 2400, 2f, Tab.Accounts)
    @Test fun phoneAccounts() = shoot("phone-accounts", 780, 4000, 2f, Tab.Accounts) { select(Demo.Reserve) }
    @Test fun activity() = shoot("activity", 2560, 2400, 2f, Tab.Activity) { tryDay(betterDay!!); commit() }
    @Test fun first() = shoot("first", 2560, 1800, 2f, Tab.Today)
    @Test fun phoneFirst() = shoot("phone-first", 1170, 2532, 3f, Tab.Today)
    @Test fun phoneBegin() = shoot("phone-begin", 1170, 3000, 3f, Tab.Today) { showOwn() }
    @Test fun more() = shoot("phone-more", 1170, 6400, 3f, Tab.More)
    @Test fun goals() = shoot("goals", 2560, 1800, 2f, Tab.Goals) { addGoal(Goal("Summer in Portugal", 3000.euros, LocalDate(2027, 6, 26))) }
    /** The longest words are German, so they show first where a line is too narrow. */
    @Test fun otherLanguages() = try {
        for (language in listOf(Language.German, Language.Romanian)) {
            Speech.language = language
            val name = language.name.lowercase()
            shoot("$name-phone", 1170, 2900, 3f, Tab.Today) { commit(); commit() }
            shoot("$name-phone-pay", 1170, 2900, 3f, Tab.Simulate)
            shoot("$name-phone-more", 1170, 3000, 3f, Tab.More)
            shoot("$name-phone-month", 1170, 4600, 3f, Tab.Month)
            shoot("$name-habits", 2560, 3000, 2f, Tab.Habits) { learnFromTheDemo() }
        }
    } finally {
        Speech.language = Language.English
    }

    @Test fun ownStart() = shoot("own-start", 1170, 2532, 3f, Tab.Month) { showOwn() }
}
