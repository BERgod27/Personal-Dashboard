package com.bergod27.day

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bergod27.day.core.Headline
import com.bergod27.day.core.News
import com.bergod27.day.core.Story
import com.bergod27.day.core.TOPIC_SHOWN
import com.bergod27.day.core.TOP_SHOWN
import com.bergod27.day.core.Topic
import com.bergod27.day.core.ago
import com.bergod27.day.core.find
import com.bergod27.day.core.found
import com.bergod27.day.core.initial
import com.bergod27.day.core.latest
import com.bergod27.day.core.plural
import com.bergod27.day.core.sections
import com.bergod27.day.core.weight
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

val Topic.color: Color
    get() = when (id) {
        "world" -> 0
        "health" -> 1
        "business" -> 2
        "portugal" -> 3
        "sports" -> 4
        "tech" -> 5
        "science" -> 6
        "culture" -> 7
        else -> null
    }?.let(Tokens.courses::get) ?: Tokens.text3

/** The stories that show all the headlines about them, and how to change that for one. */
class Coverage(private val open: Set<String>, val toggle: (String) -> Unit) { operator fun contains(story: Story) = story.id in open }

// ---------------------------------------------------------------- the pages

fun LazyListScope.frontPage(
    news: News, today: LocalDateTime, now: Instant, width: PageWidth, covers: Coverage, all: Boolean, onAll: () -> Unit, onTopic: (Topic) -> Unit,
) {
    val shown = if (all) news.top else news.top.take(TOP_SHOWN)
    storyCard(shown, now, width, covers, tagged = true, "More top stories".takeIf { shown.size < news.top.size }, onAll, {
        Note(Icon.NEWS, "No stories yet", "The feeds have not returned any headlines in the last two days.")
    }) { CardHead("Top stories", DAY.format(today)) }
    for ((topic, stories) in news.sections(shown)) item(topic.id) {
        Column(Modifier.padding(top = 16.dp).glass().clip(Tokens.radius).padding(bottom = 8.dp)) {
            CardHead(topic.label, topic = topic) { MoreButton("More ${topic.label}", Icon.FORWARD) { onTopic(topic) } }
            val columns = if (width.wide) 2 else 1
            stories.chunked(columns).forEachIndexed { i, row ->
                if (i > 0) CardLine()
                Row {
                    for (story in row) HeadlineRow(story.lead, now, Modifier.weight(1f), width.wide, story.sources)
                    if (row.size < columns) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
    latest("Latest", news.latest(), now)
}

fun LazyListScope.topicPage(
    news: News, topic: Topic, now: Instant, width: PageWidth, covers: Coverage, all: Boolean, onAll: () -> Unit, onTopic: (Topic) -> Unit,
) {
    val stories = news.stories.filter { it.isAbout(topic) }
    val shown = if (all) stories else stories.take(TOPIC_SHOWN)
    storyCard(shown, now, width, covers, tagged = false, "Show ${stories.size - shown.size} more".takeIf { shown.size < stories.size }, onAll, {
        Note(Icon.NEWS, "No ${topic.label} stories right now", "Nothing from the last two days. Check back later or see the top stories.", button = "See top stories") { onTopic(Topic.TOP) }
    }) { CardHead(topic.label, plural(stories.size, "story", "stories"), topic) }
    news.latest(topic).takeIf { it.isNotEmpty() }?.let { latest("Latest in ${topic.label}", it, now) }
}

/** What a search finds, or what one [source] wrote, or both together. */
fun LazyListScope.results(news: News, typed: String, source: String?, now: Instant, width: PageWidth, onClear: () -> Unit) {
    val found = news.find(typed, source)
    val shown = found.take(100)
    item("head") { Box(Modifier.glassPart(first = true)) { CardHead(found(found.size, typed, source)) { MoreButton("Clear", onClick = onClear) } } }
    itemsIndexed(shown) { i, headline ->
        Column(Modifier.glassPart(last = i == shown.lastIndex)) {
            if (i > 0) CardLine()
            HeadlineRow(headline, now, wide = width.wide, long = true)
        }
    }
    if (shown.isEmpty()) item {
        val problem = news.sources.find { it.name == source }?.problem
        if (problem != null) Note(Icon.WARNING, "No headlines this time", problem, Modifier.glassPart(last = true), color = Tokens.warning)
        else Note(Icon.NEWS, "No headlines match", "Try a different search, or clear it to see everything.", Modifier.glassPart(last = true))
    }
}

private val DAY = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)

/** The stories one below the other. [more]: what the button for the rest of them says. */
private fun LazyListScope.storyCard(
    stories: List<Story>, now: Instant, width: PageWidth, covers: Coverage, tagged: Boolean, more: String?, onMore: () -> Unit, empty: @Composable () -> Unit, head: @Composable () -> Unit,
) {
    item("head") { Box(Modifier.glassPart(first = true)) { head() } }
    if (stories.isEmpty()) item { Box(Modifier.glassPart(last = true)) { empty() } }
    itemsIndexed(stories, { _, story -> story.id }) { i, story ->
        Column(Modifier.glassPart(last = i == stories.lastIndex && more == null)) {
            if (i > 0) CardLine()
            StoryBlock(story, now, width.wide, feature = i == 0, tagged, covers)
        }
    }
    if (more != null) item("more") {
        Column(Modifier.glassPart(last = true)) {
            HorizontalDivider(color = Tokens.border)
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onMore).heightIn(min = TOUCH), Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                Text(more, style = Type.s13.medium())
                Icon(Icon.DOWN, size = 14.dp)
            }
        }
    }
}

private fun LazyListScope.latest(title: String, headlines: List<Headline>, now: Instant) = item("latest") {
    Column(Modifier.padding(top = 16.dp).glass().clip(Tokens.radius).padding(bottom = 8.dp)) {
        CardHead(title)
        headlines.forEachIndexed { i, headline ->
            if (i > 0) CardLine()
            HeadlineRow(headline, now, small = true)
        }
    }
}

// ---------------------------------------------------------------- the parts of a card

@Composable
private fun CardLine() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Tokens.border)

@Composable
fun CardHead(title: String, note: String = "", topic: Topic? = null, end: @Composable () -> Unit = {}) = Ends({
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (topic != null) Dot(topic.color, 8.dp)
            Text(title, Modifier.semantics { heading() }, style = Type.h18)
        }
        if (note.isNotEmpty()) Text(note, color = Tokens.text3, style = Type.s13.tabular())
    }
}, end, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp), centered = true, lineGap = 0.dp, wraps = true)

/** At the end of a card's title, its text in line with the card's content. */
@Composable
private fun MoreButton(text: String, icon: Icon? = null, onClick: () -> Unit) {
    Row(
        Modifier.offset(x = 8.dp).clip(Tokens.pill).clickable(role = Role.Button, onClick = onClick).heightIn(min = 36.dp).padding(horizontal = 8.dp),
        Arrangement.spacedBy(2.dp), Alignment.CenterVertically,
    ) {
        Text(text, style = Type.s13.medium())
        if (icon != null) Icon(icon, size = 14.dp)
    }
}

/** Opens in the browser from anywhere in its block, not only from the words. */
@Composable
fun Modifier.opens(headline: Headline): Modifier {
    val links = LocalUriHandler.current
    val link = headline.link ?: return this
    return clickable(onClickLabel = "open the article", role = Role.Button) { links.open(link) }
}

/** Browsers set these so that no line is left with a single word. */
fun TextStyle.headline() = copy(lineHeight = 1.25.em, lineBreak = LineBreak.Heading)

/** A story: its best headline, a picture, and who else writes about it. */
@Composable
private fun StoryBlock(story: Story, now: Instant, wide: Boolean, feature: Boolean, tagged: Boolean, covers: Coverage) {
    val opened = story in covers
    val shown = if (feature && wide) 3 else 2
    val more = story.related.size > shown || opened
    val top = if (feature) 8.dp else 16.dp
    val lead: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier) {
            Byline(story.lead.source, story.topic.takeIf { tagged })
            Text(story.lead.title, Modifier.padding(top = 6.dp), style = (if (feature && wide) Type.h20 else Type.h16).headline())
            if (feature && story.lead.summary.isNotEmpty()) Summary(story.lead.summary)
            Meta(ago(story.lead.published, now))
        }
    }
    val rest: @Composable () -> Unit = {
        val list = if (opened) story.coverage else story.related.take(shown)
        if (list.isNotEmpty()) Column(
            // The line beside them ends where their words do.
            Modifier.padding(start = 16.dp).drawBehind { drawRect(Tokens.borderStrong, Offset(0f, 6.dp.toPx()), Size(2.dp.toPx(), size.height - 12.dp.toPx())) }.padding(start = 2.dp),
        ) {
            for (headline in list) Column(Modifier.fillMaxWidth().opens(headline).padding(start = 12.dp, end = 16.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(2.dp)) {
                Byline(headline.source)
                Text(headline.title, style = Type.s14.medium().headline())
                Text(ago(headline.published, now), color = Tokens.text3, style = Type.s12.tabular())
            }
        }
        if (more) Row(
            Modifier.padding(start = 16.dp, top = 6.dp).clip(Tokens.pill).background(if (opened) Tokens.fill3 else Tokens.fill1).border(1.dp, Tokens.borderStrong, Tokens.pill)
                .clickable(role = Role.Button) { covers.toggle(story.id) }.heightIn(min = 36.dp).padding(horizontal = 12.dp),
            Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
        ) {
            Icon(Icon.LAYERS, size = 14.dp)
            Text(if (opened) "Hide full coverage" else story.coverageLabel, color = if (opened) Tokens.text1 else Tokens.text2, style = Type.s12.medium())
        }
    }
    val below = if (more) 16.dp else if (story.related.isNotEmpty()) 10.dp else 0.dp
    val under = if (below > 0.dp) 6.dp else 16.dp
    val picture = story.lead.picture
    if (wide) Row(Modifier.padding(bottom = below)) {
        Column(Modifier.weight(1f)) {
            lead(Modifier.fillMaxWidth().opens(story.lead).padding(start = 16.dp, end = 16.dp, top = top, bottom = under))
            rest()
        }
        if (picture != null) Box(Modifier.opens(story.lead).clearAndSetSemantics {}.padding(end = 16.dp, top = top, bottom = 16.dp)) {
            Picture(picture, if (feature) DpSize(248.dp, 166.dp) else DpSize(176.dp, 118.dp))
        }
    } else Column(Modifier.padding(bottom = below)) {
        Row(Modifier.fillMaxWidth().opens(story.lead).padding(start = 16.dp, end = 16.dp, top = top, bottom = under), Arrangement.spacedBy(16.dp)) {
            lead(Modifier.weight(1f))
            if (picture != null) Picture(picture, DpSize(88.dp, 88.dp))
        }
        rest()
    }
}

/** A headline of its own. [long]: with its summary and topic. */
@Composable
private fun HeadlineRow(headline: Headline, now: Instant, modifier: Modifier = Modifier, wide: Boolean = false, sources: Int = 0, long: Boolean = false, small: Boolean = false) {
    Row(modifier.fillMaxWidth().opens(headline).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Byline(headline.source, headline.topic.takeIf { long })
            Text(headline.title, Modifier.padding(top = 4.dp), style = (if (small) Type.s13 else Type.s14).medium().headline())
            if (long && headline.summary.isNotEmpty()) Summary(headline.summary)
            Meta(ago(headline.published, now), sources, if (small) 2.dp else 4.dp)
        }
        headline.picture?.takeIf { !small }?.let { Picture(it, if (wide) DpSize(72.dp, 72.dp) else DpSize(64.dp, 64.dp)) }
    }
}

/** Who wrote it, with their first letter where a website would show an icon. */
@Composable
fun SourceName(name: String, modifier: Modifier = Modifier) = Row(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
    Box(Modifier.size(16.dp).background(Tokens.fill3, Tokens.radiusXs).clearAndSetSemantics {}, Alignment.Center) {
        FontScaleAtMost(1f) { Text(initial(name), style = Type.s12.semibold().copy(fontSize = 10.sp, lineHeight = 10.sp)) }
    }
    OneLine(name, Tokens.text2, Type.s12.medium())
}

@Composable
private fun Byline(source: String, topic: Topic? = null) {
    val tag: @Composable () -> Unit = {
        if (topic != null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("·", Modifier.padding(end = 2.dp), color = Tokens.text3, style = Type.s12)
            Dot(topic.color, 8.dp)
            Text(topic.label, color = Tokens.text3, style = Type.s12, maxLines = 1, softWrap = false)
        }
    }
    if (largeText) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { SourceName(source); tag() }
    else Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { SourceName(source, Modifier.weight(1f, fill = false)); tag() }
}

@Composable
private fun Summary(text: String) = Text(text, Modifier.padding(top = 6.dp), color = Tokens.text2, style = Type.s13, maxLines = 2, overflow = TextOverflow.Ellipsis)

@Composable
private fun Meta(time: String, sources: Int = 0, room: Dp = 4.dp) {
    val text = listOfNotNull(time.ifEmpty { null }, "$sources sources".takeIf { sources > 1 }).joinToString("  ·  ")
    if (text.isNotEmpty()) Text(text, Modifier.padding(top = room), color = Tokens.text3, style = Type.s12.tabular())
}

/** What a card says when it has nothing to show. */
@Composable
fun Note(icon: Icon, title: String, text: String, modifier: Modifier = Modifier, button: String? = null, color: Color = Tokens.text2, onClick: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp), Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(32.dp).background(Tokens.well, Tokens.radiusSm), Alignment.Center) { Icon(icon, color = color) }
        Column {
            Text(title, style = Type.s14.medium())
            Text(text, Modifier.padding(top = 2.dp), color = Tokens.text2, style = Type.s13)
            if (button != null) PillButton(button, onClick, Modifier.padding(top = 12.dp), small = true)
        }
    }
}

/** While the first news are on their way. */
@Composable
fun StoriesToCome() {
    Column(Modifier.fillMaxWidth().glass().padding(horizontal = 16.dp).semantics { contentDescription = "Loading the news" }) {
        repeat(4) { i ->
            if (i > 0) HorizontalDivider(color = Tokens.border)
            Column(Modifier.padding(vertical = 16.dp), Arrangement.spacedBy(10.dp)) {
                for ((part, high) in listOf(0.28f to 12.dp, 0.82f to 16.dp, 0.64f to 16.dp, 0.18f to 12.dp)) Box(Modifier.fillMaxWidth(part).height(high).background(Tokens.fill2, Tokens.radiusXs))
            }
        }
    }
}
