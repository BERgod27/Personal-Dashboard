package com.bergod27.day

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bergod27.day.core.Stat
import kotlin.math.roundToInt

/** From this width on, a turned phone or a tablet, a page puts things side by side. */
val WIDE = 600.dp

/** A page that scrolls behind the bars. */
@Composable
fun Modifier.page(): Modifier = fillMaxSize().imePadding().verticalScroll(rememberScrollState()).pageRoom()

/** Keeps a page's first and last lines clear of the bars. */
@Composable
fun Modifier.pageRoom(): Modifier = windowInsetsPadding(freeArea).padding(top = 56.dp, bottom = LocalRoomBelow.current).padding(16.dp)

/** How wide the content of a page can be, and how [high] the part of it between the bars is. */
class PageWidth(val all: Dp, val zoom: Float, val high: Dp = 0.dp) {
    val wide: Boolean get() = all >= WIDE

    /** As many columns as fit when each is at least [least] wide. A larger font needs wider ones. */
    fun columns(least: Dp, gap: Dp = 12.dp): Int = ((all + gap) / (least * zoom + gap)).toInt().coerceAtLeast(1)
}

/** A long page: only the part on screen is there. */
@Composable
fun LazyPage(
    modifier: Modifier = Modifier, state: LazyListState = rememberLazyListState(), gap: Dp = 12.dp, content: LazyListScope.(PageWidth) -> Unit,
) = BoxWithConstraints(modifier.fillMaxSize()) {
    val free = freeArea.asPaddingValues()
    val direction = LocalLayoutDirection.current
    val start = free.calculateStartPadding(direction) + 16.dp
    val end = free.calculateEndPadding(direction) + 16.dp
    val top = free.calculateTopPadding() + 56.dp
    val bottom = free.calculateBottomPadding() + LocalRoomBelow.current
    val width = PageWidth(maxWidth - start - end, fontZoom, maxHeight - top - bottom)
    LazyColumn(
        Modifier.fillMaxSize().imePadding(), state, PaddingValues(start, top + 16.dp, end, bottom + 16.dp),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) { content(width) }
}

/** Cards side by side, [columns] in a row. [even]: equally high. One left over keeps its width, or gets the whole row with [fill]. */
fun <T> LazyListScope.rows(items: List<T>, columns: Int, even: Boolean = true, fill: Boolean = false, cell: @Composable (T, Modifier) -> Unit) = items(items.chunked(columns)) { row ->
    Row(if (even) Modifier.height(IntrinsicSize.Max) else Modifier, Arrangement.spacedBy(12.dp)) {
        for (item in row) cell(item, if (even) Modifier.weight(1f).fillMaxHeight() else Modifier.weight(1f))
        if (!fill) repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
fun PageTitle(title: String, about: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, Modifier.semantics { heading() }, style = Type.h28)
        Text(about, color = Tokens.textOnPage, style = Type.s13)
    }
}

/** The tabs of a page, with [room] at each side of a name. They scroll sideways where not all of them fit. */
@Composable
fun <T> PageTabs(tabs: List<T>, chosen: T, name: (T) -> String, onChoose: (T) -> Unit, modifier: Modifier = Modifier, room: Dp = 11.dp, mark: @Composable (T) -> Unit = {}) =
    TabStrip(tabs, chosen, name, onChoose, modifier.glass(Tokens.pill).clip(Tokens.pill).padding(vertical = 4.dp), room, 4.dp, 4.dp, mark)

/** The tabs themselves, with room before the first and after the last. A chosen one that is not all in view goes to the front. */
@Composable
fun <T> TabStrip(
    tabs: List<T>, chosen: T, name: (T) -> String, onChoose: (T) -> Unit, modifier: Modifier, room: Dp, before: Dp, after: Dp, mark: @Composable (T) -> Unit = {},
) {
    val strip = rememberScrollState()
    var place by remember { mutableStateOf<IntRange?>(null) }   // of the chosen one
    val density = LocalDensity.current
    LaunchedEffect(place) {
        val tab = place ?: return@LaunchedEffect
        with(density) {
            val shown = strip.value..strip.value + strip.viewportSize
            if (tab.first + before.roundToPx() !in shown || tab.last + (before + after).roundToPx() !in shown) strip.animateScrollTo(tab.first - 16.dp.roundToPx())
        }
    }
    Row(modifier.horizontalScroll(strip).padding(start = before, end = after).selectableGroup(), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        for (tab in tabs) {
            val here = tab == chosen
            Row(
                (if (here) Modifier.onPlaced { place = it.positionInParent().x.roundToInt().let { x -> x..x + it.size.width } } else Modifier)
                    .clip(Tokens.pill).background(if (here) Tokens.fill3 else Color.Transparent).selectable(here, role = Role.Tab) { onChoose(tab) }
                    .heightIn(min = TOUCH).padding(horizontal = room),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
            ) {
                mark(tab)
                Text(name(tab), color = if (here) Tokens.text1 else Tokens.text2, style = Type.s13.medium(), maxLines = 1, softWrap = false)
            }
        }
    }
}

/** The switch inside a card, with [room] at each side of a name. It scrolls sideways where large letters leave no room for all of it. */
@Composable
fun <T> Segments(options: List<T>, chosen: T, name: (T) -> String, room: Dp = 12.dp, onChoose: (T) -> Unit) {
    Row(Modifier.background(Tokens.well, Tokens.pill).clip(Tokens.pill).horizontalScroll(rememberScrollState()).padding(horizontal = 3.dp).selectableGroup(), Arrangement.spacedBy(2.dp)) {
        for (option in options) {
            val here = option == chosen
            // All of the switch's height to tap, 36dp of it to see.
            Box(Modifier.selectable(here, remember { MutableInteractionSource() }, null, role = Role.RadioButton) { onChoose(option) }.heightIn(min = TOUCH), Alignment.Center) {
                Box(Modifier.clip(Tokens.pill).background(if (here) Tokens.fill3 else Color.Transparent).heightIn(min = 36.dp).padding(horizontal = room), Alignment.Center) {
                    Text(name(option), color = if (here) Tokens.text1 else Tokens.text2, style = Type.s12.medium(), maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/** A part of a page: its title, a few words about it and what belongs at the end of that line, then the cards. */
@Composable
fun Section(title: String, modifier: Modifier = Modifier, note: String = "", end: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        FlowRow(
            Modifier.fillMaxWidth().heightIn(min = 32.dp), Arrangement.spacedBy(12.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, Modifier.semantics { heading() }, style = Type.h18)
            if (note.isNotEmpty()) Text(note, color = Tokens.textOnPage, style = Type.s13.tabular())
            Box(Modifier.weight(1f), Alignment.CenterEnd) { end() }
        }
        content()
    }
}

/** The title over a row of cards, with a few words at the end of its line. */
@Composable
fun CardsTitle(title: String, note: String) {
    FlowRow(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.semantics { heading() }, style = Type.h16)
        Text(note, color = Tokens.textOnPage, style = Type.s13)
    }
}

/** A glass card with a title, a line about it, and at the end of those what changes the card. */
@Composable
fun TitledCard(title: String, note: String, modifier: Modifier = Modifier, end: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().glass().padding(16.dp), Arrangement.spacedBy(16.dp)) {
        Ends({
            Column {
                Text(title, Modifier.semantics { heading() }, style = Type.h16)
                if (note.isNotEmpty()) Text(note, color = Tokens.text3, style = Type.s13)
            }
        }, end)
        content()
    }
}

/** A number in a glass card of its own. [up]: better than the time before. */
@Composable
fun StatCard(stat: Stat, modifier: Modifier = Modifier, style: TextStyle = Type.h24, up: Boolean = false) {
    Column(modifier.glass().padding(16.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(2.dp)) {
        Text(stat.label, color = Tokens.text3, style = Type.s12)
        OneLine(stat.value, Tokens.text1, style.tabular())
        if (stat.note.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (up) Icon(Icon.UP, size = 12.dp, color = Tokens.success)
            Text(stat.note, color = if (up) Tokens.success else Tokens.text3, style = Type.s12)
        }
    }
}

/** A glass card with one row for each of [items]. */
@Composable
fun <T> ListCard(items: List<T>, modifier: Modifier = Modifier, row: @Composable (T) -> Unit) {
    Column(modifier.fillMaxWidth().glass().clip(Tokens.radius)) {
        items.forEachIndexed { i, item ->
            key(i) {
                if (i > 0) HorizontalDivider(color = Tokens.border)
                row(item)
            }
        }
    }
}

/** What a page says while there is nothing to show, and the way to change that. */
@Composable
fun EmptyPage(icon: Icon, title: String, text: String, button: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().glass().padding(20.dp), Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(32.dp).background(Tokens.well, Tokens.radiusSm), Alignment.Center) { Icon(icon, color = Tokens.text2) }
        Column(Modifier.padding(top = 2.dp), Arrangement.spacedBy(2.dp)) {
            Text(title, Modifier.semantics { heading() }, style = Type.h16)
            Text(text, color = Tokens.text2, style = Type.s13)
            PillButton(button, onClick, Modifier.padding(top = 12.dp), ButtonKind.PRIMARY)
        }
    }
}

@Composable
fun EmptyCard(text: String, modifier: Modifier = Modifier) = Text(text, modifier.fillMaxWidth().glass().padding(16.dp), color = Tokens.text2, style = Type.s13)

/** Equal columns, as many as fit when each is at least [least] wide. Cards in a row are equally high. */
@Composable
fun <T> Grid(items: List<T>, least: Dp, modifier: Modifier = Modifier, gap: Dp = 12.dp, cell: @Composable (T, Modifier) -> Unit) = BoxWithConstraints(modifier.fillMaxWidth()) {
    val columns = PageWidth(maxWidth, fontZoom).columns(least, gap).coerceAtMost(items.size.coerceAtLeast(1))
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        for (row in items.chunked(columns)) Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(gap)) {
            for (item in row) cell(item, Modifier.weight(1f).fillMaxHeight())
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** Back and forward around "Today", for a day or a week. */
@Composable
fun StepButtons(unit: String, here: Boolean, step: (Long) -> Unit, onToday: () -> Unit) {
    PillGroup {
        IconButton(Icon.BACK, "Previous $unit", { step(-1) })
        PillTab("Today", here, onToday, Modifier.padding(horizontal = 2.dp))
        IconButton(Icon.FORWARD, "Next $unit", { step(1) })
    }
}

@Composable
fun PillGroup(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) =
    Row(modifier.glass(Tokens.pill).padding(4.dp), verticalAlignment = Alignment.CenterVertically, content = content)

@Composable
fun PillTab(text: String, chosen: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, role: Role = Role.Button) {
    Box(
        modifier.clip(Tokens.pill).background(if (chosen) Tokens.fill3 else Color.Transparent).clickable(role = role, onClick = onClick).heightIn(min = TOUCH).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.s13.medium(), maxLines = 1, softWrap = false) }
}

/** Something that went wrong, or only half right, said on the page. */
@Composable
fun ProblemCard(title: String, text: String, failed: Boolean) {
    Row(
        Modifier.fillMaxWidth().glass(border = if (failed) Tokens.dangerBorder else Tokens.warningBorder).padding(horizontal = 16.dp, vertical = 12.dp),
        Arrangement.spacedBy(10.dp),
    ) {
        Icon(if (failed) Icon.ALERT else Icon.WARNING, Modifier.padding(top = 2.dp), color = if (failed) Tokens.danger else Tokens.warning)
        Column {
            Text(title, style = Type.s13.medium())
            Text(text, color = Tokens.text2, style = Type.s13)
        }
    }
}
