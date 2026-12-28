/*
 * The way to the other products of the House of Cucer and back: which ones there are, which links may be shown, and
 * the red thread that runs from one to the next.
 *
 * Nothing about a person crosses. A link carries one word, the name of the product it was pressed in.
 */
package com.cucer.bank

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.cucer.bank.resources.Res
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A web address of a product. [reach] says for whom it works: "public" for everybody, "local" on this computer only. */
@Serializable
data class Web(val url: String, val reach: String)

/** The scheme with which an installed app is opened, with the same [reach]. */
@Serializable
data class Scheme(val scheme: String, val reach: String)

/** One product of the house. */
@Serializable
data class Product(val id: String, val name: String, val line: String, val web: Web? = null, val app: Scheme? = null)

/**
 * All products of the house, read from `family.json`. That file is a copy of the one the House of Cucer keeps for the
 * whole family, and the only place in this app with their addresses.
 */
@Serializable
data class Family(val version: Int, val products: List<Product>) {
    /**
     * A product on the family line. It can be reached at [app] or [web], in this order, or not at all. The current one
     * [isHere] and needs no link.
     */
    data class Node(val name: String, val line: String, val isHere: Boolean, val app: String? = null, val web: String? = null) {
        /** The first address to try, or null when the name stands without a link. */
        val link: String? get() = app ?: web
    }

    /** The products in their order, each with the addresses that work for the person who looks at them through these [doors]. */
    fun nodes(doors: Doors): List<Node> = products.map { product ->
        fun reaches(reach: String) = reach == PUBLIC || doors.development && reach == LOCAL
        if (product.id == HERE) Node(product.name, product.line, isHere = true)
        else Node(
            product.name, product.line, isHere = false,
            product.app?.takeIf { reaches(it.reach) }?.let { "${it.scheme}://open?from=$HERE" }?.takeIf(doors.opens),
            product.web?.takeIf { reaches(it.reach) }?.let { it.url + (if ('?' in it.url) "&" else "?") + "from=$HERE" },
        )
    }

    /** The product that somebody came [from], or null for anything that is not the name of another product. */
    fun known(from: String?): String? = from?.takeIf { it != HERE && products.any { product -> product.id == it } }

    companion object {
        /** The name of this product in the family. */
        const val HERE = "bank"
        private const val PUBLIC = "public"
        private const val LOCAL = "local"
        private val format = Json { ignoreUnknownKeys = true }

        /** Reads the family from its file. */
        fun fromText(text: String): Family = format.decodeFromString(serializer(), text)

        /**
         * What an [address] says about where somebody came from, or null. Only the exact form `cucerbank://open?from=…`
         * counts. Any app can call this address, so whatever else stands in it is ignored.
         */
        fun fromIn(address: String): String? = ARRIVAL.matchEntire(address)?.groupValues?.get(1)

        private val ARRIVAL = Regex("""cucerbank://open/?\?from=([a-z0-9-]{1,40})""")
    }
}

/**
 * What can be opened from here. In a [development] build that includes what runs only on the computer of the makers.
 * [opens] says whether an app for such an address is installed. A device that cannot tell says yes, and the page of the
 * product is opened when the app is not there.
 */
class Doors(val development: Boolean = false, val opens: (String) -> Boolean = { true })

/** The product named in the link that opened this app, until the arrival was shown. The platforms put it here. */
object Arrival {
    var from by mutableStateOf<String?>(null)
        private set

    /** Remembers an [address] with which the system opened the app. */
    fun at(address: String?) { address?.let(Family::fromIn)?.let(::from) }

    /** Remembers the name that stood in the address of a web page. */
    fun from(name: String?) { from = name }

    /** Shown or not worth showing. Either way it happens once. */
    fun done() { from = null }
}

/**
 * The red thread on this screen. The spark comes in from the left edge and lands on the sun, or it leaves from the
 * pressed name towards the right edge.
 */
@Stable
class RedThread {
    /** How far the spark has come on its way, 0 to 1, and the way itself. */
    internal val travelled = Animatable(0f)
    /** Grows while the spark, once landed, goes out in one soft pulse. */
    internal val pulse = Animatable(0f)
    internal var isArriving by mutableStateOf(false)
        private set
    /** True until the spark has landed. The sky waits so long with its futures. */
    var isComing by mutableStateOf(false)
        private set
    /** True once somebody arrived. The sun then comes out of the spark and does not rise. */
    var hasArrived by mutableStateOf(false)
        private set
    internal var leavingFrom by mutableStateOf<Offset?>(null)
        private set
    /** Where the sun stands on the screen, and which part of the screen is red. */
    internal var sun by mutableStateOf<Offset?>(null)
    internal var red by mutableStateOf(Rect.Zero)

    /** Lets the spark in and lands it on the sun. */
    internal suspend fun arrive() {
        isArriving = true
        isComing = true
        hasArrived = true
        try {
            pulse.snapTo(0f)
            travelled.snapTo(0f)
            travelled.animateTo(1f, tween(ARRIVE_MILLIS, easing = CubicBezierEasing(0f, 0f, 0.2f, 1f)))
            isComing = false
            pulse.animateTo(1f, tween(SIGN_MILLIS, easing = LinearOutSlowInEasing))
        } finally {
            isComing = false
            isArriving = false
        }
    }

    /** Sends the spark away from the middle of the pressed name. */
    internal suspend fun leave(from: Offset) {
        leavingFrom = from
        try {
            travelled.snapTo(0f)
            travelled.animateTo(1f, tween(LEAVE_MILLIS, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)))
        } finally {
            leavingFrom = null
        }
    }

    internal companion object {
        // The lengths are the same in every product, so that the way through the family feels like one movement.
        const val LEAVE_MILLIS = 420
        const val ARRIVE_MILLIS = 480
        const val SIGN_MILLIS = 160
        /** The height at which the thread crosses from one product to the next, as a share of the visible height. */
        const val HEIGHT = 0.62f
    }
}

/** Plays the arrival of somebody who came through a link of the family. With [calm] nothing moves. */
@Composable
internal fun Arrive(thread: RedThread, calm: Boolean) {
    val from = Arrival.from ?: return
    val family = family() ?: return
    // The sun must have found its place first.
    val sun = thread.sun ?: return
    LaunchedEffect(from) {
        // Where the page is scrolled down and the sun is out of sight, there is nothing to land on.
        try { if (!calm && sun.y > 0 && family.known(from) != null) thread.arrive() } finally { Arrival.done() }
    }
}

/** Draws the [thread] over the whole screen while it travels. It takes no touches, so nothing below has to wait. */
@Composable
internal fun ThreadOverlay(thread: RedThread) {
    if (!thread.isArriving && thread.leavingFrom == null) return
    Canvas(Modifier.fillMaxSize()) {
        val start = thread.leavingFrom
        val height = size.height * RedThread.HEIGHT
        val way = Path().apply {
            if (start != null) {
                moveTo(start.x, start.y)
                cubicTo(start.x + (size.width - start.x) * 0.3f, start.y, start.x + (size.width - start.x) * 0.3f, height, start.x + (size.width - start.x) * 0.6f, height)
                lineTo(size.width, height)
            } else {
                val sun = thread.sun ?: return@Canvas
                moveTo(0f, height)
                // Out to the right and back in a bow, because the sun stands close to the edge the spark comes from.
                val bow = maxOf(sun.x * 2, size.width * 0.45f)
                cubicTo(bow, height, bow, sun.y, sun.x, sun.y)
            }
        }
        val measure = PathMeasure().apply { setPath(way, false) }
        val along = measure.length * thread.travelled.value
        val drawn = Path().also { measure.getSegment(0f, along, it, true) }
        val spark = measure.getPosition(along)
        // On red the thread is black and has no glow; everywhere else it is red.
        val red = thread.red
        clipRect(red.left, red.top, red.right, red.bottom) { spark(drawn, spark, Color.Black, 0f, thread.pulse.value) }
        clipRect(red.left, red.top, red.right, red.bottom, ClipOp.Difference) { spark(drawn, spark, FamilyRed, 0.55f, thread.pulse.value) }
    }
}

/** The thread so far and the spark at its end. After the landing both fade, and the spark widens once. */
private fun DrawScope.spark(thread: Path, at: Offset, colour: Color, glow: Float, pulse: Float) {
    drawPath(thread, colour, alpha = 1 - pulse, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    val reach = 24.dp.toPx()
    if (glow > 0) drawCircle(Brush.radialGradient(listOf(colour.copy(alpha = glow), Color.Transparent), at, reach), reach, at, alpha = 1 - pulse)
    drawCircle(colour, 4.dp.toPx() * (1 + 3 * pulse), at, alpha = 1 - pulse)
}

/** The red of the family on black. The red of this app's own sky is a little darker, so that text on it can be read. */
internal val FamilyRed = Color(0xFFFF3B3B)

/** The family from its file, or null for the moment that reading takes. */
@Composable
private fun family(): Family? = produceState<Family?>(null) {
    // A damaged file must cost no more than the family line.
    value = try { Family.fromText(Res.readBytes("files/family.json").decodeToString()) } catch (_: IllegalArgumentException) { null }
}.value

/**
 * The family line: a red thread with one node for each product of the house. The node of this app is filled, and the
 * others lead to their product where there is a way for this person to get there.
 */
@Composable
fun FamilyLine(thread: RedThread, doors: Doors, modifier: Modifier = Modifier) {
    val family = family() ?: return
    val nodes = remember(family) { family.nodes(doors) }
    Column(modifier) {
        Heading("The House of Cucer", say("The family this app belongs to."))
        Column(Modifier.padding(top = 12.dp)) { nodes.forEachIndexed { at, node -> NodeRow(node, thread, isFirst = at == 0, isLast = at == nodes.lastIndex) } }
    }
}

/** One product on the line: its node, its name and what it is. */
@Composable
private fun NodeRow(node: Family.Node, thread: RedThread, isFirst: Boolean, isLast: Boolean) {
    val type = LocalType.current
    val links = LocalUriHandler.current
    val calm = LocalDrawing.current.calm
    val scope = rememberCoroutineScope()
    var middle by remember { mutableStateOf(Offset.Zero) }
    /** Opens the app of the product, or its page when the app is not installed. */
    fun open() {
        for (address in listOfNotNull(node.app, node.web)) try { links.openUri(address); return } catch (_: Exception) {}
    }
    fun press() { if (calm) open() else if (thread.leavingFrom == null) scope.launch { thread.leave(middle); open() } }
    Row(
        Modifier.fillMaxWidth()
            .then(if (node.link == null) Modifier else Modifier.clickable(role = Role.Button, onClickLabel = say("Open {0}", node.name), onClick = ::press))
            .drawBehind {
                val x = 8.dp.toPx()
                drawLine(FamilyRed, Offset(x, if (isFirst) center.y else 0f), Offset(x, if (isLast) center.y else size.height), 2.dp.toPx())
                drawCircle(if (node.isHere) FamilyRed else Palette.Ground, 6.dp.toPx(), Offset(x, center.y))
                if (!node.isHere) drawCircle(FamilyRed, 6.dp.toPx(), Offset(x, center.y), style = Stroke(2.dp.toPx()))
            }
            .heightIn(min = 60.dp),
        Arrangement.Start, Alignment.CenterVertically,
    ) {
        Box(Modifier.width(32.dp).onGloballyPositioned { middle = it.positionInRoot() + Offset(it.size.width / 4f, it.size.height / 2f) })
        Column(Modifier.padding(vertical = 8.dp)) {
            BasicText(node.name, style = type.body().let { if (node.link == null) it else it.copy(textDecoration = TextDecoration.Underline) })
            Small(if (node.isHere) say("You are here.") else say(node.line))
        }
    }
}
