package com.bergod27.day.core

import java.time.Duration
import java.time.Instant
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int

// The globe on News: the most important stories, marked where they happened. A port of modules/news/globe.js,
// down to its measures, which are in dp here.

/** The stories of the last [hours] that say where they happened, most important first: the front page's, then the rest. */
fun News.placed(hours: Int, now: Instant): List<Story> {
    val since = now - Duration.ofHours(hours.toLong())
    val recent = stories.filter { it.published == null || it.published >= since }
    return (top.filter { it in recent } + recent.filter { it !in top }).filter { it.place != null }.take(30)
}

fun aboutPlaced(count: Int): String =
    "The ${if (count == 1) "top story" else "$count top stories"} that name a place. Read from the headline, so a pin can be off."

/** What draws the lines: the screen, or a test that writes them down. */
interface Pen {
    fun moveTo(x: Float, y: Float)
    fun lineTo(x: Float, y: Float)
    fun close()
}

private const val RAD = PI / 180

/** A point of the ball with radius 1: x to the right, y up and z to the front of a globe that shows 0° N, 0° E. */
private fun ball(lat: Double, lon: Double) = cos(lat * RAD).let { doubleArrayOf(it * sin(lon * RAD), sin(lat * RAD), it * cos(lon * RAD)) }
private fun wrap(degrees: Double) = ((degrees + 540) % 360 + 360) % 360 - 180

/** What the globe shows: the place in its middle, and how near that is. */
data class Camera(val lat: Double, val lon: Double, val zoom: Double) {
    /** The ground follows a finger that moved this far over a globe of this [radius]. */
    fun turned(dx: Double, dy: Double, radius: Double): Camera {
        val step = 1 / radius / RAD
        return copy(lat = tilt(lat + dy * step), lon = wrap(lon - dx * step / max(0.35, cos(lat * RAD))))
    }

    fun zoomed(by: Double): Camera = copy(zoom = near(zoom * by))

    fun over(place: Place, zoom: Double): Camera = Camera(tilt(place.lat), place.lon, near(zoom))

    /** On the way to [goal], with [t] going from 0 to 1. A long way pulls back a little, so the eye can follow. */
    fun toward(goal: Camera, t: Double): Camera {
        val turn = wrap(goal.lon - lon)
        val dip = if (min(zoom, goal.zoom) > 1.2) min(0.45, hypot(turn, goal.lat - lat) / 300) else 0.0
        val eased = if (t < 0.5) 4 * t.pow(3) else 1 - (2 - 2 * t).pow(3) / 2
        return Camera(lat + (goal.lat - lat) * eased, wrap(lon + turn * eased), exp(ln(zoom) + ln(goal.zoom / zoom) * eased) * (1 - dip * sin(PI * eased)))
    }

    companion object {
        /** All of it, with Europe and Africa in front. */
        val WHOLE = Camera(25.0, 5.0, 1.0)

        /** How near a story is shown at least. */
        const val STORY = 2.4

        private fun tilt(lat: Double) = lat.coerceIn(-80.0, 80.0)
        private fun near(zoom: Double) = zoom.coerceIn(0.9, 12.0)
    }
}

/** A part of the stage, from its left top to its right bottom corner. */
class Area(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    internal fun touches(o: Area) = right >= o.left && left <= o.right && bottom >= o.top && top <= o.bottom
}

/** The globe in the middle of the [free] part of a stage, with [x] and [y] as its middle. */
class GlobeView(free: Area, private val camera: Camera) {
    val x: Double = (free.left + free.right) / 2
    val y: Double = (free.top + free.bottom) / 2
    val radius: Double = min(free.right - free.left, free.bottom - free.top) * 0.46 * camera.zoom

    private val cosLon = cos(camera.lon * RAD)
    private val sinLon = sin(camera.lon * RAD)
    private val cosLat = cos(camera.lat * RAD)
    private val sinLat = sin(camera.lat * RAD)

    /** Turns points to the front, three numbers for each. */
    internal fun turn(from: FloatArray, to: FloatArray) {
        for (i in from.indices step 3) {
            val x = from[i]
            val z = from[i + 2]
            val depth = z * cosLon + x * sinLon
            to[i] = (x * cosLon - z * sinLon).toFloat()
            to[i + 1] = (from[i + 1] * cosLat - depth * sinLat).toFloat()
            to[i + 2] = (from[i + 1] * sinLat + depth * cosLat).toFloat()
        }
    }

    private fun turned(p: DoubleArray): DoubleArray {
        val depth = p[2] * cosLon + p[0] * sinLon
        return doubleArrayOf(p[0] * cosLon - p[2] * sinLon, p[1] * cosLat - depth * sinLat, p[1] * sinLat + depth * cosLat)
    }

    internal fun x(of: Number) = (x + of.toDouble() * radius)
    internal fun y(of: Number) = (y - of.toDouble() * radius)

    /** The lines of latitude and longitude, closer together near the ground. */
    fun grid(pen: Pen) {
        for (line in if (camera.zoom > 4) FINE_GRID else GRID) {
            var drawing = false
            for (point in line) {
                val (px, py, pz) = turned(point)
                if (pz >= 0) if (drawing) pen.lineTo(x(px).toFloat(), y(py).toFloat()) else pen.moveTo(x(px).toFloat(), y(py).toFloat())
                drawing = pz >= 0
            }
        }
    }

    /** From where a story happened to another place that it names, lifted off the ground. */
    fun link(from: Place, to: Place, pen: Pen) {
        val a = ball(from.lat, from.lon)
        val b = ball(to.lat, to.lon)
        val angle = acos((a[0] * b[0] + a[1] * b[1] + a[2] * b[2]).coerceIn(-1.0, 1.0))
        if (angle < 0.001) return
        var drawing = false
        for (step in 0..48) {
            val t = step / 48.0
            val f = sin((1 - t) * angle) / sin(angle)
            val g = sin(t * angle) / sin(angle)
            val high = 1 + 0.18 * angle * sin(PI * t)
            val (px, py, pz) = turned(DoubleArray(3) { (a[it] * f + b[it] * g) * high })
            val seen = pz >= 0 || hypot(px, py) >= 1
            if (seen) if (drawing) pen.lineTo(x(px).toFloat(), y(py).toFloat()) else pen.moveTo(x(px).toFloat(), y(py).toFloat())
            drawing = seen
        }
    }

    /** Where a place is on the stage; null on the far side. */
    fun find(place: Place): Pair<Double, Double>? = seen(place, 0.0)
    private fun seen(place: Place, least: Double) = turned(ball(place.lat, place.lon)).let { (px, py, pz) -> if (pz > least) x(px) to y(py) else null }

    /** The marks for [stories]. Two that would touch become one; going nearer parts them. The [chosen] story's is the first. */
    fun pins(stories: List<Story>, chosen: Story?): List<Pin> {
        val pins = mutableListOf<Pin>()
        for (here in stories.filter { it.place != null }.groupBy { it.place!!.lat to it.place.lon }.values.sortedByDescending { chosen in it }) {
            val place = here[0].place!!
            val (px, py) = seen(place, 0.05) ?: continue
            val near = pins.find { hypot(it.x - px, it.y - py) < 17 }
            if (near != null) near.add(here) else pins += Pin(place, px, py, chosen in here).also { it.add(here) }
        }
        return pins
    }

    private companion object {
        fun lines(every: Int) = (-180 until 180 step every).map { lon -> (0..90).map { ball(-75 + 150 * it / 90.0, lon.toDouble()) } } +
            (-75..75 step every).map { lat -> (0..90).map { ball(lat.toDouble(), -180 + 360 * it / 90.0) } }
        val GRID by lazy { lines(15) }
        val FINE_GRID by lazy { lines(5) }
    }
}

/** A mark on the globe, for all the stories at that spot. */
class Pin internal constructor(val place: Place, val x: Double, val y: Double, val chosen: Boolean) {
    private val held = mutableListOf<Story>()
    internal fun add(stories: List<Story>) { held += stories }

    val stories: List<Story> get() = held
    val radius: Double get() = if (held.size > 1) 9.0 else 4 + min(3.0, (held[0].sources - 1) * 0.8)

    /** A tap shows its first story, and the next one with each tap after that. */
    fun next(chosen: Story?): Story = held[(held.indexOf(chosen) + 1) % held.size]
}

/** The pin that a finger at [x], [y] means. */
fun List<Pin>.at(x: Double, y: Double): Pin? = map { it to hypot(it.x - x, it.y - y) }.filter { (pin, far) -> far < pin.radius + 22 }.minByOrNull { it.second }?.first

/** A pin's name: its left end and its middle line. */
class PinLabel(val pin: Pin, val x: Double, val y: Double)

/** Names for as many [pins] as there is room for without touching anything, the chosen one in any case. [width]: of a pin's name. */
fun labels(pins: List<Pin>, stage: Double, covered: List<Area>, width: (Pin) -> Double): List<PinLabel> {
    val taken = pins.mapTo(covered.toMutableList()) { Area(it.x - it.radius, it.y - it.radius, it.x + it.radius, it.y + it.radius) }
    return pins.mapNotNull { pin ->
        val wide = width(pin)
        val gap = pin.radius + if (pin.chosen) 12 else 5
        fun box(at: Pair<Double, Double>) = Area(at.first - 2, at.second - 8, at.first + wide + 2, at.second + 8)
        val spots = listOf(pin.x + gap to pin.y, pin.x - gap - wide to pin.y, pin.x - wide / 2 to pin.y - gap - 7, pin.x - wide / 2 to pin.y + gap + 7)
        val spot = spots.find { at -> box(at).let { box -> box.left > 4 && box.right < stage - 4 && taken.none(box::touches) } } ?: spots[0].takeIf { pin.chosen }
        spot?.let { taken += box(it); PinLabel(pin, it.first, it.second) }
    }
}

// ---------------------------------------------------------------- the map

/** A line on the ball. [edge]: which of its points are on the map's edge, which is no coast. [turned] is for drawing. */
private class Outline(val points: FloatArray, val edge: BooleanArray, val border: Boolean) { val turned = FloatArray(points.size) }

/** The countries, from the website's own map (modules/news/world.json). */
class WorldMap private constructor(private val outlines: List<Outline>, private val countries: List<IntArray>) {
    private lateinit var view: GlobeView
    private var fine = 0.0   // steps under a pixel are left out: nobody sees them

    /** Everything below is drawn as [view] shows it. */
    fun turnTo(view: GlobeView) {
        this.view = view
        fine = 0.8 / view.radius
        for (outline in outlines) view.turn(outline.points, outline.turned)
    }

    /** The ground, to be filled. Points on the far side slide out to the rim, which closes each shape along it. */
    fun land(pen: Pen) {
        for (ring in countries) {
            if (ring.none { n -> outline(n).turned.let { p -> (2 until p.size step 3).any { p[it] > 0 } } }) continue
            var lastX = 9.0
            var lastY = 9.0
            var first = true
            for (n in ring) {
                val p = outline(n).turned
                for (k in if (n < 0) p.size - 3 downTo 0 step 3 else 0 until p.size step 3) {
                    var px = p[k].toDouble()
                    var py = p[k + 1].toDouble()
                    if (p[k + 2] < 0) sqrt(px * px + py * py).let { if (it > 0) { px /= it; py /= it } }
                    if (abs(px - lastX) < fine && abs(py - lastY) < fine) continue
                    lastX = px
                    lastY = py
                    if (first) pen.moveTo(view.x(px).toFloat(), view.y(py).toFloat()) else pen.lineTo(view.x(px).toFloat(), view.y(py).toFloat())
                    first = false
                }
            }
            pen.close()
        }
    }

    fun borders(pen: Pen) = lines(pen, border = true)
    fun coasts(pen: Pen) = lines(pen, border = false)

    private fun lines(pen: Pen, border: Boolean) {
        for (outline in outlines) {
            if (outline.border != border) continue
            val p = outline.turned
            var drawing = false
            var last = 0
            for (i in p.indices step 3) {
                if (p[i + 2] < 0) { drawing = false; continue }
                val edge = outline.edge[i / 3]
                if (drawing && !edge && i + 3 < p.size && abs(p[i] - p[last]) < fine && abs(p[i + 1] - p[last + 1]) < fine) continue
                last = i
                if (drawing && !(edge && outline.edge[i / 3 - 1])) pen.lineTo(view.x(p[i]).toFloat(), view.y(p[i + 1]).toFloat()) else pen.moveTo(view.x(p[i]).toFloat(), view.y(p[i + 1]).toFloat())
                drawing = true
            }
        }
    }

    /** In world.json the outline ~n is outline n the other way round. */
    private fun outline(n: Int) = outlines[if (n < 0) n.inv() else n]

    companion object {
        fun load(): WorldMap {
            val doc = parseObject(resource("/world.json"))!!
            val scale = doc.int("scale")!!.toDouble()
            val countries = doc.objects("countries").flatMap { country -> (country["rings"] as JsonArray).map(::numbers) }
            val uses = countries.flatMap { ring -> ring.map { if (it < 0) it.inv() else it } }.groupingBy { it }.eachCount()
            val outlines = (doc["arcs"] as JsonArray).mapIndexed { n, arc ->
                val steps = numbers(arc)
                val points = FloatArray(steps.size / 2 * 3)
                val edge = BooleanArray(steps.size / 2)
                var lon = 0
                var lat = 0
                for (k in edge.indices) {
                    lon += steps[2 * k]
                    lat += steps[2 * k + 1]
                    ball(lat / scale, lon / scale).forEachIndexed { i, value -> points[3 * k + i] = value.toFloat() }
                    edge[k] = abs(lon / scale) > 179.95 || lat / scale < -89.9
                }
                Outline(points, edge, border = (uses[n] ?: 0) > 1)
            }
            return WorldMap(outlines, countries)
        }
        private fun numbers(list: JsonElement) = (list as JsonArray).let { IntArray(it.size) { i -> (it[i] as JsonPrimitive).int } }
    }
}
