package com.bergod27.day

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bergod27.day.core.Draft
import com.bergod27.day.core.DraftExercise
import com.bergod27.day.core.DraftSet
import com.bergod27.day.core.Exercises
import com.bergod27.day.core.Muscle
import com.bergod27.day.core.REST_CHOICES
import com.bergod27.day.core.SetRow
import com.bergod27.day.core.Workouts
import com.bergod27.day.core.about
import com.bergod27.day.core.copyPrevious
import com.bergod27.day.core.loadUnit
import com.bergod27.day.core.restLabel
import com.bergod27.day.core.rows
import com.bergod27.day.core.tick
import com.bergod27.day.core.volume
import java.time.Instant
import java.time.LocalDate

/** The workout in progress, or an old one being edited. [onPick] adds an exercise, or puts another in the place of one. */
fun LazyListScope.liveScreen(
    draft: Draft, log: Workouts, today: LocalDate, clock: () -> Instant, width: PageWidth, training: Training,
    onFinish: () -> Unit, onPick: (replace: Int?) -> Unit, onDrop: () -> Unit,
) {
    val editing = draft.editing != null
    item { LiveHead(draft, log, clock, training, onFinish) }
    if (draft.exercises.isEmpty()) item {
        Row(Modifier.fillMaxWidth().glass().padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            MuscleThumb(Muscle.OTHER)
            Column {
                Text("No exercises yet", style = Type.s14.medium())
                Text("Add the first one to start logging sets.", color = Tokens.text2, style = Type.s13)
            }
        }
    }
    itemsIndexed(draft.exercises, { _, exercise -> exercise.key }) { i, exercise ->
        ExerciseCard(i, exercise, draft, log, today, clock, width, training, { onPick(i) }, Modifier.animateItem())
    }
    item { PillButton("Add exercise", { onPick(null) }, Modifier.fillMaxWidth(), icon = Icon.PLUS) }
    item {
        Column(Modifier.fillMaxWidth().glass().padding(16.dp), Arrangement.spacedBy(6.dp)) {
            FieldLabel("Notes", Tokens.text1)
            val touches = remember { MutableInteractionSource() }
            val focused by touches.collectIsFocusedAsState()
            ValueInput(
                draft.notes, { notes -> training.edit { it.copy(notes = notes) } }, "Notes", Modifier.fieldBox(focused).padding(10.dp), placeholder = "How did it feel?", lines = 2,
                keyboard = KeyboardOptions(KeyboardCapitalization.Sentences), touches = touches,
            )
        }
    }
    item {
        PillButton(if (editing) "Cancel editing" else "Discard workout", onDrop, kind = ButtonKind.DANGER_ON_PAGE, icon = if (editing) Icon.CLEAR else Icon.TRASH)
    }
}

@Composable
private fun LiveHead(draft: Draft, log: Workouts, clock: () -> Instant, training: Training, onFinish: () -> Unit) {
    val old = draft.editing?.let { id -> remember(log, id) { log[id]?.let(log::timeSpent) ?: "–" } }
    Column(Modifier.fillMaxWidth().glass().padding(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (old == null) Dot(Tokens.success)
                    Text(if (old == null) "Workout in progress" else "Editing workout", color = Tokens.text2, style = Type.s12.medium())
                }
                ValueInput(
                    draft.title, { title -> training.edit { it.copy(title = title) } }, "Workout name", Modifier.fillMaxWidth().padding(vertical = 6.dp), Type.h20, "Name this workout",
                    keyboard = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                )
            }
            PillButton(if (old == null) "Finish" else "Save", onFinish, kind = ButtonKind.PRIMARY, icon = Icon.CHECK)
        }
        HorizontalDivider(Modifier.padding(top = 10.dp, bottom = 12.dp), color = Tokens.border)
        SharedRow(12.dp, 8.dp) {
            for ((label, value) in listOf("Duration" to (old ?: rememberClock(draft, clock)), "Volume" to log.volume(draft), "Sets" to draft.progress)) {
                Column(Modifier.semantics(mergeDescendants = true) {}) {
                    Text(label, color = Tokens.text3, style = Type.s12)
                    OneLine(value, Tokens.text1, Type.h16.tabular())
                }
            }
        }
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Text("Date", Modifier.clearAndSetSemantics {}, color = Tokens.text3, style = Type.s12)
            DateField(draft.date, clearable = false, showLabel = false) { day -> if (day != null) training.edit { it.copy(date = day) } }
        }
    }
}

@Composable
private fun ExerciseCard(
    at: Int, exercise: DraftExercise, draft: Draft, log: Workouts, today: LocalDate, clock: () -> Instant, width: PageWidth, training: Training, onReplace: () -> Unit, modifier: Modifier,
) {
    val toasts = LocalToasts.current
    val library = remember(exercise.name) { Exercises[exercise.name] }
    var explained by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().glass().padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            MuscleThumb(log.muscle(exercise.name))
            Column(Modifier.weight(1f)) {
                Text(exercise.name, Modifier.semantics { heading() }, style = Type.s14.semibold(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                OneLine(log.about(exercise, draft, today), Tokens.text3, Type.s12)
            }
            Box {
                var open by remember { mutableStateOf(false) }
                IconButton(Icon.MORE, "More for ${exercise.name}", { open = true }, color = Tokens.text3)
                Menu(open, { open = false }) {
                    val item = @Composable { icon: Icon, text: String, action: () -> Unit -> MenuItem(icon, text, if (icon == Icon.TRASH) Tokens.danger else Tokens.text1) { open = false; action() } }
                    Column(Modifier.padding(horizontal = 4.dp).width(180.dp)) {
                        if (at > 0) item(Icon.UP, "Move up") { training.edit { it.move(at, -1) } }
                        if (at < draft.exercises.lastIndex) item(Icon.DOWN, "Move down") { training.edit { it.move(at, 1) } }
                        item(Icon.SWAP, "Replace", onReplace)
                        if (library != null) item(Icon.INFO, if (explained) "Hide how-to" else "How to") { explained = !explained }
                        item(Icon.TRASH, "Remove") {
                            training.edit { it.remove(at) }
                            toasts.show("${exercise.name} removed") { training.edit { it.restore(at, exercise) } }
                        }
                    }
                }
            }
        }
        if (explained && library != null) HowTo(library, Modifier.padding(top = 12.dp).background(Tokens.well, Tokens.radiusSm).padding(12.dp))
        SetTable(at, exercise, draft, log, clock, width, training)
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton("Add set", { training.edit { it.addSet(at) } }, Modifier.weight(1f), ButtonKind.SOFT, Icon.PLUS)
            RestChip(exercise, exercise.rest ?: log.rest) { seconds -> training.edit { d -> d.changeExercise(at) { it.copy(rest = seconds) } } }
        }
    }
}

/** How long to rest after a set of this exercise. */
@Composable
private fun RestChip(exercise: DraftExercise, rest: Int, onChoose: (Int) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.clip(Tokens.pill).background(Tokens.fill1).border(1.dp, Tokens.borderStrong, Tokens.pill).clickable(role = Role.Button) { open = true }
            .semantics { contentDescription = "Rest timer for ${exercise.name}: ${restLabel(rest)}" }.heightIn(min = 36.dp).padding(horizontal = 12.dp),
        Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
    ) {
        Icon(Icon.TIMER, size = 14.dp, color = Tokens.text2)
        Text(restLabel(rest), Modifier.clearAndSetSemantics {}, style = Type.s12.medium().tabular())
    }
    OptionsMenu(open, { open = false }, REST_CHOICES, rest, ::restLabel, onChoose)
}

/** How wide the parts of a set are. Without room for last time's numbers, the two fields share the line. */
private class SetColumns(width: PageWidth) {
    val gap = if (width.wide) 8.dp else 4.dp
    val number = (if (width.wide) 36.dp else 28.dp) * width.zoom.coerceAtMost(1.3f)
    private val load = (if (width.wide) 96.dp else 56.dp) * width.zoom
    private val amount = (if (width.wide) 84.dp else 48.dp) * width.zoom
    val remove = 28.dp
    val showPrevious = width.all - 32.dp - (number + load + amount + TOUCH + remove + gap * 5) >= 56.dp * width.zoom

    fun Modifier.load(row: RowScope): Modifier = field(row, load)
    fun Modifier.amount(row: RowScope): Modifier = field(row, amount)
    private fun Modifier.field(row: RowScope, wide: Dp) = if (showPrevious) width(wide) else with(row) { weight(wide.value) }
}

@Composable
private fun SetTable(at: Int, exercise: DraftExercise, draft: Draft, log: Workouts, clock: () -> Instant, width: PageWidth, training: Training) {
    val toasts = LocalToasts.current
    val haptics = LocalHapticFeedback.current
    val focus = LocalFocusManager.current
    val columns = remember(width) { SetColumns(width) }
    val rows = remember(exercise, draft.editing, log) { log.rows(exercise, draft) }
    Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(2.dp)) {
        SetHeads(log.loadUnit(exercise, draft), if (exercise.cardio) "min" else "Reps", columns)
        exercise.sets.forEachIndexed { i, set ->
            SetLine(
                i + 1, set, rows[i], exercise.cardio, columns,
                onChange = { change -> training.edit { it.changeSet(at, i, change) } },
                onCopy = { training.edit { log.copyPrevious(it, at, i) } },
                onTick = {
                    val ticked = training.draft?.let { log.tick(it, at, i) }
                    if (ticked == null) toasts.show(exercise.needs) else {
                        focus.clearFocus()
                        training.edit { ticked }
                        val rest = exercise.rest ?: log.rest
                        if (!set.done) {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            if (rest > 0) training.rest = Rest(exercise.name, clock().plusSeconds(rest.toLong()), rest)
                        }
                    }
                },
                onRemove = {
                    training.edit { it.remove(at, i) }
                    toasts.show("Set ${i + 1} removed") { training.edit { it.restore(exercise.key, i, set) } }
                },
            )
        }
    }
}

@Composable
private fun SetHeads(load: String, amount: String, columns: SetColumns) = Row(
    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp).clearAndSetSemantics {}, Arrangement.spacedBy(columns.gap), Alignment.CenterVertically,
) {
    val head = @Composable { text: String, place: Modifier, align: TextAlign -> Text(text, place, color = Tokens.text3, style = Type.s12.medium(), textAlign = align, maxLines = 1, softWrap = false) }
    head("Set", Modifier.width(columns.number), TextAlign.Center)
    if (columns.showPrevious) head("Previous", Modifier.weight(1f).padding(start = 4.dp), TextAlign.Start)
    with(columns) {
        head(load, Modifier.load(this@Row), TextAlign.Center)
        head(amount, Modifier.amount(this@Row), TextAlign.Center)
    }
    Box(Modifier.width(TOUCH), Alignment.Center) { Icon(Icon.CHECK, size = 14.dp, color = Tokens.text3) }
    Box(Modifier.width(columns.remove))
}

@Composable
private fun SetLine(
    number: Int, set: DraftSet, row: SetRow, cardio: Boolean, columns: SetColumns,
    onChange: ((DraftSet) -> DraftSet) -> Unit, onCopy: () -> Unit, onTick: () -> Unit, onRemove: () -> Unit,
) = Row(
    Modifier.fillMaxWidth().background(if (set.done) Tokens.successSoft else Color.Transparent, Tokens.radiusSm).padding(horizontal = 4.dp, vertical = 2.dp),
    Arrangement.spacedBy(columns.gap), Alignment.CenterVertically,
) {
    Box(
        Modifier.width(columns.number).height(TOUCH).clip(Tokens.radiusXs).background(if (set.warmup) Tokens.warningSoft else if (set.done) Color.Transparent else Tokens.fill1)
            .clickable(onClickLabel = if (set.warmup) "make it a working set" else "make it a warm-up", role = Role.Button) { onChange { it.copy(warmup = !it.warmup) } }
            .clearAndSetSemantics { contentDescription = "Set $number" + if (set.warmup) ", warm-up" else "" },
        Alignment.Center,
    ) { Text(row.number, color = if (set.warmup) Tokens.warning else Tokens.text2, style = Type.s13.medium().tabular()) }
    if (columns.showPrevious) Box(
        Modifier.weight(1f).height(TOUCH).clip(Tokens.radiusXs).clickable(row.canCopy, "copy last time’s numbers", Role.Button, onClick = onCopy).padding(horizontal = 4.dp), Alignment.CenterStart,
    ) { OneLine(row.previous, Tokens.text3, Type.s13.tabular()) }
    with(columns) {
        SetField(set.load, row.loadHint, "${if (cardio) "Distance" else "Weight"}, set $number", set.done, ImeAction.Next, Modifier.load(this@Row)) { typed -> onChange { it.copy(load = typed) } }
        SetField(set.amount, row.amountHint, "${if (cardio) "Minutes" else "Reps"}, set $number", set.done, ImeAction.Done, Modifier.amount(this@Row)) { typed -> onChange { it.copy(amount = typed) } }
    }
    Box(
        Modifier.width(TOUCH).height(TOUCH).clip(Tokens.radiusSm).background(if (set.done) Tokens.success else Tokens.fill1).border(1.dp, if (set.done) Tokens.success else Tokens.borderStrong, Tokens.radiusSm)
            .toggleable(set.done, role = Role.Checkbox) { onTick() }.semantics { contentDescription = "Set $number done" },
        Alignment.Center,
    ) { Icon(Icon.CHECK, color = if (set.done) Tokens.onSuccess else Tokens.text2) }
    Box(
        Modifier.width(columns.remove).height(TOUCH).clip(Tokens.radiusXs).clickable(role = Role.Button, onClick = onRemove).semantics { contentDescription = "Remove set $number" }, Alignment.Center,
    ) { Icon(Icon.CLEAR, size = 14.dp, color = Tokens.text3) }
}

/** The number in it is replaced by what is typed. */
@Composable
private fun SetField(value: String, hint: String, label: String, done: Boolean, action: ImeAction, modifier: Modifier, onChange: (String) -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val style: TextStyle = Type.s16.medium().tabular()
    ValueInput(
        value, onChange, label,
        modifier.height(TOUCH).clip(Tokens.radiusSm).background(if (done) Color.Transparent else Tokens.well).border(1.dp, if (focused) Tokens.bright else Color.Transparent, Tokens.radiusSm),
        style, hint, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = action), fits = { typed -> typed.length <= 7 && typed.all { it in "0123456789.," } },
        selectAll = true, centered = true, touches = touches,
    )
}
