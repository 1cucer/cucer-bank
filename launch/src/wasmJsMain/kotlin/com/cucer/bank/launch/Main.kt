/*
 * What the first page asks of the engine. Only numbers cross over to JavaScript, and every answer is worked out here, by
 * the same code as in the app.
 */
@file:OptIn(ExperimentalWasmJsInterop::class, ExperimentalJsExport::class)

package com.cucer.bank.launch

import com.cucer.bank.engine.Cents
import com.cucer.bank.engine.Demo
import com.cucer.bank.engine.Outlook
import com.cucer.bank.engine.Walks
import kotlin.js.ExperimentalJsExport
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny
import kotlin.js.JsExport
import kotlinx.datetime.LocalDate

/** A typed array of the browser, which the graphics card reads directly. */
external class Float32Array(size: Int) : JsAny

private fun put(array: Float32Array, at: Int, value: Float): Unit = js("{ array[at] = value }")

/** The futures of the demo's everyday account, as the app itself opens with them on the same day. See [begin]. */
private lateinit var outlook: Outlook

private fun simulate(today: LocalDate): Outlook {
    val bank = Demo.bank(today)
    val plan = bank.expected(Demo.Principal)
    return Outlook(Walks.simulate(today, plan.recurring, plan.spending), bank.likelyBalance(Demo.Principal), plan.scheduled)
}

/** Tells the page that the engine is ready. */
private fun announce(): Unit = js("{ window.engineReady = true; window.dispatchEvent(new Event('engine')) }")

fun main() = announce()

/** Simulates everything from this date on. It must be called before the questions below. */
@JsExport
fun begin(year: Int, month: Int, day: Int) { outlook = simulate(LocalDate(year, month, day)) }

/** How many futures there are. */
@JsExport
fun count(): Int = outlook.count

/** How many days they cover. */
@JsExport
fun days(): Int = outlook.days

/** The last day a payment can be judged on, because a full month must follow it. */
@JsExport
fun lastDay(): Int = outlook.lastDay

/** The balance of every future on every day in euros, one future after the other. */
@JsExport
fun balances(): Float32Array {
    val width = outlook.days + 1
    val all = Float32Array(outlook.count * width)
    for (future in 0 until outlook.count) {
        for (day in 0 until width) put(all, future * width + day, outlook.balance(future, day).value / 100f)
    }
    return all
}

/** The low, the middle and the high edge of 9 in 10 futures in euros, day after day. */
@JsExport
fun bands(): Float32Array {
    val all = Float32Array(3 * (outlook.days + 1))
    for (day in 0..outlook.days) {
        val band = outlook.band(day)
        listOf(band.low, band.middle, band.high).forEachIndexed { line, amount -> put(all, 3 * day + line, amount.value / 100f) }
    }
    return all
}

/** Writes 1 into [into] for every future that goes below zero with this payment and 0 for the others, and counts them. */
@JsExport
fun sinking(euros: Int, day: Int, into: Float32Array): Int {
    val amount = Cents(euros * 100L)
    return (0 until outlook.count).count { future ->
        outlook.sinks(future, amount, day).also { put(into, future, if (it) 1f else 0f) }
    }
}

/** The first day on which the app would call this payment fine, or -1 when there is none in sight. */
@JsExport
fun goodDay(euros: Int): Int = outlook.firstGoodDay(Cents(euros * 100L)) ?: -1

/** What the app calls "Free capital", in whole euros. */
@JsExport
fun free(): Int = (outlook.freeToSpend().value / 100).toInt()
