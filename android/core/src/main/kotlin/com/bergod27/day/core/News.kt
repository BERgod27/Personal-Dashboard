package com.bergod27.day.core

import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.math.abs
import kotlinx.serialization.json.JsonObject

class Topic(val id: String, val label: String) {
    companion object {
        val TOP = Topic("top", "Top stories")
        val GLOBE = Topic("globe", "Globe")
    }
}

/** A paper or a channel. [problem]: why nothing came from it this time. */
class Source(val name: String, val problem: String?)

/** An article. [via]: the source it was found through, when that is not the one that wrote it. */
class Headline(
    val title: String, val summary: String, val source: String, val via: String?, val topic: Topic?, val published: Instant?, val link: String?, val picture: String?,
)

/** Where something happened, as far as the headline tells. */
class Place(val name: String, private val country: String, val lat: Double, val lon: Double) {
    /** "Kyiv, Ukraine" */
    val full: String get() = if (country.isEmpty() || country == name) name else "$name, $country"

    /** "50.45° N, 30.52° E" */
    val coordinates: String get() = "${degrees(lat)} ${if (lat < 0) "S" else "N"}, ${degrees(lon)} ${if (lon < 0) "W" else "E"}"
    private fun degrees(value: Double) = String.format(Locale.ROOT, "%.2f°", abs(value))
}

/** One event, with the headlines of all who write about it. [also]: other places that its headline names. */
class Story(
    val id: String, val topic: Topic?, private val topics: List<String>, val lead: Headline, val related: List<Headline>, val sources: Int, val published: Instant?,
    val place: Place?, val also: List<Place>,
) {
    fun isAbout(topic: Topic): Boolean = topic.id in topics

    /** Everything but the lead, newest first. */
    val coverage: List<Headline> get() = related.newestFirst()

    /** "Full coverage · 4 sources" */
    val coverageLabel: String get() = "Full coverage · ${if (sources > 1) "$sources sources" else "${related.size + 1} articles"}"
}

/** The news as the server put it together (modules/news/server.mjs), best stories first and newest headlines first. */
class News internal constructor(doc: JsonObject) {
    val updated: Instant? = instant(doc.text("updatedAt"))

    /** The server reads its sources again after this many minutes. */
    val every: Int = doc.int("refreshMinutes") ?: 15
    val topics: List<Topic> = doc.objects("topics").mapNotNull { topic -> topic.text("id")?.let { Topic(it, topic.text("label") ?: it) } }
    val sources: List<Source> = doc.objects("feeds").mapNotNull { feed -> feed.text("name")?.let { Source(it, if (feed.flag("ok")) null else "Did not load this time (${feed.text("error").orEmpty().ifEmpty { "error" }}). The other sources still update.") } }
    val headlines: List<Headline>
    val stories: List<Story>

    /** The ones for the front page. */
    val top: List<Story>

    init {
        val topicOf = topics.associateBy { it.id }
        fun topic(id: String?) = id?.let { topicOf[it] ?: Topic(it, it) }
        val byId = LinkedHashMap<String, Headline>()
        for (item in doc.objects("items")) byId[item.text("id") ?: continue] = Headline(
            item.text("title").orEmpty(), item.text("summary").orEmpty(), item.text("source").orEmpty(), item.text("via"), topic(item.text("topic")),
            instant(item.text("published")), address(item.text("link")), address(item.text("image")),
        )
        headlines = byId.values.toList()
        stories = doc.objects("stories").mapNotNull { story ->
            Story(
                story.text("id") ?: return@mapNotNull null, topic(story.text("topic")), story.strings("topics"), byId[story.text("lead")] ?: return@mapNotNull null,
                story.strings("related").mapNotNull(byId::get), story.int("sources") ?: 1, instant(story.text("published")),
                story.obj("place")?.let(::place), story.objects("also").mapNotNull(::place),
            )
        }
        val storyOf = stories.associateBy { it.id }
        top = doc.strings("top").mapNotNull(storyOf::get).ifEmpty { stories.take(10) }
    }
}

private fun instant(text: String?): Instant? = try {
    text?.let(Instant::parse)
} catch (e: DateTimeParseException) {
    null
}

private fun address(text: String?): String? = text?.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }

private fun place(doc: JsonObject): Place? = Place(doc.text("name") ?: return null, doc.text("country").orEmpty(), doc.number("lat") ?: return null, doc.number("lon") ?: return null)

private fun List<Headline>.newestFirst() = sortedByDescending { it.published ?: Instant.EPOCH }

// ---------------------------------------------------------------- the pages

/** The page with this [id], or the first one when the news have no such topic (any more). */
fun News.tab(id: String?): Topic = tabs.find { it.id == id } ?: Topic.TOP
val News?.tabs: List<Topic> get() = listOf(Topic.TOP, Topic.GLOBE) + this?.topics.orEmpty()

/** How many stories show before "More". */
const val TOP_SHOWN = 7
const val TOPIC_SHOWN = 21

/** For the front page: a few stories of each topic that are not in [above] yet. */
fun News.sections(above: List<Story>): List<Pair<Topic, List<Story>>> =
    topics.map { topic -> topic to stories.filter { it.topic === topic && it !in above }.take(4) }.filter { it.second.isNotEmpty() }

fun News.latest(topic: Topic? = null): List<Headline> = headlines.filter { topic == null || it.topic === topic }.newestFirst().take(10)

/** The headlines with [typed] in them, from one source or from all. */
fun News.find(typed: String, source: String?): List<Headline> = headlines.filter {
    (source == null || it.source == source || it.via == source) && (typed.isEmpty() || "${it.title} ${it.summary} ${it.source}".lowercase().contains(typed))
}

/** "3 headlines match “lisboa” from Público" */
fun found(count: Int, typed: String, source: String?): String =
    if (typed.isEmpty()) "${plural(count, "headline")} from $source"
    else plural(count, "headline matches", "headlines match") + " “$typed”" + if (source != null) " from $source" else ""

/** "5 min ago" */
fun ago(then: Instant?, now: Instant): String {
    val seconds = Duration.between(then ?: return "", now).seconds
    return when {
        seconds < 60 -> "just now"
        seconds < 3600 -> "${seconds / 60} min ago"
        seconds < 86400 -> "${seconds / 3600} h ago"
        else -> "${seconds / 86400} d ago"
    }
}

/** What stands for a source where a website would show its icon: "G" for The Guardian. */
fun initial(source: String): String = source.replace(Regex("^the\\s+", RegexOption.IGNORE_CASE), "").firstOrNull(Char::isLetterOrDigit)?.uppercase() ?: "?"
