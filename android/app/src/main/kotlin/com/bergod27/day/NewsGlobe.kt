package com.bergod27.day

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bergod27.day.core.Area
import com.bergod27.day.core.Camera
import com.bergod27.day.core.GlobeView
import com.bergod27.day.core.News
import com.bergod27.day.core.Pen
import com.bergod27.day.core.Pin
import com.bergod27.day.core.Story
import com.bergod27.day.core.WorldMap
import com.bergod27.day.core.aboutPlaced
import com.bergod27.day.core.ago
import com.bergod27.day.core.at
import com.bergod27.day.core.labels
import com.bergod27.day.core.placed
import java.time.Instant
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

private val SPANS = listOf(6, 24, 48)

/** Read once, away from the screen's thread, when a globe first needs it. */
private val MAP = CoroutineScope(Dispatchers.Default).async(start = CoroutineStart.LAZY) { WorldMap.load() }

/** What the globe on News shows, for as long as its tab is open. */
@Stable
class GlobeState(private val scope: CoroutineScope, find: (hours: Int) -> List<Story>) {
    /** Stories from this many hours. */
    var hours by mutableIntStateOf(SPANS.last())

    /** Most important first. */
    var stories by mutableStateOf(find(hours))
        private set
    var chosen by mutableStateOf(stories.firstOrNull())
        private set
    var camera by mutableStateOf(chosen?.place?.let { Camera.WHOLE.over(it, 1.0) } ?: Camera.WHOLE)
        private set
    var map by mutableStateOf<WorldMap?>(null)
        private set
    private var flight: Job? = null

    init { scope.launch(start = CoroutineStart.UNDISPATCHED) { map = MAP.await() } }

    /** The chosen story stays while it is among the new ones. */
    fun show(new: List<Story>) {
        stories = new
        val still = new.find { it.id == chosen?.id }
        chosen = still ?: new.firstOrNull()
        if (still == null) chosen?.place?.let { fly(camera.over(it, camera.zoom)) }
    }

    fun pick(story: Story, zoom: Double = max(camera.zoom, Camera.STORY)) {
        chosen = story
        story.place?.let { fly(camera.over(it, zoom)) }
    }

    fun step(by: Int) = pick(stories[(stories.indexOf(chosen) + by).mod(stories.size)])

    fun turn(dx: Double, dy: Double, radius: Double) { camera = camera.turned(dx, dy, radius) }
    fun whole() = fly(camera.copy(zoom = 1.0))
    fun zoom(by: Double) {
        hold()
        camera = camera.zoomed(by)
    }

    /** Stays where it is. */
    fun hold() { flight?.cancel() }

    private fun fly(goal: Camera) {
        hold()
        val from = camera
        flight = scope.launch { animate(0f, 1f, animationSpec = tween(800, easing = LinearEasing)) { t, _ -> camera = from.toward(goal, t.toDouble()) } }
    }
}

@Composable
fun rememberGlobe(news: News, now: Instant): GlobeState {
    val scope = rememberCoroutineScope()
    val globe = remember { GlobeState(scope) { news.placed(it, now) } }
    LaunchedEffect(news, now, globe.hours) { globe.show(news.placed(globe.hours, now)) }
    return globe
}

/** The globe, and the list of its stories. [onPick]: from the list. */
fun LazyListScope.globePage(globe: GlobeState, now: Instant, width: PageWidth, onPick: (Story) -> Unit) {
    item("globe") { Stage(globe, now, width.high, Modifier.glassPart(first = true)) }
    item("where") {
        Column(Modifier.fillMaxWidth().glassPart(last = globe.stories.isEmpty()).padding(top = 12.dp, bottom = 8.dp)) {
            Ends({ Text("Where it happened", Modifier.semantics { heading() }, style = Type.h18) }, {
                Segments(SPANS, globe.hours, { "$it h" }, room = 9.dp) { globe.hours = it }
            }, Modifier.padding(start = 16.dp, end = 8.dp), centered = true, between = 8.dp, lineGap = 4.dp)
            if (globe.stories.isNotEmpty()) Text(aboutPlaced(globe.stories.size), Modifier.padding(horizontal = 16.dp).padding(top = 4.dp), color = Tokens.text3, style = Type.s12)
        }
    }
    itemsIndexed(globe.stories, { _, story -> "at ${story.id}" }) { i, story ->
        Box(Modifier.glassPart(last = i == globe.stories.lastIndex).padding(start = 8.dp, end = 8.dp, bottom = if (i == globe.stories.lastIndex) 8.dp else 0.dp)) {
            PlacedStory(i + 1, story, story == globe.chosen, now) { onPick(story) }
        }
    }
}

@Composable
private fun PlacedStory(number: Int, story: Story, chosen: Boolean, now: Instant, onPick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(Tokens.radiusSm).background(if (chosen) Tokens.fill2 else Color.Transparent).selectable(chosen, role = Role.Button, onClick = onPick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        Text("$number", Modifier.widthIn(min = 24.dp), color = Tokens.text3, style = Type.s12.tabular(), textAlign = TextAlign.End)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(story.topic?.color ?: Tokens.text3, 8.dp)
                OneLine(story.place?.full.orEmpty(), Tokens.text2, Type.s12.medium(), Modifier.weight(1f))
                Text(ago(story.published, now), color = Tokens.text3, style = Type.s12.tabular())
            }
            Text(story.lead.title, style = Type.s13.medium().headline())
        }
    }
}

// ---------------------------------------------------------------- the stage

private val STAGE = Color(0xFF0D0E11)

/** Everything on the stage is measured in dp. */
private fun Density.dp(px: Number): Double = px.toDouble() / density

/** Where the globe goes on the stage, and where no names can go. */
private class Parts {
    var free by mutableStateOf(Area(0.0, 0.0, 0.0, 0.0))
    var covered by mutableStateOf(emptyList<Area>())
}

/** The globe with the chosen story in front of it. [high]: what the bars leave of the screen. */
@Composable
private fun Stage(globe: GlobeState, now: Instant, high: Dp, modifier: Modifier) {
    val parts = remember { Parts() }
    Layout({
        FontScaleAtMost(1.3f) { Ball(globe, parts) }
        Column(Modifier.background(Tokens.surface1.copy(alpha = 0.9f), Tokens.pill).border(1.dp, Tokens.glassBorder, Tokens.pill)) {
            IconButton(Icon.PLUS, "Zoom in", { globe.zoom(1.5) }, color = Tokens.text2)
            IconButton(Icon.MINUS, "Zoom out", { globe.zoom(1 / 1.5) }, color = Tokens.text2)
            IconButton(Icon.GLOBE, "Show the whole globe", { globe.whole() }, color = Tokens.text2)
        }
        globe.chosen.let {
            if (it != null) StoryCard(globe, it, now)
            else Text("No story from the last ${globe.hours} hours names a place.", Modifier.onGlobe().padding(horizontal = 16.dp, vertical = 12.dp), color = Tokens.text2, style = Type.s13)
        }
    }, modifier.background(STAGE)) { (ball, buttons, front), constraints ->
        val width = constraints.maxWidth
        val margin = 12.dp.roundToPx()
        val controls = buttons.measure(Constraints())
        val words = front.measure(Constraints(maxWidth = min(width - 2 * margin, 360.dp.roundToPx())))
        val room = words.height + 2 * margin
        val height = if (width >= WIDE.roundToPx()) maxOf(min(560.dp.roundToPx(), max(220.dp.roundToPx(), high.roundToPx())), room)
        else max(min((width * 1.12f).toInt(), 560.dp.roundToPx()), room + (width * 0.45f).toInt())
        val stage = ball.measure(Constraints.fixed(width, height))

        fun area(left: Int, top: Int, right: Int, bottom: Int) = Area(dp(left), dp(top), dp(right), dp(bottom))
        val top = height - margin - words.height
        val end = margin + words.width
        parts.covered = listOf(
            area(width - margin - controls.width, margin, width - margin, margin + controls.height), area(margin, top, end, height - margin),
            area(0, -height, width, 0), area(0, height, width, 2 * height),
        )
        // The globe goes above the card or beside it, where it can be larger.
        parts.free = if (globe.chosen == null) area(0, 0, width, height) else if (min(width, top) >= min(width - end, height)) area(0, 0, width, top) else area(end, 0, width, height)

        layout(width, height) {
            stage.place(0, 0)
            controls.place(width - margin - controls.width, margin)
            if (globe.chosen == null) words.place((width - words.width) / 2, (height - words.height) / 2) else words.place(margin, top)
        }
    }
}

private fun Modifier.onGlobe() = clip(Tokens.radiusSm).background(Tokens.surface1.copy(alpha = 0.94f)).border(1.dp, Tokens.glassBorder, Tokens.radiusSm)

@Composable
private fun StoryCard(globe: GlobeState, story: Story, now: Instant) {
    val place = story.place!!   // no story is here without one
    Column(Modifier.fillMaxWidth().onGlobe().padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            FlowRow(Modifier.weight(1f), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                OneLine(place.full, Tokens.text1, Type.s13.semibold())
                Text(place.coordinates, color = Tokens.text3, style = Type.s12.tabular())
            }
            IconButton(Icon.BACK, "Previous story", { globe.step(-1) }, color = Tokens.text2, enabled = globe.stories.size > 1)
            IconButton(Icon.FORWARD, "Next story", { globe.step(1) }, color = Tokens.text2, enabled = globe.stories.size > 1)
        }
        Column(Modifier.fillMaxWidth().opens(story.lead).padding(start = 16.dp, end = 16.dp, bottom = 4.dp), Arrangement.spacedBy(6.dp)) {
            Text(story.lead.title, style = Type.s14.semibold().headline())
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                SourceName(story.lead.source)
                for (part in listOfNotNull(ago(story.published, now).ifEmpty { null }, "${story.sources} sources".takeIf { story.sources > 1 })) {
                    Text("·  $part", color = Tokens.text2, style = Type.s12.tabular())
                }
            }
            if (story.also.isNotEmpty()) Text("Also named: ${story.also.joinToString { it.name }}", color = Tokens.text3, style = Type.s12)
        }
    }
}

// ---------------------------------------------------------------- the globe

// Greys of its own, like a map in a dark room.
private val SEA = Color(0xFF131417)
private val LAND = Color(0xFF2B2C31)
private val COAST = Color.White.copy(alpha = 0.34f)
private val BORDER = Color.White.copy(alpha = 0.13f)
private val GRID = Color.White.copy(alpha = 0.055f)
private val LIMB = Color.White.copy(alpha = 0.22f)
private val LINK = Color.White.copy(alpha = 0.6f)
private val PIN = Color(0xFFE9E9EE)
private val HALO = Color(13, 14, 17, 217)

@Composable
private fun Ball(globe: GlobeState, parts: Parts) {
    val path = remember { Path() }
    val pen = remember { PathPen(path) }
    val texts = rememberTextMeasurer(cacheSize = 64)
    val count = globe.stories.size
    // In a layer of its own that keeps its picture, so a page that only scrolls does not draw the map again.
    Canvas(
        Modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).touches(globe, parts).semantics {
            role = Role.Image
            contentDescription = "Globe with $count ${if (count == 1) "story" else "stories"}. The list below has the same."
        },
    ) {
        val view = GlobeView(parts.free, globe.camera)
        val chosen = globe.chosen
        val pins = view.pins(globe.stories, chosen)
        scale(density, density, Offset.Zero) {
            ground(view, globe.map, path, pen)
            if (chosen != null) links(view, chosen, path, pen)
            for (pin in pins.asReversed()) mark(pin, path)   // the chosen one last, on top
        }
        words(pins, texts, parts.covered)
    }
}

private class PathPen(private val path: Path) : Pen {
    override fun moveTo(x: Float, y: Float) = path.moveTo(x, y)
    override fun lineTo(x: Float, y: Float) = path.lineTo(x, y)
    override fun close() = path.close()
}

/** With the kind of corners that is quickest to draw, for thousands of points. */
private fun DrawScope.line(path: Path, color: Color, width: Float, effect: PathEffect? = null, lines: () -> Unit) {
    path.rewind()
    lines()
    drawPath(path, color, style = Stroke(width, join = StrokeJoin.Bevel, pathEffect = effect))
}

private fun DrawScope.ground(view: GlobeView, map: WorldMap?, path: Path, pen: Pen) {
    val middle = Offset(view.x.toFloat(), view.y.toFloat())
    val radius = view.radius.toFloat()
    drawCircle(SEA, radius, middle)
    line(path, GRID, 1f) { view.grid(pen) }
    if (map != null) {
        map.turnTo(view)
        path.rewind()
        map.land(pen)
        drawPath(path, LAND)
        line(path, BORDER, 1f) { map.borders(pen) }
        line(path, COAST, 0.9f) { map.coasts(pen) }
    }
    drawCircle(LIMB, radius, middle, style = Stroke(1f))
}

/** From the story's place to the others that its headline names. */
private fun DrawScope.links(view: GlobeView, story: Story, path: Path, pen: Pen) {
    val from = story.place ?: return
    for (to in story.also) {
        line(path, LINK, 1.25f, PathEffect.dashPathEffect(floatArrayOf(4f, 4f))) { view.link(from, to, pen) }
        view.find(to)?.let { (x, y) -> drawCircle(LINK, 3.5f, Offset(x.toFloat(), y.toFloat()), style = Stroke(1.25f)) }
    }
}

private fun DrawScope.mark(pin: Pin, path: Path) {
    val at = Offset(pin.x.toFloat(), pin.y.toFloat())
    drawCircle(if (pin.chosen) Tokens.accent else PIN, pin.radius.toFloat(), at)
    drawCircle(HALO, pin.radius.toFloat(), at, style = Stroke(1.5f))
    if (pin.chosen) line(path, Tokens.accent, 1.5f) {
        val far = pin.radius.toFloat() + 6
        for ((i, j) in listOf(-1 to -1, 1 to -1, 1 to 1, -1 to 1)) {
            path.moveTo(at.x + i * far, at.y + j * (far - 5))
            path.lineTo(at.x + i * far, at.y + j * far)
            path.lineTo(at.x + i * (far - 5), at.y + j * far)
        }
    }
}

/** How many stories a pin holds, and the names of the places. */
private fun DrawScope.words(pins: List<Pin>, texts: TextMeasurer, covered: List<Area>) {
    val number = Type.s12.semibold().copy(fontSize = 11.sp)
    for (pin in pins.asReversed()) if (pin.stories.size > 1) {
        val text = texts.measure("${pin.stories.size}", number)
        drawText(text, SEA, Offset(pin.x.dp.toPx() - text.size.width / 2f, pin.y.dp.toPx() - text.size.height / 2f))
    }
    fun name(pin: Pin) = texts.measure(pin.place.name, if (pin.chosen) Type.s12.semibold() else Type.s12.medium())
    for (label in labels(pins, dp(size.width), covered) { dp(name(it).size.width) }) {
        val text = name(label.pin)
        val at = Offset(label.x.dp.toPx(), label.y.dp.toPx() - text.size.height / 2f)
        drawText(text, HALO, at, drawStyle = Stroke(3.dp.toPx(), join = StrokeJoin.Round))
        drawText(text, if (label.pin.chosen) Color.White else Tokens.eventMeta, at, drawStyle = Fill)
    }
}

/** Sideways turns the globe, two fingers zoom, a tap picks a pin and a double tap goes nearer. Up and down is left to the page. */
private fun Modifier.touches(globe: GlobeState, parts: Parts): Modifier = pointerInput(globe, parts) {
    var tapped = 0L   // when, beside the pins
    awaitEachGesture {
        awaitFirstDown()
        globe.hold()
        var turning = false
        var way = Offset.Zero
        while (true) {
            val event = awaitPointerEvent()
            val fingers = event.changes.filter { it.pressed }
            if (fingers.isEmpty()) {
                val finger = event.changes[0]
                if (turning || way.getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                val pin = GlobeView(parts.free, globe.camera).pins(globe.stories, globe.chosen).at(dp(finger.position.x), dp(finger.position.y))
                if (pin != null) globe.pick(pin.next(globe.chosen), globe.camera.zoom)
                else if (finger.uptimeMillis - tapped < viewConfiguration.doubleTapTimeoutMillis) globe.zoom(1.6)
                tapped = if (pin == null) finger.uptimeMillis else 0
                return@awaitEachGesture
            }
            if (fingers.size > 1) {
                turning = true
                globe.zoom(event.calculateZoom().toDouble())
                fingers.forEach { it.consume() }
                continue
            }
            val step = fingers[0].positionChange()
            way += step
            turning = turning || abs(way.x) > viewConfiguration.touchSlop && abs(way.x) > abs(way.y)
            if (turning) {
                globe.turn(dp(step.x), dp(step.y), GlobeView(parts.free, globe.camera).radius)
                fingers[0].consume()
            } else if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.isConsumed }) return@awaitEachGesture   // the page scrolls
        }
    }
}
