package com.cucer.bank

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/** Draws the real screens without a window and leaves the pictures in build/screenshots. */
class ScreenshotTest {
    private fun shoot(name: String, width: Int, height: Int, density: Float, setup: BankState.() -> Unit = {}) {
        val state = BankState(LocalDate(2026, 12, 26)).apply(setup)
        println("$name: ${verdict(state.outlook, state.amount, state.day, state.risk, state.betterDay)}")
        val scene = ImageComposeScene(width, height, Density(density)) { App(state, animate = false) }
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
    @Test fun everything() = shoot("everything", 780, 4400, 2f) { tryDay(betterDay!!); commit() }
}
