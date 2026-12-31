package com.bergod27.day

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.bergod27.day.core.ExerciseLine
import com.bergod27.day.core.ExerciseProgress
import com.bergod27.day.core.RecordLine
import com.bergod27.day.core.Recovery
import com.bergod27.day.core.Side
import com.bergod27.day.core.Stat
import com.bergod27.day.core.WeekMetric
import com.bergod27.day.core.Workouts
import com.bergod27.day.core.exercises
import com.bergod27.day.core.heatmap
import com.bergod27.day.core.latestRecords
import com.bergod27.day.core.muscleMap
import com.bergod27.day.core.recovery
import com.bergod27.day.core.trends
import com.bergod27.day.core.weeks
import java.time.LocalDate

fun LazyListScope.progressScreen(log: Workouts, today: LocalDate, width: PageWidth, onOpen: (String) -> Unit, onStart: () -> Unit) {
    if (log.all.isEmpty()) {
        item { EmptyPage(Icon.WORKOUTS, "Progress shows up here", "Once you log a few workouts you get a muscle map, weekly totals and a chart and records for every exercise.", "Start a workout", onStart) }
        return
    }
    rows(log.trends(today), if (width.wide) 4 else width.columns(140.dp).coerceAtMost(2)) { trend, place -> StatCard(trend.stat, place, Type.h20, trend.up) }
    item {
        // At least seventeen weeks, and more where there is room for them.
        val weeks = ((width.all - 64.dp) / 17.dp).toInt().coerceIn(17, 104)
        val map = remember(log, today, weeks) { log.heatmap(weeks, today) }
        TitledCard("Training calendar", map.about) {
            HeatmapChart(map)
            HeatLegend("Fewer sets", Modifier.align(Alignment.End))
        }
    }
    val cards = listOf<@Composable (Modifier) -> Unit>(
        { MusclesCard(log, today, it) }, { WeeksCard(log, today, it) }, { RecordsCard(log.latestRecords(today), it, onOpen) }, { RecoveryCard(log.recovery(today), it) },
    )
    rows(cards, width.columns(300.dp).coerceAtMost(2)) { card, place -> card(place) }
    item {
        TitledCard("Exercises", "Tap one for its chart and records") {
            val exercises = remember(log, today) { log.exercises(today) }
            Column { for (exercise in exercises) ExerciseRow(exercise) { onOpen(exercise.name) } }
        }
    }
}

/** What the colours of the calendar and the figures mean. */
@Composable
private fun HeatLegend(little: String, modifier: Modifier) = Row(modifier.clearAndSetSemantics {}, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
    Text(little, Modifier.padding(end = 2.dp), color = Tokens.text3, style = Type.s12)
    for (color in Tokens.heat) Box(Modifier.size(12.dp, 8.dp).background(color, RoundedCornerShape(2.dp)))
    Text("More", Modifier.padding(start = 2.dp), color = Tokens.text3, style = Type.s12)
}

@Composable
private fun MusclesCard(log: Workouts, today: LocalDate, modifier: Modifier) {
    var days by rememberSaveable { mutableIntStateOf(30) }
    val map = remember(log, today, days) { log.muscleMap(days, today) }
    TitledCard("Muscles trained", "Working sets per muscle group", modifier, { Segments(listOf(7, 30), days, { "$it days" }) { days = it } }) {
        Row(Modifier.align(Alignment.CenterHorizontally).clearAndSetSemantics {}, Arrangement.spacedBy(12.dp)) {
            for (side in Side.entries) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BodyFigure(side, map.levels, Modifier.width(80.dp))
                Text(side.label, color = Tokens.text3, style = Type.s12)
            }
        }
        if (map.sets.isEmpty()) Text("Nothing logged in the last $days days.", color = Tokens.text3, style = Type.s13) else {
            val most = map.sets.first().second.toFloat()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((muscle, sets) in map.sets) Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Text(muscle.label, Modifier.width(84.dp * fontZoom), color = Tokens.text2, style = Type.s13)
                    Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Tokens.fill2)) {
                        Box(Modifier.fillMaxWidth(sets / most).height(6.dp).background(Tokens.barFill, RoundedCornerShape(3.dp)))
                    }
                    Text("$sets", Modifier.width(28.dp * fontZoom), style = Type.s13.medium().tabular(), textAlign = TextAlign.End)
                }
            }
            HeatLegend("Less", Modifier.align(Alignment.End))
        }
    }
}

@Composable
private fun WeeksCard(log: Workouts, today: LocalDate, modifier: Modifier) {
    var metric by rememberSaveable { mutableStateOf(WeekMetric.WORKOUTS) }
    TitledCard("Last 12 weeks", metric.about, modifier, { Segments(WeekMetric.entries, metric, { it.label }) { metric = it } }) {
        BarChart(remember(log, today, metric) { log.weeks(metric, today) })
    }
}

@Composable
private fun RecordsCard(records: List<RecordLine>, modifier: Modifier, onOpen: (String) -> Unit) = TitledCard("Recent records", "Each time you beat an earlier best", modifier) {
    if (records.isEmpty()) Text("Beat an earlier best and it shows up here.", color = Tokens.text3, style = Type.s13)
    Column {
        for (record in records) Row(
            Modifier.fillMaxWidth().clip(Tokens.radiusSm).clickable(role = Role.Button) { onOpen(record.exercise) }.padding(vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Icon(Icon.TROPHY, color = Tokens.warning)
            Column(Modifier.weight(1f)) {
                OneLine(record.exercise, Tokens.text1, Type.s14.medium())
                OneLine(record.what, Tokens.text3, Type.s12)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(record.gain, color = Tokens.success, style = Type.s14.medium().tabular())
                Text(record.day, color = Tokens.text3, style = Type.s12)
            }
        }
    }
}

@Composable
private fun RecoveryCard(muscles: List<Recovery>, modifier: Modifier) = TitledCard("Recovery", "Time since each muscle group was last trained", modifier) {
    if (muscles.isEmpty()) Text("Log a workout to see which muscles are rested.", color = Tokens.text3, style = Type.s13)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (recovery in muscles) Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(if (recovery.ready) Tokens.success else Tokens.warning, CircleShape))
            if (largeText) Column(Modifier.weight(1f)) {
                Text(recovery.muscle.label, style = Type.s13)
                Text(recovery.about, color = Tokens.text3, style = Type.s12)
            } else {
                Text(recovery.muscle.label, Modifier.width(84.dp), style = Type.s13)
                OneLine(recovery.about, Tokens.text3, Type.s12, Modifier.weight(1f))
            }
            Text(recovery.day, color = Tokens.text2, style = Type.s13.tabular())
        }
    }
}

@Composable
private fun ExerciseRow(exercise: ExerciseLine, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(Tokens.radiusSm).clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    MuscleThumb(exercise.muscle)
    Column(Modifier.weight(1f)) {
        OneLine(exercise.name, Tokens.text1, Type.s14.medium())
        OneLine(exercise.about, Tokens.text3, Type.s12)
    }
    Column(horizontalAlignment = Alignment.End) {
        Text("Best", color = Tokens.text3, style = Type.s12)
        Text(exercise.best, style = Type.s14.medium().tabular())
    }
    Icon(Icon.FORWARD, color = Tokens.text3)
}

// ---------------------------------------------------------------- one exercise

fun LazyListScope.exerciseScreen(exercise: ExerciseProgress, width: PageWidth, onBack: () -> Unit) {
    item {
        Row(Modifier.offset(x = (-4).dp).clip(Tokens.radiusSm).clickable(role = Role.Button, onClick = onBack).heightIn(min = TOUCH).padding(start = 4.dp, end = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            Icon(Icon.BACK, color = Tokens.textOnPage)
            Text("All exercises", color = Tokens.textOnPage, style = Type.s13.medium())
        }
    }
    item {
        Row(Modifier.fillMaxWidth().glass().padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            MuscleThumb(exercise.muscle, 48.dp)
            Column {
                Text(exercise.name, Modifier.semantics { heading() }, style = Type.h20)
                Text(exercise.about, color = Tokens.text3, style = Type.s13)
            }
        }
    }
    rows(exercise.tiles, width.columns(128.dp).coerceAtMost(exercise.tiles.size), fill = true) { (label, value), place -> StatCard(Stat(label, value, ""), place, Type.h20) }
    val cards = listOf<@Composable (Modifier) -> Unit>({ ChartCards(exercise, it) }, { DaysCard(exercise, it) })
    rows(cards, if (width.wide) 2 else 1, even = false) { card, place -> card(place) }
}

@Composable
private fun ChartCards(exercise: ExerciseProgress, modifier: Modifier) = Column(modifier, Arrangement.spacedBy(12.dp)) {
    var chosen by rememberSaveable { mutableStateOf(exercise.metrics.first()) }
    val metric = chosen.takeIf { it in exercise.metrics } ?: exercise.metrics.first()
    TitledCard(metric.label, metric.about, end = { Segments(exercise.metrics, metric, { it.label }) { chosen = it } }) {
        val series = exercise.series(metric)
        if (series.isEmpty()) Text("No numbers for this yet.", color = Tokens.text3, style = Type.s13)
        else LineChart(series, "${exercise.name}, ${metric.label}", { exercise.axis(metric, it) }) { exercise.text(metric, it) }
        if (exercise.days.size < 2) Text("Log this exercise again to see a trend.", color = Tokens.text3, style = Type.s13)
    }
    val ranges = exercise.bestByReps
    if (ranges.isNotEmpty()) TitledCard("Best by rep range", "Heaviest working set at each rep count") {
        Lines(ranges) { (range, set, day) ->
            Text(range, Modifier.weight(1f), color = Tokens.text3, style = Type.s13)
            Text(buildAnnotatedString { append(set); withStyle(Type.s12.toSpanStyle().merge(SpanStyle(Tokens.text3))) { append("  $day") } }, style = Type.s13.medium().tabular())
        }
    }
}

@Composable
private fun DaysCard(exercise: ExerciseProgress, modifier: Modifier) = TitledCard("History", "", modifier) {
    Lines(exercise.days) { (day, sets) ->
        Text(day, color = Tokens.text3, style = Type.s13)
        Text(sets, Modifier.weight(1f), style = Type.s13.medium().tabular(), textAlign = TextAlign.End)
    }
}

/** Rows with a thin line between them. */
@Composable
private fun <T> Lines(items: List<T>, row: @Composable RowScope.(T) -> Unit) = Column {
    items.forEachIndexed { i, item ->
        if (i > 0) HorizontalDivider(color = Tokens.border)
        Row(Modifier.fillMaxWidth().padding(top = if (i == 0) 0.dp else 8.dp, bottom = if (i == items.lastIndex) 0.dp else 8.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp)) { row(item) }
    }
}
