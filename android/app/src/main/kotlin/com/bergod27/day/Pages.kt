package com.bergod27.day

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** From this width on, a turned phone or a tablet, a page puts things side by side. */
val WIDE = 600.dp

/** A page that scrolls behind the bars. */
@Composable
fun Modifier.page(): Modifier = fillMaxSize().imePadding().verticalScroll(rememberScrollState()).pageRoom()

/** Keeps a page's first and last lines clear of the bars. */
@Composable
fun Modifier.pageRoom(): Modifier = windowInsetsPadding(freeArea).padding(top = 56.dp, bottom = TAB_BAR_ROOM).padding(16.dp)

@Composable
fun PageTitle(title: String, about: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, Modifier.semantics { heading() }, style = Type.h28)
        Text(about, color = Tokens.textOnPage, style = Type.s13)
    }
}

/** A part of a page: its title, a few words about it and what belongs at the end of that line, then the cards. */
@Composable
fun Section(title: String, note: String = "", modifier: Modifier = Modifier, end: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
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

@Composable
fun EmptyCard(text: String, modifier: Modifier = Modifier) = Text(text, modifier.fillMaxWidth().glass().padding(16.dp), color = Tokens.text2, style = Type.s13)

/** Equal columns, as many as fit when each is at least [least] wide. Cards in a row are equally high. */
@Composable
fun <T> Grid(items: List<T>, least: Dp, modifier: Modifier = Modifier, gap: Dp = 12.dp, cell: @Composable (T, Modifier) -> Unit) = BoxWithConstraints(modifier.fillMaxWidth()) {
    val zoom = with(LocalDensity.current) { 12.sp.toPx() / 12.dp.toPx() }   // a larger font needs wider columns
    val columns = ((maxWidth + gap) / (least * zoom + gap)).toInt().coerceIn(1, items.size.coerceAtLeast(1))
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
