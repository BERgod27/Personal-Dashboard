package com.bergod27.day

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.bergod27.day.core.LoggedExercise
import com.bergod27.day.core.Workout
import com.bergod27.day.core.Workouts
import com.bergod27.day.core.longDay
import com.bergod27.day.core.monthYear
import com.bergod27.day.core.plural
import com.bergod27.day.core.weekday
import java.io.Serializable
import java.time.LocalDate
import java.time.YearMonth

/** What the calendar shows, and the day that was tapped on it. */
data class CalendarView(val month: YearMonth, val day: LocalDate? = null) : Serializable

fun LazyListScope.historyScreen(
    log: Workouts, today: LocalDate, width: PageWidth, calendar: MutableState<CalendarView?>, onRepeat: (Workout) -> Unit, onEdit: (Workout) -> Unit, onDelete: (Workout) -> Unit, onStart: () -> Unit,
) {
    if (log.all.isEmpty()) {
        item { EmptyPage(Icon.CALENDAR, "No workouts yet", "Finish your first workout and it shows up here, with a calendar of the days you trained.", "Start a workout", onStart) }
        return
    }
    val view = calendar.value ?: CalendarView(YearMonth.from(today))
    item { TrainingCalendar(log, view, today) { calendar.value = it } }

    val card: @Composable (Workout, Modifier) -> Unit = { workout, place -> WorkoutCard(workout, log, place, { onRepeat(workout) }, { onEdit(workout) }, { onDelete(workout) }) }
    val columns = width.columns(300.dp)
    val day = view.day
    if (day != null) {
        item {
            Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Text(longDay(day), Modifier.weight(1f), style = Type.s14.medium())
                PillButton("Show all", { calendar.value = view.copy(day = null) })
            }
        }
        rows(log.all.filter { it.date == day }, columns, even = false, cell = card)
    } else for ((month, workouts) in log.all.groupBy { YearMonth.from(it.date) }) {
        item { Text(monthYear(month.atDay(1)), Modifier.padding(top = 4.dp).semantics { heading() }, color = Tokens.textOnPage, style = Type.s13.medium()) }
        rows(workouts, columns, even = false, cell = card)
    }
}

@Composable
private fun TrainingCalendar(log: Workouts, view: CalendarView, today: LocalDate, show: (CalendarView) -> Unit) {
    Column(Modifier.widthIn(max = 420.dp).fillMaxWidth().glass().padding(16.dp), Arrangement.spacedBy(1.dp)) {
        Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(Icon.BACK, "Previous month", { show(view.copy(month = view.month.minusMonths(1))) }, color = Tokens.text3)
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(monthYear(view.month.atDay(1)), style = Type.s14.semibold())
                Text(plural(log.count(view.month), "workout"), color = Tokens.text3, style = Type.s12)
            }
            IconButton(Icon.FORWARD, "Next month", { show(view.copy(month = view.month.plusMonths(1))) }, color = Tokens.text3)
        }
        val first = view.month.atDay(1)
        val blank = first.weekday
        Row(Modifier.padding(bottom = 4.dp).clearAndSetSemantics {}) {
            for (i in 0L..6L) Text(weekday(first.plusDays(i - blank)).take(1), Modifier.weight(1f), color = Tokens.text3, style = Type.s12, textAlign = TextAlign.Center)
        }
        for (week in (List(blank) { null } + (1..view.month.lengthOfMonth()).map(view.month::atDay)).chunked(7)) Row {
            for (i in 0..6) Box(Modifier.weight(1f), Alignment.Center) {
                week.getOrNull(i)?.let { day -> CalendarDay(day, log.byDay[day] ?: 0, day == today, day == view.day) { show(view.copy(day = if (day == view.day) null else day)) } }
            }
        }
    }
}

/** A day with a workout can be tapped, to see only that one. */
@Composable
private fun CalendarDay(day: LocalDate, workouts: Int, isToday: Boolean, chosen: Boolean, onClick: () -> Unit) {
    val trained = workouts > 0
    Box(
        Modifier.widthIn(max = 44.dp).fillMaxWidth().aspectRatio(1f).clip(CircleShape).background(if (trained) Tokens.fill3 else Color.Transparent)
            .border(1.dp, if (chosen) Tokens.bright else if (isToday) Tokens.accent else Color.Transparent, CircleShape)
            .then(if (trained) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .clearAndSetSemantics { contentDescription = longDay(day) + if (trained) ", ${plural(workouts, "workout")}" else "" },
        Alignment.Center,
    ) {
        FontScaleAtMost(1.6f) {
            Text("${day.dayOfMonth}", color = if (isToday) Tokens.accent else if (trained) Tokens.text1 else Tokens.text3, style = Type.s13.tabular().run { if (isToday || trained) medium() else this })
        }
    }
}

@Composable
private fun WorkoutCard(workout: Workout, log: Workouts, modifier: Modifier, onRepeat: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    Column(modifier.glass().padding(16.dp)) {
        Row {
            Column(Modifier.weight(1f)) {
                Text(workout.title.ifEmpty { "Workout" }, Modifier.semantics { heading() }, style = Type.h16)
                Text(longDay(workout.date), color = Tokens.text3, style = Type.s12)
            }
            Row(Modifier.offset(x = 8.dp, y = (-6).dp)) {
                IconButton(Icon.REPEAT, "Do this workout again", onRepeat, color = Tokens.text3)
                IconButton(Icon.EDIT, "Edit workout", onEdit, color = Tokens.text3)
                IconButton(Icon.TRASH, "Delete workout", onDelete, color = Tokens.text3)
            }
        }
        FlowRow(Modifier.padding(vertical = 12.dp), Arrangement.spacedBy(12.dp), Arrangement.spacedBy(6.dp)) {
            log.timeSpent(workout)?.let { Fact(Icon.CLOCK, it) }
            log.lifted(workout)?.let { Fact(Icon.WORKOUTS, it) }
            Fact(Icon.LAYERS, plural(workout.setCount, "set"))
            log.recordCount(workout)?.let { Fact(Icon.TROPHY, it, Tokens.warning) }
        }
        HorizontalDivider(color = Tokens.border)
        Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) { for (exercise in workout.exercises) ExerciseLine(exercise, workout, log) }
        if (workout.notes.isNotEmpty()) {
            Text(workout.notes, Modifier.padding(top = 12.dp).fillMaxWidth().background(Tokens.well, Tokens.radiusSm).padding(horizontal = 12.dp, vertical = 8.dp), color = Tokens.text2, style = Type.s13)
        }
    }
}

@Composable
private fun Fact(icon: Icon, text: String, color: Color? = null) = Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, size = 14.dp, color = color ?: Tokens.text3)
    Text(text, color = color ?: Tokens.text2, style = Type.s13.tabular())
}

/** "3 × Squat" and its best set, with a cup when it beat every time before. */
@Composable
private fun ExerciseLine(exercise: LoggedExercise, workout: Workout, log: Workouts) = Row(
    Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    val record = log.isRecord(workout, exercise)
    MuscleThumb(log.muscle(exercise.name), 28.dp)
    Ends({
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            val name = buildAnnotatedString {
                withStyle(SpanStyle(color = Tokens.text2, fontWeight = FontWeight.Medium)) { append("${exercise.sets.size} × ") }
                append(exercise.name)
            }
            Text(name, Modifier.weight(1f, fill = false), style = Type.s13)
            if (record) Icon(Icon.TROPHY, Modifier.semantics { contentDescription = "Personal record" }, 14.dp, Tokens.warning)
        }
    }, { Text(log.bestSet(exercise), color = Tokens.text3, style = Type.s12.tabular()) }, Modifier.weight(1f), centered = true, lineGap = 0.dp)
}
