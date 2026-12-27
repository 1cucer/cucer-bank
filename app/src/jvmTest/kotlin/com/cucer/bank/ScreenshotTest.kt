package com.cucer.bank

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.cucer.bank.engine.WhatIf
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/** Draws the real screens without a window and leaves the pictures in build/screenshots. */
class ScreenshotTest {
    private fun shoot(name: String, width: Int, height: Int, density: Float, tab: Tab = Tab.Simulate, setup: BankState.() -> Unit = {}) {
        val state = BankState(LocalDate(2026, 12, 26)).apply(setup)
        println("$name: ${verdict(state.outlook, state.amount, state.day, state.risk, state.betterDay)}")
        val scene = ImageComposeScene(width, height, Density(density)) { App(state, animate = false, first = tab) }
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

    @Test fun desktop() = shoot("desktop", 2560, 2000, 2f)
    @Test fun phone() = shoot("phone", 1170, 2532, 3f)
    @Test fun phoneWaiting() = shoot("phone-waiting", 1170, 2532, 3f) { tryDay(betterDay!!) }
    @Test fun phoneConfirming() = shoot("phone-confirming", 1170, 2532, 3f) { commit() }
    @Test fun whatIf() = shoot("what-if", 2560, 2000, 2f) { tryWhatIf(WhatIf(income = -100)) }
    @Test fun balance() = shoot("balance", 2560, 2800, 2f, Tab.Balance)
    @Test fun phoneBalance() = shoot("phone-balance", 780, 4000, 2f, Tab.Balance)
    @Test fun accounts() = shoot("accounts", 2560, 2400, 2f, Tab.Accounts)
    @Test fun phoneAccounts() = shoot("phone-accounts", 780, 4000, 2f, Tab.Accounts) { select(Demo.Reserve) }
    @Test fun activity() = shoot("activity", 2560, 2400, 2f, Tab.Activity) { tryDay(betterDay!!); commit() }
    @Test fun ownStart() = shoot("own-start", 1170, 2532, 3f, Tab.Balance) { showOwn() }
}
