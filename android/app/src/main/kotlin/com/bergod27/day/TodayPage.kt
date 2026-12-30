package com.bergod27.day

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.bergod27.day.core.Agenda
import com.bergod27.day.core.DashboardState
import com.bergod27.day.core.DayTask
import com.bergod27.day.core.Kind
import com.bergod27.day.core.MEALS
import com.bergod27.day.core.Meals
import com.bergod27.day.core.PLANNER
import com.bergod27.day.core.Planner
import com.bergod27.day.core.QuickItem
import com.bergod27.day.core.add
import com.bergod27.day.core.addWater
import com.bergod27.day.core.foodNames
import com.bergod27.day.core.newId
import com.bergod27.day.core.parseQuickAdd
import com.bergod27.day.core.removeSamples
import com.bergod27.day.core.setDone
import com.bergod27.day.core.setNote
import com.bergod27.day.core.weekday
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.IsoFields
import java.util.Locale

typealias Edit = (key: String, change: (JsonObject) -> JsonObject) -> Unit

private fun format(pattern: String) = DateTimeFormatter.ofPattern(pattern, Locale.UK)
private val LONG_DAY = format("EEEE d MMMM")
private val SHORT_DAY = format("EEE d MMM")
private val WEEKDAY = format("EEEE")
private val SHORT_WEEKDAY = format("EEE")
private val MONTH = format("MMMM")

fun longDay(day: LocalDate): String = LONG_DAY.format(day)

private fun relativeDay(day: LocalDate, today: LocalDate): String? = when (day) {
    today -> "Today"
    today.plusDays(1) -> "Tomorrow"
    today.minusDays(1) -> "Yesterday"
    else -> null
}

fun dayLabel(day: LocalDate, today: LocalDate): String = relativeDay(day, today) ?: SHORT_DAY.format(day)

@Composable
fun TodayPage(state: DashboardState, now: LocalDateTime, edit: Edit, openWebsite: (String) -> Unit) {
    val today = now.toLocalDate()
    // null follows today, so the page is on the right day when the app is opened tomorrow.
    var picked by remember { mutableStateOf<LocalDate?>(null) }
    val day = picked ?: today
    val show = { it: LocalDate -> picked = it.takeIf { it != today } }
    var editing by remember { mutableStateOf<Editing?>(null) }

    val planner = remember(state.planner) { Planner(state.planner) }
    val meals = remember(state.meals) { Meals(state.meals, foodNames) }
    val agenda = remember(planner, meals, state.uni) { Agenda(planner, meals, state.uni) }
    val events = remember(agenda, day) { agenda.events(day) }

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).windowInsetsPadding(freeArea).padding(top = 56.dp, bottom = TAB_BAR_ROOM)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (planner.hasSamples) SamplesBanner { edit(PLANNER) { it.removeSamples() } }
        DayHeader(day, today, show)
        FontScaleAtMost(1.4f) { WeekStrip(day, today, agenda, show) }
        QuickAdd(day, today) { item ->
            val id = newId()
            val time = Instant.now()
            edit(PLANNER) { it.add(item, id, time) }
            show(item.date)
        }
        Panel("Schedule", meta = { if (events.isNotEmpty()) MetaText("${events.size} ${if (events.size == 1) "item" else "items"}") }) {
            // Hours grow with the text, or it would no longer fit in them.
            FontScaleAtMost(1.5f) {
                ZoomWithFont {
                    Schedule(
                        day, now, events,
                        onOpen = { event -> editing = planner.events.find { it.id == event.id }?.let(::edited) },
                        onAdd = { start -> editing = newEvent(day, start) },
                    )
                }
            }
        }
        val tasks = remember(agenda, day, today) { agenda.tasks(day, today) }
        Panel("Tasks", meta = { if (tasks.isNotEmpty()) MetaText("${tasks.count { !it.done }} open") }) {
            Tasks(
                tasks, day, today,
                onDone = { task, done -> Instant.now().let { time -> edit(PLANNER) { it.setDone(task.id, done, time) } } },
                onOpen = { task -> editing = planner.tasks.find { it.id == task.id }?.let(::edited) },
            )
        }
        Panel("Nutrição", meta = { TextLink("Abrir Refeições") { openWebsite("meals") } }) {
            Nutrition(meals, day) { edit(MEALS) { it.addWater(day, meals.glass) } }
        }
        key(day) { DayNote(planner.note(day)) { note -> edit(PLANNER) { it.setNote(day, note) } } }
    }

    editing?.let { item -> ItemEditor(item, day, edit) { editing = null } }
}

@Composable
private fun SamplesBanner(onRemove: () -> Unit) {
    Column(Modifier.fillMaxWidth().glass().padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icon.INFO, color = Tokens.iconMuted)
            Text("Items marked Example are sample data to show how the planner looks.", Modifier.weight(1f), color = Tokens.text2, style = Type.s13)
        }
        PillButton("Remove examples", onRemove, Modifier.align(Alignment.End))
    }
}

/** The day of the month is the one large thing on the page; the weekday, month and week sit beside it. */
@Composable
private fun DayHeader(day: LocalDate, today: LocalDate, show: (LocalDate) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.SpaceBetween, Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.semantics(mergeDescendants = true) { heading() }, Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
        ) {
            Text("${day.dayOfMonth}", Modifier.clearAndSetSemantics {}, style = Type.h48.tabular())
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(WEEKDAY.format(day), Modifier.semantics { contentDescription = longDay(day) }, style = Type.h28)
                val week = "${MONTH.format(day)} · Week ${day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}"
                Text(listOfNotNull(relativeDay(day, today), week).joinToString(" · "), color = Tokens.textOnPage, style = Type.s13.medium().tabular())
            }
        }
        Row(Modifier.glass(Tokens.pill).padding(4.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
            IconButton(Icon.BACK, "Previous day", { show(day.minusDays(1)) })
            Box(
                Modifier.clip(Tokens.pill).background(if (day == today) Tokens.fill3 else Color.Transparent)
                    .clickable(role = Role.Button) { show(today) }.heightIn(min = TOUCH).padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Today", style = Type.s13.medium()) }
            IconButton(Icon.FORWARD, "Next day", { show(day.plusDays(1)) })
        }
    }
}

private val EASE_OUT = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/** Monday to Sunday; the highlight slides to the chosen day. Dots are the day's first events. */
@Composable
private fun WeekStrip(day: LocalDate, today: LocalDate, agenda: Agenda, show: (LocalDate) -> Unit) {
    val at by animateFloatAsState(day.weekday.toFloat(), tween(300, easing = EASE_OUT), label = "chosen day")
    val gap = 4.dp
    val monday = day.minusDays(day.weekday.toLong())
    val dots = remember(agenda, monday) { (0L..6L).map { agenda.events(monday.plusDays(it)).take(4).map { event -> event.category.color } } }
    Row(
        Modifier.fillMaxWidth().glass().padding(4.dp).drawBehind {
            val width = (size.width - 6 * gap.toPx()) / 7
            drawRoundRect(Tokens.fill3, Offset(at * (width + gap.toPx()), 0f), Size(width, size.height), CornerRadius(16.dp.toPx()))
        },
        Arrangement.spacedBy(gap),
    ) {
        for (i in 0..6) {
            val date = monday.plusDays(i.toLong())
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).selectable(date == day, role = Role.Tab) { show(date) }.heightIn(min = 64.dp)
                    .semantics(mergeDescendants = true) { contentDescription = longDay(date) },
                Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
            ) {
                Text(SHORT_WEEKDAY.format(date), Modifier.clearAndSetSemantics {}, color = Tokens.text2, style = Type.s12.copy(lineHeight = 16.sp), maxLines = 1)
                Text(
                    "${date.dayOfMonth}", Modifier.clearAndSetSemantics {}, color = if (date == today) Tokens.accent else Tokens.text1,
                    style = Type.s16.tabular().run { if (date == today) semibold() else medium() },
                )
                Row(Modifier.padding(top = 2.dp).height(4.dp), Arrangement.spacedBy(4.dp)) { dots[i].forEach { Dot(it, 4.dp) } }
            }
        }
    }
}

@Composable
private fun QuickAdd(day: LocalDate, today: LocalDate, onAdd: (QuickItem) -> Unit) {
    val field = rememberTextFieldState()
    val line = field.text.toString()
    var message by remember { mutableStateOf("") }   // about the last try, until something new is typed
    val focus = LocalFocusManager.current
    LaunchedEffect(line) { if (line.isNotEmpty()) message = "" }

    fun submit() {
        val item = parseQuickAdd(field.text.toString(), day, today)
        if (item.title.isEmpty()) { message = "Type what to add first, for example “gym 18h” or “buy oats”."; return }
        onAdd(item)
        field.clearText()
        message = "Added to ${dayLabel(item.date, today)}."
        focus.clearFocus()
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FieldLabel("Quick add", Tokens.textOnPage)
        val touches = remember { MutableInteractionSource() }
        val focused by touches.collectIsFocusedAsState()
        // One bar holds the field and the button, so the bar shows the focus.
        val bar = Modifier.background(Tokens.glass, Tokens.pill).border(1.dp, if (focused) Tokens.bright else Tokens.glassBorder, Tokens.pill)
        Row(bar.fillMaxWidth().padding(7.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Icon(Icon.PLUS, Modifier.padding(start = 10.dp), color = Tokens.text3)
            BareInput(
                field, "Quick add", Modifier.weight(1f), "Calculus 9:00-10:30 #uni weekly · gym 18h · buy oats tomorrow",
                keyboard = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), onAction = { submit() },
                touches = touches, inner = Modifier.heightIn(min = TOUCH),
            )
            PillButton("Add", ::submit, kind = ButtonKind.PRIMARY)
        }
        val preview = remember(line, day, today) { if (line.isBlank()) "" else preview(parseQuickAdd(line, day, today), today) }
        val hint = message.ifEmpty { preview }
        if (hint.isNotEmpty()) Text(hint, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Tokens.textOnPage, style = Type.s13)
    }
}

private fun preview(item: QuickItem, today: LocalDate): String = "Will add: " + listOfNotNull(
    if (item.isEvent) "Event" else "Task",
    "“${item.title.ifEmpty { "…" }}”",
    dayLabel(item.date, today),
    item.start?.let { "$it–${item.end}" },
    if (item.weekly) "every ${SHORT_WEEKDAY.format(item.date)}" else null,
    item.category.label,
).joinToString(" · ")

// ---------------------------------------------------------------- tasks

@Composable
private fun Tasks(tasks: List<DayTask>, day: LocalDate, today: LocalDate, onDone: (DayTask, Boolean) -> Unit, onOpen: (DayTask) -> Unit) {
    if (tasks.isEmpty()) {
        Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(32.dp).background(Tokens.fill1, Tokens.radiusSm), Alignment.Center) { Icon(Icon.TASKS, color = Tokens.iconMuted) }
            Column {
                Text("No tasks for this day", style = Type.s14.medium())
                Text("Add one with Quick add, for example “email professor tomorrow”.", color = Tokens.text2, style = Type.s13)
            }
        }
        return
    }
    val groups = listOf(
        "Overdue" to tasks.filter { it.due?.isBefore(day) == true },
        (if (day == today) "Due today" else "Due ${dayLabel(day, today)}") to tasks.filter { it.due == day },
        "Anytime" to tasks.filter { it.due == null },
    ).filter { it.second.isNotEmpty() }
    groups.forEachIndexed { i, (label, items) ->
        val overdue = label == "Overdue"
        Text(
            label, Modifier.padding(top = if (i == 0) 0.dp else 16.dp, bottom = 4.dp).semantics { heading() },
            color = if (overdue) Tokens.danger else Tokens.text2, style = Type.s12.medium(),
        )
        items.sortedWith(compareBy({ it.done }, { it.created })).forEachIndexed { n, task ->
            key(task.id) {
                if (n > 0) HorizontalDivider(color = Tokens.border)
                TaskRow(task, if (overdue) task.due?.let { dayLabel(it, today) } else null, { onDone(task, it) }, { onOpen(task) })
            }
        }
    }
}

@Composable
private fun TaskRow(task: DayTask, due: String?, onDone: (Boolean) -> Unit, onOpen: () -> Unit) {
    val ours = task.source == null   // deadlines from Moodle can only be read
    Row(verticalAlignment = Alignment.CenterVertically) {
        // The box looks 24dp but answers to a finger on all of its 44dp.
        Box(
            Modifier.width(36.dp).height(TOUCH).toggleable(task.done, enabled = ours, role = Role.Checkbox, onValueChange = onDone)
                .semantics { contentDescription = "Done: ${task.title}" },
            contentAlignment = Alignment.CenterStart,
        ) { Checkbox(task.done, Modifier.alpha(if (ours) 1f else 0.5f)) }
        Column(
            Modifier.weight(1f).clip(Tokens.radiusXs).clickable(enabled = ours, onClickLabel = "edit", onClick = onOpen).padding(vertical = 8.dp),
            Arrangement.spacedBy(2.dp),
        ) {
            Text(
                task.title, color = if (task.done) Tokens.text3 else Tokens.text1,
                style = Type.s14.medium().copy(textDecoration = if (task.done) TextDecoration.LineThrough else null),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                if (due != null) Text(due, color = Tokens.danger, style = Type.s12)
                if (task.sample) SampleTag()
                CategoryChip(task.category)
            }
        }
    }
}

@Composable
fun Checkbox(checked: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier.size(24.dp).background(if (checked) Tokens.bright else Tokens.inputBg, Tokens.radiusXs)
            .border(1.dp, if (checked) Tokens.bright else Tokens.borderInput, Tokens.radiusXs),
        contentAlignment = Alignment.Center,
    ) { if (checked) Icon(Icon.CHECK, color = Tokens.surface1, stroke = 2.dp) }
}

// ---------------------------------------------------------------- nutrition

@Composable
private fun TextLink(text: String, onClick: () -> Unit) {
    Box(Modifier.clip(Tokens.radiusXs).clickable(role = Role.Button, onClick = onClick).heightIn(min = TOUCH), contentAlignment = Alignment.Center) { MetaText(text) }
}

/** Calories and macros against the goals, water with a one-tap glass, and the weight trend. */
@Composable
private fun Nutrition(meals: Meals, day: LocalDate, onDrink: () -> Unit) {
    val eaten = remember(meals, day) { meals.eaten(day) }
    val water = meals.water(day)
    val weight = remember(meals, day) { meals.weight(day) }
    val goals = meals.goals
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.fillMaxWidth().background(Tokens.well, Tokens.radiusSm).padding(horizontal = 12.dp, vertical = 16.dp), Arrangement.spacedBy(6.dp)) {
            FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text("Calorias", Modifier.alignByBaseline(), color = Tokens.text2, style = Type.s13)
                Amount(eaten.kcal, " / ${whole(goals.kcal)} kcal", Modifier.alignByBaseline(), large = true)
            }
            Bar(eaten.kcal, goals.kcal, Tokens.accent, 8)
        }
        // Three side by side, or fewer when a large font needs the width.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((label, value, goal) in listOf(
                Triple("Proteína", eaten.protein, goals.protein), Triple("Hidratos", eaten.carbs, goals.carbs), Triple("Gordura", eaten.fat, goals.fat),
            )) {
                Column(Modifier.weight(1f).background(Tokens.well, Tokens.radiusSm).padding(12.dp), Arrangement.spacedBy(6.dp)) {
                    Column {
                        Text(label, color = Tokens.text2, style = Type.s12, maxLines = 1)
                        Amount(value, "/${whole(goal)}")
                    }
                    Bar(value, goal, Tokens.barFill, 6)
                }
            }
        }
        Row(Modifier.background(Tokens.well, Tokens.radiusSm).padding(12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text("Água", Modifier.alignByBaseline(), color = Tokens.text2, style = Type.s13)
                    Amount(water, " / ${whole(meals.waterGoal)} ml", Modifier.alignByBaseline())
                }
                Bar(water, meals.waterGoal, if (water >= meals.waterGoal) Tokens.success else Tokens.barFill, 6, warn = false)
            }
            val glass = whole(meals.glass)
            PillButton("+$glass ml", onDrink, small = true, label = "Beber um copo ($glass ml)")
        }
        val trend = weight?.let { w -> "Peso ${decimal(w.trend)} kg" + (w.kgPerWeek?.let { " · ${signed(it)} kg/sem" } ?: "") }
        Text(trend ?: "Sem pesagens ainda", Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp), color = Tokens.text2, style = Type.s13)
    }
}

@Composable
private fun Amount(value: Double, rest: String, modifier: Modifier = Modifier, large: Boolean = false) {
    val number = (if (large) Type.h28 else Type.h16).toSpanStyle().copy(color = Tokens.text1, fontWeight = Type.h16.fontWeight)
    Text(
        buildAnnotatedString { withStyle(number) { append(whole(value)) }; append(rest) },
        modifier, color = Tokens.text3, style = Type.s13.tabular(), maxLines = 1,
    )
}

/** Turns amber when the goal is passed by more than a twentieth. */
@Composable
private fun Bar(value: Double, goal: Double, color: Color, height: Int, warn: Boolean = true) {
    val part = if (goal > 0) (value / goal).coerceIn(0.0, 1.0).toFloat() else 0f
    val fill = if (warn && goal > 0 && value > goal * 1.05) Tokens.warning else color
    Spacer(
        Modifier.fillMaxWidth().height(height.dp).drawBehind {
            val round = CornerRadius(size.height / 2)
            drawRoundRect(Tokens.fill2, cornerRadius = round)
            if (part > 0) drawRoundRect(fill, size = Size((size.width * part).coerceAtLeast(size.height), size.height), cornerRadius = round)
        },
    )
}

// Portuguese numbers: "72,4", "−0,3".
private fun whole(value: Double) = Math.round(value).toString()
private fun decimal(value: Double) = value.toBigDecimal().stripTrailingZeros().toPlainString().replace('.', ',')
private fun signed(value: Double) = (if (value > 0) "+" else if (value < 0) "−" else "") + decimal(Math.abs(value))

// ---------------------------------------------------------------- the day's note

@Composable
private fun DayNote(saved: String, save: (String) -> Unit) {
    val field = remember { TextFieldState(saved) }
    var known by remember { mutableStateOf(saved) }   // the note as the planner has it; anything else in the field was typed here
    var status by remember { mutableStateOf("") }
    val saveNow by rememberUpdatedState {
        val text = field.text.toString()
        if (text != known) { known = text; save(text) }
    }

    // A note changed on another device shows up, unless it would replace what is being typed.
    LaunchedEffect(saved) {
        if (field.text.toString() == known) field.setTextAndPlaceCursorAtEnd(saved)
        known = saved
    }
    LaunchedEffect(Unit) {
        snapshotFlow { field.text.toString() }.collectLatest { text ->
            if (text != known) {
                status = "Saving…"
                delay(400)
                saveNow()
            }
            if (status.isNotEmpty()) status = "Saved"
        }
    }
    LifecycleStartEffect(Unit) { onStopOrDispose { saveNow() } }   // another day, or another app: no waiting then

    Panel("Notes for the day", meta = { MetaText(status) }) {
        TextInput(
            field, "Notes for the day", showLabel = false, placeholder = "Anything to remember about this day", lines = 4,
            keyboard = KeyboardOptions(KeyboardCapitalization.Sentences),
        )
    }
}
