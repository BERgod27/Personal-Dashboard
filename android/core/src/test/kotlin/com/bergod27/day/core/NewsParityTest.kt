package com.bergod27.day.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double

/** News must say the same as the website's, word for word, and its globe must draw the same (tools/fixtures/news.mjs). */
class NewsParityTest {
    private val web = parseObject(javaClass.getResource("/news.json")!!.readText())!!
    private val docs = web.obj("docs")!!.mapValues { News(it.value as JsonObject) }

    @Test
    fun `every page has the same words in the same order`() {
        for (page in web.objects("pages")) assertWords(page, words(page, docs.getValue(page.text("doc")!!)))
    }

    private fun words(page: JsonObject, news: News): List<String> = buildList {
        val now = Instant.parse(page.text("now"))
        val tab = news.tab(page.text("topic"))
        val source = page.text("source")
        val typed = page.text("typed").orEmpty()
        val open = page.strings("open")
        val all = page.flag("more")
        val wide = page.flag("wide")

        fun name(source: String) = addAll(listOf(initial(source), source))
        fun topic(topic: Topic?) = topic?.let { addAll(listOf("• ${it.id}", it.label)) }
        fun row(headline: Headline, sources: Int = 0, long: Boolean = false, pictured: Boolean = true) {
            name(headline.source)
            if (long) topic(headline.topic)
            addAll(listOf("→ ${headline.link ?: "#"}", headline.title, if (long) headline.summary else "", ago(headline.published, now), if (sources > 1) "$sources sources" else ""))
            if (pictured) headline.picture?.let { add("▣ $it") }
        }
        fun story(story: Story, feature: Boolean, tagged: Boolean) {
            name(story.lead.source)
            if (tagged) topic(story.topic)
            addAll(listOf("→ ${story.lead.link ?: "#"}", story.lead.title, if (feature) story.lead.summary else "", ago(story.lead.published, now)))
            story.lead.picture?.let { add("▣ $it") }
            fun more(headline: Headline) { name(headline.source); addAll(listOf("→ ${headline.link ?: "#"}", headline.title, ago(headline.published, now))) }
            val shown = if (feature && wide) 3 else 2
            val opened = story.id in open && story.related.size > 2
            if (!opened) story.related.take(shown).forEach(::more)
            if (opened) { add("Hide full coverage"); story.coverage.forEach(::more) } else if (story.related.size > shown) add(story.coverageLabel)
        }
        fun latest(topic: Topic?) = news.latest(topic).takeIf { it.isNotEmpty() || topic == null }?.let { list ->
            add(if (topic == null) "Latest" else "Latest in ${topic.label}")
            list.forEach { row(it, pictured = false) }
        }
        fun empty(title: String, text: String) = addAll(listOf(title, text))

        for (each in news.tabs) addAll(listOf(if (each === tab) "*" else "", each.label))
        add("Updated ${ago(news.updated, now)}" + if (page.flag("offline")) " ·" else "")
        if (page.flag("offline")) add("offline snapshot")
        if (news.sources.isNotEmpty()) {
            val failed = news.sources.count { it.problem != null }
            addAll(listOf("${news.sources.size} sources", if (failed > 0) "· $failed failed" else ""))
            for (each in news.sources) addAll(listOf(if (each.name == source) "*" else "", each.problem?.let { "⚠ $it" }.orEmpty(), each.name))
        }

        if (typed.isNotEmpty() || source != null) {
            val list = news.find(typed, source)
            addAll(listOf(found(list.size, typed, source), "Clear"))
            list.forEach { row(it, long = true) }
            if (list.isEmpty()) empty("No headlines match", "Try a different search, or clear it to see everything.")
        } else if (tab === Topic.TOP) {
            val shown = if (all) news.top else news.top.take(TOP_SHOWN)
            addAll(listOf("Top stories", DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK).format(LocalDate.ofInstant(now, ZoneOffset.UTC))))
            shown.forEachIndexed { i, story -> story(story, feature = i == 0, tagged = true) }
            if (shown.isEmpty()) empty("No stories yet", "The feeds have not returned any headlines in the last two days.")
            if (shown.size < news.top.size) add("More top stories")
            for ((topic, stories) in news.sections(shown)) {
                topic(topic)
                add("More ${topic.label}")
                stories.forEach { row(it.lead, sources = it.sources) }
            }
            latest(null)
        } else {
            val stories = news.stories.filter { it.isAbout(tab) }
            val shown = if (all) stories else stories.take(TOPIC_SHOWN)
            topic(tab)
            add(plural(stories.size, "story", "stories"))
            shown.forEachIndexed { i, story -> story(story, feature = i == 0, tagged = false) }
            if (shown.isEmpty()) { empty("No ${tab.label} stories right now", "Nothing from the last two days. Check back later or see the top stories."); add("See top stories") }
            if (shown.size < stories.size) add("Show ${stories.size - shown.size} more")
            latest(tab)
        }
    }

    // ---------------------------------------------------------------- the globe

    @Test
    fun `the globe has the same stories and draws them in the same places`() {
        val map = WorldMap.load()
        for (globe in web.objects("globes")) {
            val news = docs.getValue(globe.text("doc")!!)
            val now = news.updated!!
            val (wide, high, card) = listOf("w", "h", "card").map { globe.number(it)!! }
            val free = Area(0.0, 0.0, wide, if (wide < 620 && card > 0) high - card - 12 else high)
            var hours = 48
            var stories = news.placed(hours, now)
            var chosen = stories.firstOrNull()
            var camera = chosen?.let { Camera.WHOLE.over(it.place!!, zoom = 1.0) } ?: Camera.WHOLE
            var from = camera
            fun pick(story: Story, zoom: Double = maxOf(camera.zoom, Camera.STORY)) { chosen = story; camera = camera.over(story.place!!, zoom) }
            fun step(by: Int) = pick(stories[(stories.indexOf(chosen) + by).mod(stories.size)])
            var pins = emptyList<Pin>()

            for ((n, step) in globe.objects("steps").withIndex()) {
                fun point(key: String) = (step[key] as JsonArray).map { (it as JsonPrimitive).double }
                when (step.text("does")) {
                    "next" -> step(1)
                    "prev" -> step(-1)
                    "in" -> repeat(step.int("times") ?: 1) { camera = camera.zoomed(1.5) }
                    "out" -> camera = camera.zoomed(1 / 1.5)
                    "whole" -> camera = camera.copy(zoom = 1.0)
                    "drag" -> camera = point("by").let { (x, y) -> camera.turned(x, y, GlobeView(free, camera).radius) }
                    "pinch" -> camera = camera.zoomed(step.number("by")!!)
                    "tap" -> point("at").let { (x, y) -> pins.at(x, y)!! }.let { pick(it.next(chosen), camera.zoom) }
                    "pick" -> pick(stories.first { it.id == step.text("story") })
                    "span" -> { hours = step.int("hours")!!; stories = news.placed(hours, now); if (chosen !in stories) stories.firstOrNull()?.let { pick(it, camera.zoom) } }
                    "fly" -> step.number("t")!!.let { t -> if (t == 0.0) { from = camera; step(-1) }; camera = from.toward(from.over(chosen!!.place!!, maxOf(from.zoom, Camera.STORY)), t) }
                }
                val where = "${globe.text("doc")} $wide, step $n ${step.text("does")}"
                if ("words" in step) assertWords(JsonObject(step - "frame" + ("where" to JsonPrimitive(where))), globeWords(stories, chosen, hours, now))

                val view = GlobeView(free, camera)
                val frame = step.obj("frame")!!
                fun same(name: String, web: JsonArray, vararg app: Double) =
                    assertTrue((web zip app.toList()).all { (a, b) -> abs((a as JsonPrimitive).double - b) < 0.02 }, "$where, $name\nwebsite: $web\napp:     ${app.toList()}")
                fun same(name: String, web: JsonObject, draw: (Pen) -> Unit) {
                    val app = Tally().also(draw)
                    assertEquals(listOf("moves", "lines", "closed").map(web::int), listOf(app.moves, app.lines, app.closed), "$where, $name")
                    val close = 0.02 + (app.moves + app.lines) * 0.00003
                    assertTrue(abs(web.number("x")!! - app.x) < close && abs(web.number("y")!! - app.y) < close, "$where, $name: $web, ${app.x}, ${app.y}")
                }
                same("globe", frame["globe"] as JsonArray, view.x, view.y, view.radius)
                map.turnTo(view)
                same("grid", frame.obj("grid")!!, view::grid)
                same("land", frame.obj("land")!!, map::land)
                same("borders", frame.obj("borders")!!, map::borders)
                same("coasts", frame.obj("coasts")!!, map::coasts)
                val also = chosen?.also.orEmpty()
                (frame.objects("links") zip also).forEach { (link, place) -> same("link", link) { view.link(chosen!!.place!!, place, it) } }
                assertEquals(frame.objects("links").size, also.size, "$where, links")
                val ends = also.mapNotNull(view::find)
                (frame["ends"] as JsonArray).also { assertEquals(it.size, ends.size, "$where, ends") }.forEachIndexed { i, end -> same("end", end as JsonArray, ends[i].first, ends[i].second) }

                pins = view.pins(stories, chosen)
                val drawn = frame.objects("pins")
                assertEquals(drawn.map { it.int("count") to it.flag("chosen") }, pins.reversed().sortedBy { it.chosen }.map { it.stories.size to it.chosen }, "$where, pins")
                (drawn zip pins.reversed().sortedBy { it.chosen }).forEach { (web, pin) -> same("pin", web["at"] as JsonArray, pin.x, pin.y, pin.radius) }
                val covered = if (card > 0) listOf(Area(12.0, high - 12 - card, 12 + minOf(wide - 24, 400.0), high - 12)) else emptyList()
                val names = labels(pins, wide, covered) { it.place.name.length * 6.5 }
                assertEquals(frame.objects("labels").map { it.text("name") }, names.map { it.pin.place.name }, "$where, names")
                (frame.objects("labels") zip names).forEach { (web, name) -> same("name", web["at"] as JsonArray, name.x, name.y) }
            }
        }
    }

    private fun globeWords(stories: List<Story>, chosen: Story?, hours: Int, now: Instant): List<String> = buildList {
        add(if (stories.isEmpty()) "No story from the last $hours hours names a place." else aboutPlaced(stories.size))
        if (chosen != null) {
            val place = chosen.place!!
            addAll(listOf(place.full, place.coordinates, "→ ${chosen.lead.link ?: "#"}", chosen.lead.title, initial(chosen.lead.source), chosen.lead.source, ago(chosen.published, now)))
            if (chosen.sources > 1) add("${chosen.sources} sources")
            if (chosen.also.isNotEmpty()) add("Also named: ${chosen.also.joinToString { it.name }}")
        }
        stories.forEachIndexed { i, story -> addAll(listOf("${i + 1}", "• ${story.topic?.id}", story.place!!.full, ago(story.published, now), story.lead.title)) }
    }

    private class Tally : Pen {
        var moves = 0
        var lines = 0
        var closed = 0
        var x = 0.0
        var y = 0.0
        override fun moveTo(x: Float, y: Float) { moves++; add(x, y) }
        override fun lineTo(x: Float, y: Float) { lines++; add(x, y) }
        override fun close() { closed++ }
        private fun add(x: Float, y: Float) { this.x += x; this.y += y }
    }
}
