package com.bergod27.day

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.bergod27.day.core.DayBar
import com.bergod27.day.core.Heatmap
import com.bergod27.day.core.Pt
import com.bergod27.day.core.WeekBar
import com.bergod27.day.core.WeightChart
import com.bergod27.day.core.fullDate
import com.bergod27.day.core.measure
import com.bergod27.day.core.monthDay
import java.time.LocalDate

// Drawn like the website's charts (lineChart and barChart in modules/workouts/workouts.js).

private val LABEL = Type.s12.tabular()

private fun TextMeasurer.line(text: String, style: TextStyle = LABEL) = measure(text, style, softWrap = false, maxLines = 1)

/** Text with its middle at [x]; with [before] 0 it starts there and with 1 it ends there. */
private class Label(val text: TextLayoutResult, val x: Float, val before: Float = 0.5f)

/** Texts on one line with its middle at [y], inside the drawing. One that would touch another before it in the list is left out. */
private fun DrawScope.labels(labels: List<Label>, y: Float, color: Color = Tokens.text3) {
    val taken = mutableListOf<Pair<Float, Float>>()
    for (label in labels) {
        val wide = label.text.size.width
        val left = (label.x - wide * label.before).coerceIn(0f, (size.width - wide).coerceAtLeast(0f))
        val right = left + wide + 4.dp.toPx()
        if (taken.any { (from, to) -> left < to && right > from }) continue
        taken += left to right
        drawText(label.text, color, Offset(left, y - label.text.size.height / 2f))
    }
}

private fun DrawScope.label(text: TextLayoutResult, x: Float, y: Float, color: Color = Tokens.text3, before: Float = 0.5f) = labels(listOf(Label(text, x, before)), y, color)

/** Values over time. */
@Composable
fun LineChart(points: List<Pair<LocalDate, Double>>, about: String, axis: (Double) -> String, text: (Double) -> String) {
    val texts = rememberTextMeasurer()
    val zoom = fontZoom
    val (firstDay, first) = points.first()
    val (lastDay, last) = points.last()
    val spoken = "$about: ${text(first)} on ${fullDate(firstDay)}" + if (points.size > 1) ", ${text(last)} on ${fullDate(lastDay)}" else ""
    Spacer(Modifier.fillMaxWidth().height(220.dp).semantics { contentDescription = spoken }.drawBehind {
        val left = 44.dp.toPx() * zoom
        val right = size.width - 14.dp.toPx()
        val top = 14.dp.toPx()
        val bottom = size.height - 28.dp.toPx() * zoom
        val values = points.map { it.second }
        var most = values.max()
        var least = values.min()
        if (most == least) { most += 1; least = (least - 1).coerceAtLeast(0.0) }
        val edge = (most - least) * 0.15
        most += edge
        least = (least - edge).coerceAtLeast(0.0)

        val days = (lastDay.toEpochDay() - firstDay.toEpochDay()).toFloat()
        fun x(i: Int) = left + (right - left) * if (points.size == 1) 0.5f else if (days == 0f) i / (points.size - 1f) else (points[i].first.toEpochDay() - firstDay.toEpochDay()) / days
        fun y(value: Double) = bottom - ((value - least) / (most - least)).toFloat() * (bottom - top)

        for (step in 0..3) {
            val value = least + (most - least) * step / 3
            drawLine(Tokens.border, Offset(left, y(value)), Offset(right, y(value)), 1.dp.toPx())
            label(texts.line(axis(value)), left - 8.dp.toPx(), y(value), before = 1f)
        }
        val shown = setOf(points.size - 1, 0, (points.size - 1) / 2)
        labels(shown.map { Label(texts.line(monthDay(points[it].first)), x(it), if (points.size == 1) 0.5f else if (it == 0) 0f else if (it == points.size - 1) 1f else 0.5f) }, size.height - 9.dp.toPx() * zoom)

        val line = Path().apply { values.forEachIndexed { i, value -> if (i == 0) moveTo(x(i), y(value)) else lineTo(x(i), y(value)) } }
        if (points.size > 1) {
            drawPath(Path().apply { addPath(line); lineTo(right, bottom); lineTo(left, bottom); close() }, Tokens.bright.copy(alpha = 0.1f))
            drawPath(line, Tokens.bright, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        values.forEachIndexed { i, value ->
            val here = Offset(x(i), y(value))
            // The latest one takes the accent.
            if (i == values.lastIndex) { drawCircle(Tokens.surface1, 6.dp.toPx(), here); drawCircle(Tokens.accent, 4.dp.toPx(), here) }
            else { drawCircle(Tokens.bright, 4.25.dp.toPx(), here); drawCircle(Tokens.surface1, 2.75.dp.toPx(), here) }
        }
    })
}

/** One bar a week, the current one in the accent. The highest has its value on top. */
@Composable
fun BarChart(bars: List<WeekBar>) {
    val texts = rememberTextMeasurer()
    val zoom = fontZoom
    Spacer(Modifier.fillMaxWidth().height(180.dp).semantics { contentDescription = bars.joinToString(". ") { it.about } }.drawBehind {
        val edge = 8.dp.toPx()
        val top = 22.dp.toPx() * zoom
        val bottom = size.height - 26.dp.toPx() * zoom
        val most = bars.maxOf { it.value }
        val slot = (size.width - 2 * edge) / bars.size
        val wide = minOf(30.dp.toPx(), slot * 0.62f)
        fun middle(i: Int) = edge + slot * (i + 0.5f)
        drawLine(Tokens.border, Offset(edge, bottom), Offset(size.width - edge, bottom), 1.dp.toPx())
        bars.forEachIndexed { i, bar ->
            val middle = middle(i)
            val height = if (bar.value > 0) ((bottom - top) * (bar.value / most).toFloat()).coerceAtLeast(4.dp.toPx()) else 0f
            if (height > 0) drawRoundRect(if (i == bars.lastIndex) Tokens.accent else Tokens.fill3, Offset(middle - wide / 2, bottom - height), Size(wide, height), CornerRadius(5.dp.toPx()))
            if (bar.value > 0 && bar.value == most) label(texts.line(bar.text, LABEL.medium()), middle, bottom - height - 11.dp.toPx() * zoom, Tokens.text2)
        }
        labels(bars.indices.reversed().filter { bars[it].label.isNotEmpty() }.map { Label(texts.line(bars[it].label), middle(it)) }, size.height - 11.dp.toPx() * zoom)
    })
}

/** A square for every day, a column for every week. */
@Composable
fun HeatmapChart(map: Heatmap) {
    val texts = rememberTextMeasurer()
    val weeks = map.weeks.size
    val names = listOf("Mon", "", "Wed", "", "Fri", "", "").map { texts.line(it) }
    val start = names.maxOf { it.size.width }
    val head = names.first().size.height
    Spacer(
        Modifier.semantics { contentDescription = map.about }.layout { it, constraints ->
            // As high as seven squares, which are as wide as the weeks leave them.
            val gap = 3.dp.roundToPx()
            val square = (constraints.maxWidth - start - 4.dp.roundToPx() - gap * weeks) / weeks.toFloat()
            val height = head + 7 * (square + gap)
            val spacer = it.measure(Constraints.fixed(constraints.maxWidth, height.toInt()))
            layout(spacer.width, spacer.height) { spacer.place(0, 0) }
        }.drawBehind {
            val gap = 3.dp.roundToPx()
            val from = start + 4.dp.roundToPx() + gap
            val square = (size.width - from - gap * (weeks - 1)) / weeks
            names.forEachIndexed { day, name -> label(name, 0f, head + gap + day * (square + gap) + square / 2, before = 0f) }
            labels(map.months.indices.reversed().filter { map.months[it].isNotEmpty() }.map { Label(texts.line(map.months[it]), from + it * (square + gap), before = 0f) }, head / 2f)
            map.weeks.forEachIndexed { week, days ->
                val x = from + week * (square + gap)
                val today = if (week == weeks - 1) days.indexOfLast { it != null } else -1
                days.forEachIndexed { day, level ->
                    val at = Offset(x, head + gap + day * (square + gap))
                    if (level != null) drawRoundRect(if (level == 0) Tokens.fill1 else Tokens.heat[level - 1], at, Size(square, square), CornerRadius(3.dp.toPx()))
                    if (day == today) {
                        val line = 1.5.dp.toPx()
                        drawRoundRect(Tokens.accent, at - Offset(line / 2, line / 2), Size(square + line, square + line), CornerRadius(3.dp.toPx() + line / 2), Stroke(line))
                    }
                }
            }
        },
    )
}

/** The calories of the last days: today in the accent, a day over the goal in amber, and a dashed line at the [goal]. */
@Composable
fun DayBars(days: List<DayBar>, goal: Double) {
    val texts = rememberTextMeasurer()
    val zoom = fontZoom
    val about = "Calorias nos últimos ${days.size} dias. ${days.joinToString(". ") { it.about }}"
    Spacer(Modifier.fillMaxWidth().height(140.dp).semantics { contentDescription = about }.drawBehind {
        val gap = 8.dp.toPx()
        val bottom = size.height - 20.dp.toPx() * zoom
        val most = maxOf(goal, days.maxOf { it.kcal }).takeIf { it > 0 } ?: 1.0
        val slot = (size.width - gap * (days.size - 1)) / days.size
        val wide = minOf(40.dp.toPx(), slot)
        days.forEachIndexed { i, day ->
            val left = i * (slot + gap) + (slot - wide) / 2
            val height = (bottom * (day.kcal / most).toFloat()).coerceAtLeast(4.dp.toPx())
            val today = i == days.lastIndex
            drawRoundRect(if (day.over) Tokens.warning else if (today) Tokens.accent else Tokens.fill3, Offset(left, bottom - height), Size(wide, height), CornerRadius(6.dp.toPx()))
            label(texts.line(day.label), left + wide / 2, size.height - 8.dp.toPx() * zoom, if (today) Tokens.text1 else Tokens.text3)
        }
        val line = bottom * (1 - (goal / most).toFloat())
        drawLine(Tokens.borderStrong, Offset(0f, line), Offset(size.width, line), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())))
    })
}

/** The weigh-ins as dots, with the line of their trend. */
@Composable
fun WeightGraph(chart: WeightChart) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val texts = rememberTextMeasurer()
    val zoom = fontZoom
    val start = 52.dp * zoom
    val points = chart.points
    Spacer(Modifier.fillMaxWidth().height(160.dp).semantics { contentDescription = chart.about }.drawBehind {
        val left = start.toPx()
        val edge = 6.dp.toPx()
        val first = points.first().day.toEpochDay()
        val days = (points.last().day.toEpochDay() - first).coerceAtLeast(1)
        fun at(day: LocalDate, kg: Double) = Offset(
            left + edge + (size.width - left - 2 * edge) * (day.toEpochDay() - first) / days,
            edge + (size.height - 2 * edge) * ((chart.high - kg) / (chart.high - chart.low)).toFloat(),
        )
        drawLine(Tokens.border, Offset(left, 0f), Offset(left, size.height), 1.dp.toPx())
        drawLine(Tokens.border, Offset(left, size.height), Offset(size.width, size.height), 1.dp.toPx())
        for ((kg, y) in listOf(chart.high to edge, chart.low to size.height - edge)) label(texts.line("${Pt.number(kg)} kg"), left - 8.dp.toPx(), y, before = 1f)
        for (point in points) drawCircle(Tokens.text3, 2.5.dp.toPx(), at(point.day, point.kg))
        val line = Path().apply { points.forEachIndexed { i, point -> at(point.day, point.trend).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
        drawPath(line, Tokens.text1, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
    })
    FlowRow(Modifier.fillMaxWidth().padding(start = if (largeText) 0.dp else start), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        MutedText(Pt.shortDate(points.first().day))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Dot(Tokens.text3)
            MutedText("pesagem")
            Spacer(Modifier.padding(start = 8.dp).size(14.dp, 2.dp).background(Tokens.text1, Tokens.pill))
            MutedText("tendência")
        }
        MutedText(Pt.shortDate(points.last().day))
    }
}
