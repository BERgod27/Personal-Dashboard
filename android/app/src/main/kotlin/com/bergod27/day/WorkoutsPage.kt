package com.bergod27.day

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bergod27.day.core.DashboardState
import com.bergod27.day.core.Draft
import com.bergod27.day.core.Exercises
import com.bergod27.day.core.Muscle
import com.bergod27.day.core.PLANNER
import com.bergod27.day.core.Template
import com.bergod27.day.core.Workout
import com.bergod27.day.core.Workouts
import com.bergod27.day.core.again
import com.bergod27.day.core.daysAgo
import com.bergod27.day.core.deleteWorkout
import com.bergod27.day.core.edit
import com.bergod27.day.core.emptyDraft
import com.bergod27.day.core.finished
import com.bergod27.day.core.from
import com.bergod27.day.core.longDay
import com.bergod27.day.core.newExercise
import com.bergod27.day.core.newId
import com.bergod27.day.core.progress
import com.bergod27.day.core.saveWorkout
import com.bergod27.day.core.saved
import com.bergod27.day.core.setMuscle
import com.bergod27.day.core.weekday
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.delay

private enum class WorkoutTab(val label: String) { WORKOUT("Workout"), HISTORY("History"), PROGRESS("Progress"), SETTINGS("Settings") }

/** Picks an exercise to add or, with [replace], for the place of another. */
private class Picking(val replace: Int?)

@Composable
fun WorkoutsPage(state: DashboardState, now: LocalDateTime, clock: () -> Instant, training: Training, edit: Edit) {
    val today = now.toLocalDate()
    val log = remember(state.planner) { Workouts(state.planner) }
    val toasts = LocalToasts.current
    val list = rememberLazyListState()
    var tab by rememberSaveable { mutableStateOf(WorkoutTab.WORKOUT) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }   // the exercise that Progress shows
    var picking by remember { mutableStateOf<Picking?>(null) }
    var dropping by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Workout?>(null) }
    val calendar = rememberSaveable { mutableStateOf<CalendarView?>(null) }   // null follows today
    val draft = training.draft
    BackHandler(opened != null) { opened = null }

    fun show(other: WorkoutTab) {
        tab = other
        opened = null
        list.requestScrollToItem(0)
    }
    fun start(draft: Draft) {
        if (training.draft == null) training.start(draft) else toasts.show("Finish or discard this workout first")
        show(WorkoutTab.WORKOUT)
    }
    fun finish(draft: Draft) {
        val workout = log.finished(draft, newId(), clock()) ?: return toasts.show("Fill in at least one set first")
        edit(PLANNER) { it.saveWorkout(workout) }
        training.end()
        toasts.show(Workouts(state.planner.saveWorkout(workout)).saved(workout))
        show(WorkoutTab.HISTORY)
    }

    val head: LazyListScope.() -> Unit = {
        item { PageTitle("Workouts", "Log sessions and track each exercise over time.") }
        item {
            PageTabs(
                WorkoutTab.entries, tab, { if (it == WorkoutTab.WORKOUT && draft?.editing != null) "Editing" else it.label }, { tab = it; opened = null }, Modifier.padding(vertical = 4.dp),
            ) { if (it == WorkoutTab.WORKOUT && draft != null) Dot(Tokens.success) }
        }
        if (draft != null && tab != WorkoutTab.WORKOUT) item { ResumeBanner(draft, clock) { show(WorkoutTab.WORKOUT) } }
    }
    val exercise = remember(log, opened) { opened?.let(log::progress) }
    if (exercise != null) LazyPage { width ->
        head()
        exerciseScreen(exercise, width) { opened = null }
    } else LazyPage(state = list) { width ->
        head()
        when (tab) {
            WorkoutTab.WORKOUT -> if (draft != null) liveScreen(draft, log, today, clock, width, training, { finish(draft) }, { picking = Picking(it) }) { dropping = true }
                else startScreen(log, today, width, { start(emptyDraft(today, clock())) }, { start(log.again(it, today, clock())) }) { start(log.from(it, today, clock())) }
            WorkoutTab.HISTORY -> historyScreen(log, today, width, calendar, { start(log.again(it, today, clock())) }, { start(log.edit(it)) }, { deleting = it }) { show(WorkoutTab.WORKOUT) }
            WorkoutTab.PROGRESS -> progressScreen(log, today, width, { opened = it }) { show(WorkoutTab.WORKOUT) }
            WorkoutTab.SETTINGS -> settingsScreen(log, state.planner, today, edit)
        }
    }

    picking?.let { pick ->
        ExercisePicker(if (pick.replace == null) "Add exercise" else "Replace exercise", log, { picking = null }) { name, muscle ->
            // A muscle that was chosen for a new name is remembered.
            if (muscle != null && Exercises[name] == null) edit(PLANNER) { it.setMuscle(name, muscle) }
            val new = log.newExercise(name, draft?.editing)
            training.edit { d -> if (pick.replace == null) d.add(new) else d.changeExercise(pick.replace) { new } }
        }
    }
    if (dropping && draft != null) {
        val name = draft.title.trim().let { if (it.isEmpty()) "this workout" else "“$it”" }
        val editing = draft.editing != null
        ConfirmDialog(
            if (editing) "Drop your changes to $name?" else "Discard $name? Nothing will be saved.", if (editing) "Drop changes" else "Discard workout", cancel = "Keep going",
            onConfirm = {
                dropping = false
                training.end()
                toasts.hide()   // an Undo there would have nothing to go back into
                if (editing) show(WorkoutTab.HISTORY)
            },
            onCancel = { dropping = false },
        )
    }
    deleting?.let { workout ->
        val name = workout.title.ifEmpty { "Workout" }
        ConfirmDialog("Delete “$name” from ${longDay(workout.date)}?", "Delete workout", cancel = "Keep", onCancel = { deleting = null }, onConfirm = {
            deleting = null
            edit(PLANNER) { it.deleteWorkout(workout.id) }
            toasts.show("Workout deleted")
        })
    }
}

/** The way back to a workout in progress. */
@Composable
private fun ResumeBanner(draft: Draft, clock: () -> Instant, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().glass().clip(Tokens.radius).clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(start = 16.dp, end = 12.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Dot(Tokens.success)
        OneLine(draft.title.ifBlank { if (draft.editing == null) "Workout in progress" else "Editing a workout" }, Tokens.text1, Type.s14.medium(), Modifier.weight(1f))
        if (draft.editing == null) Text(rememberClock(draft, clock), color = Tokens.text2, style = Type.s14.medium().tabular())
        Text("Resume", color = Tokens.text2, style = Type.s13.medium())
        Icon(Icon.FORWARD, color = Tokens.text2)
    }
}

/** How long the workout has been going, counting. */
@Composable
fun rememberClock(draft: Draft, clock: () -> Instant): String {
    val text by produceState(draft.clock(clock()), draft.startedAt) {
        while (true) {
            value = draft.clock(clock())
            delay(1000)
        }
    }
    return text
}

// ---------------------------------------------------------------- the start screen

private fun LazyListScope.startScreen(
    log: Workouts, today: LocalDate, width: PageWidth, onEmpty: () -> Unit, onRepeat: (Workout) -> Unit, onTemplate: (Template) -> Unit,
) {
    val stats = log.stats(today)
    if (width.wide) item {
        Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(12.dp)) {
            WeekCard(log, today, Modifier.weight(1.6f).fillMaxHeight())
            for (stat in stats) StatCard(stat, Modifier.weight(1f).fillMaxHeight(), Type.h20)
        }
    } else {
        item { WeekCard(log, today, Modifier.fillMaxWidth()) }
        rows(stats, width.columns(140.dp).coerceAtMost(2), fill = true) { stat, place -> StatCard(stat, place) }
    }
    item { NewWorkoutCard(log.all.firstOrNull(), width.wide, onEmpty, onRepeat) }

    val columns = width.columns(248.dp)
    if (log.routines.isNotEmpty()) {
        item { CardsTitle("Routines", "From the workouts you named") }
        rows(log.routines, columns) { routine, place ->
            StartCard(routine.workout.title, daysAgo(routine.workout.date, today), routine.muscles, routine.exercises, null, "Start routine", place) { onRepeat(routine.workout) }
        }
    } else if (log.all.isEmpty()) item {
        Text("Name a workout when you finish it, for example “Push day”, and it becomes a routine you can start again.", color = Tokens.textOnPage, style = Type.s13)
    }
    item { CardsTitle("Templates", "Common splits to start from") }
    rows(Exercises.templates, columns) { template, place ->
        val names = template.exercises.map { it.name }
        StartCard(template.name, template.program, log.muscles(names), names.joinToString(" · "), template.size, "Start template", place) { onTemplate(template) }
    }
}

@Composable
private fun WeekCard(log: Workouts, today: LocalDate, modifier: Modifier) {
    val count = @Composable {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("This week", color = Tokens.text3, style = Type.s12)
            Text(log.weekCount(today), style = Type.h24.tabular())
        }
    }
    val days = @Composable {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for ((day, trained) in log.week(today)) Column(
                Modifier.width(28.dp).clearAndSetSemantics { contentDescription = "${weekday(day)}, ${if (trained) "trained" else "nothing logged"}" },
                Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(28.dp).background(if (trained) Tokens.fill3 else Tokens.well, CircleShape).border(1.dp, if (day == today) Tokens.accent else Color.Transparent, CircleShape),
                    Alignment.Center,
                ) { if (trained) Icon(Icon.CHECK, size = 14.dp) }
                Text(weekday(day).take(1), color = if (day == today) Tokens.accent else Tokens.text3, style = Type.s12.copy(lineHeight = Type.s12.fontSize))
            }
        }
    }
    Box(modifier.glass().padding(16.dp), Alignment.CenterStart) { Ends(count, days, centered = true) }
}

@Composable
private fun NewWorkoutCard(last: Workout?, wide: Boolean, onEmpty: () -> Unit, onRepeat: (Workout) -> Unit) {
    val text = @Composable { place: Modifier ->
        Column(place, Arrangement.spacedBy(4.dp)) {
            Text("New workout", Modifier.semantics { heading() }, style = Type.h18)
            Text("Start empty and add exercises as you go, or start from one of your routines.", color = Tokens.text2)
        }
    }
    val buttons = @Composable {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Start empty workout", onEmpty, kind = ButtonKind.PRIMARY, icon = Icon.PLAY)
            if (last != null) PillButton("Repeat ${last.title.ifEmpty { "last workout" }}", { onRepeat(last) }, icon = Icon.REPEAT)
        }
    }
    val card = Modifier.fillMaxWidth().glass().padding(16.dp)
    if (wide) Row(card, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { text(Modifier.weight(1f)); buttons() }
    else Column(card, Arrangement.spacedBy(16.dp)) { text(Modifier); buttons() }
}

/** A routine or a template: what is in it, and the way to start it. */
@Composable
private fun StartCard(
    name: String, note: String, muscles: List<Muscle>, exercises: String, size: String?, button: String, modifier: Modifier, onStart: () -> Unit,
) {
    Column(modifier.glass().padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(name, Modifier.weight(1f).alignByBaseline().semantics { heading() }, style = Type.s14.semibold())
            Text(note, Modifier.alignByBaseline(), color = Tokens.text3, style = Type.s12, textAlign = TextAlign.End)
        }
        Row(Modifier.clearAndSetSemantics { contentDescription = muscles.joinToString { it.label } }, Arrangement.spacedBy(4.dp)) { for (muscle in muscles) MuscleThumb(muscle, 28.dp) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Text(exercises, color = Tokens.text2, style = Type.s13)
            if (size != null) Text(size, color = Tokens.text3, style = Type.s12)
        }
        PillButton(button, onStart, Modifier.fillMaxWidth(), icon = Icon.PLAY)
    }
}
