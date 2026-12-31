package com.bergod27.day

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bergod27.day.core.DayEvent
import com.bergod27.day.core.clock
import com.bergod27.day.core.minutes
import com.bergod27.day.core.placeEvents
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.first

private const val FIRST_HOUR = 7   // earlier when something starts earlier
private val HOUR = 52.dp
private val GUTTER = 52.dp         // the hour labels
private val TIME = Type.s12.tabular().copy(lineHeight = 16.8.sp)

/**
 * The day's hours with its events on them. A tap on an event opens it and a tap on a free half
 * hour starts a new one there ([onAdd] gets minutes since midnight).
 */
@Composable
fun Schedule(day: LocalDate, now: LocalDateTime, events: List<DayEvent>, onOpen: (DayEvent) -> Unit, onAdd: (Int) -> Unit) {
    val placed = remember(events) { placeEvents(events) }
    val firstHour = minOf(FIRST_HOUR, (placed.minOfOrNull { it.from } ?: Int.MAX_VALUE) / 60)
    val minute = if (now.toLocalDate() == day) now.hour * 60 + now.minute else null

    val untimed = events.filter { minutes(it.start) == null }
    if (untimed.isNotEmpty()) {
        Column(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(4.dp)) { untimed.forEach { EventCard(it, Modifier.fillMaxWidth(), onOpen = onOpen) } }
    }

    val scroll = rememberScrollState()
    val hourPx = with(LocalDensity.current) { HOUR.toPx() }
    LaunchedEffect(day, firstHour) {
        val view = snapshotFlow { scroll.viewportSize }.first { it > 0 }
        // Now sits a third of the way down, so what comes next fills the rest.
        val top = if (minute != null) minute / 60f - view / hourPx / 3 else placed.firstOrNull()?.let { it.from / 60 - 1f } ?: 8f
        scroll.scrollTo(((top - firstHour) * hourPx).toInt().coerceAtLeast(0))
    }

    val screen = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    BoxWithConstraints(
        Modifier.fillMaxWidth().heightIn(max = minOf(screen * 0.62f, 600.dp)).fadingEdges().verticalScroll(scroll).padding(top = 12.dp)
            .height(HOUR * (24 - firstHour))
            .pointerInput(firstHour, onAdd) { detectTapGestures { onAdd(((it.y / hourPx + firstHour) * 2).toInt() * 30) } },
    ) {
        for (hour in firstHour until 24) HourLine(hour, HOUR * (hour - firstHour), first = hour == firstHour)
        if (placed.isEmpty()) {
            Text(
                "Nothing scheduled. Tap an hour or use Quick add.", Modifier.padding(start = GUTTER).offset(y = HOUR * (10 - firstHour)),
                color = Tokens.text3, style = Type.s13,
            )
        }

        fun y(minutes: Int): Dp = HOUR * ((minutes - firstHour * 60) / 60f)
        val nowY = minute?.takeIf { it >= firstHour * 60 }?.let(::y)
        val current = placed.any { minute != null && minute in it.from until it.to }
        // The line runs behind the event going on now; its dot and time stay on top.
        if (nowY != null) NowLine(nowY, onEvent = current)
        val lanesWidth = maxWidth - GUTTER
        for (p in placed) key(p.item.id) {
            val width = lanesWidth / p.lanes
            EventCard(
                p.item, Modifier.offset(GUTTER + width * p.lane, y(p.from)).width(width - 4.dp).height(maxOf(y(p.to) - y(p.from) - 3.dp, 22.dp)),
                length = p.to - p.from, narrow = width - 4.dp <= 150.dp, isNow = minute != null && minute in p.from until p.to, onOpen = onOpen,
            )
        }
        if (nowY != null) NowLabel(nowY, clock(minute), onEvent = current, Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun HourLine(hour: Int, y: Dp, first: Boolean) {
    Box(
        Modifier.offset(y = y).fillMaxWidth().drawBehind {
            drawLine(Tokens.borderSubtle, Offset((GUTTER - 4.dp).toPx(), 0f), Offset(size.width, 0f), 1.dp.toPx())
        },
    ) {
        Text(clock(hour * 60), Modifier.offset(y = if (first) 2.dp else (-8.4).dp).clearAndSetSemantics {}, color = Tokens.text3, style = TIME)
    }
}

@Composable
private fun NowLine(y: Dp, onEvent: Boolean) =
    Box(Modifier.offset(y = y - 1.dp).padding(start = GUTTER - 4.dp, end = if (onEvent) 8.dp else 0.dp).fillMaxWidth().height(2.dp).background(Tokens.accent))

@Composable
private fun NowLabel(y: Dp, time: String, onEvent: Boolean, modifier: Modifier) {
    Box(Modifier.offset(GUTTER - 8.dp, y - 4.dp)) { Dot(Tokens.accent, 8.dp) }
    Text(
        time,
        modifier.offset(if (onEvent) (-8).dp else 0.dp, y - 10.dp).background(if (onEvent) Tokens.onAccent else Tokens.accent, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp).semantics { contentDescription = "Now, $time" },
        color = if (onEvent) Tokens.accent else Tokens.onAccent, style = TIME.semibold().copy(lineHeight = 20.sp),
    )
}

/**
 * [length] in minutes decides the layout, and the title gets every line that fits in it; null is an event without a
 * time, above the hours.
 */
@Composable
private fun EventCard(
    event: DayEvent, modifier: Modifier, length: Int? = null, narrow: Boolean = false, isNow: Boolean = false, onOpen: (DayEvent) -> Unit,
) {
    val text = if (isNow) Tokens.onAccent else Tokens.text1
    val quiet = if (isNow) Tokens.onAccent else Tokens.eventMeta
    val end = event.end?.let { "–$it" }.orEmpty()
    val time = event.start ?: "All day"
    val bar = if (isNow) Tokens.onAccent else event.category.color
    val box = modifier.clip(Tokens.radiusSm).background(if (isNow) Tokens.accent else Tokens.event)
        .clickable(enabled = event.source == null, onClickLabel = "edit") { onOpen(event) }
        .drawBehind {
            // The area's colour: a slim bar inside the card's left edge.
            val inset = 7.dp.toPx()
            drawRoundRect(bar, Offset(inset, inset), Size(3.dp.toPx(), (size.height - 2 * inset).coerceAtLeast(0f)), CornerRadius(2.dp.toPx()))
        }
        .semantics(mergeDescendants = true) { contentDescription = "$time$end, ${event.title}, ${event.category.label}" }
        .padding(start = 18.dp, end = 8.dp)

    val timeText = @Composable { Text(if (narrow) time else time + end, Modifier.clearAndSetSemantics {}, color = quiet, style = TIME, maxLines = 1, softWrap = false) }
    val title = @Composable { room: Modifier, lines: Int ->
        Text(
            event.title, room.clearAndSetSemantics {}, color = text, maxLines = lines, overflow = TextOverflow.Ellipsis,
            style = (if (narrow) Type.s12.copy(lineHeight = Type.s12.fontSize * 1.3f) else Type.s13.copy(lineHeight = Type.s13.fontSize * 1.35f)).medium(),
        )
    }

    when {
        length != null && length < 45 -> Row(box, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { timeText(); title(Modifier, 1) }
        length != null && length < 80 -> Column(box, Arrangement.Center) { timeText(); title(Modifier.weight(1f, fill = false), Int.MAX_VALUE) }
        else -> Column(box.padding(vertical = 6.dp)) {
            timeText()
            if (length == null) title(Modifier, 2) else title(Modifier.weight(1f, fill = false), Int.MAX_VALUE)
            if (!narrow && (event.weekly || event.sample || event.source != null)) {
                FlowRow(Modifier.padding(top = 2.dp).clearAndSetSemantics {}, Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    if (event.weekly) Text("weekly", color = quiet, style = Type.s12)
                    if (event.sample) SampleTag(quiet, if (isNow) Tokens.onAccent.copy(alpha = 0.4f) else Tokens.borderStrong)
                    event.source?.let { Text("from $it", color = quiet, style = Type.s12) }
                }
            }
        }
    }
}

/** The day fades out at the top and bottom edge instead of being cut off. */
private fun Modifier.fadingEdges(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val fade = Brush.verticalGradient(
        0f to Color.Transparent, 12.dp.toPx() / size.height to Color.Black, 1 - 16.dp.toPx() / size.height to Color.Black, 1f to Color.Transparent,
    )
    drawRect(fade, blendMode = BlendMode.DstIn)
}
