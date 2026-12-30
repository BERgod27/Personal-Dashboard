package com.bergod27.day

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bergod27.day.core.CourseUnit
import com.bergod27.day.core.DashboardState
import com.bergod27.day.core.Deadline
import com.bergod27.day.core.Exam
import com.bergod27.day.core.Fees
import com.bergod27.day.core.Lesson
import com.bergod27.day.core.SyncStatus
import com.bergod27.day.core.Uni
import com.bergod27.day.core.clock
import com.bergod27.day.core.monday
import com.bergod27.day.core.plural
import com.bergod27.day.core.sideBySide
import com.bergod27.day.core.weekday
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@Composable
fun UniPage(state: DashboardState, now: LocalDateTime, onConnect: () -> Unit) {
    Column(Modifier.page(), Arrangement.spacedBy(16.dp)) {
        PageTitle("Uni", "Timetable, exams and deadlines from SIGARRA and Moodle.")
        val doc = state.uni
        if (doc != null) UniSections(remember(doc) { Uni(doc) }, now)
        else if (state.uniMissing) NotConnected(onConnect)
        else EmptyCard(if (state.sync == SyncStatus.OFFLINE) "The server could not be reached. Trying again…" else "Loading your timetable…")
    }
}

@Composable
private fun NotConnected(onConnect: () -> Unit) {
    Column(Modifier.fillMaxWidth().glass().padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Text("Not connected yet", style = Type.h16)
        Text("Classes and exams come from SIGARRA, deadlines from Moodle. The server syncs them, so they show on all your devices.", color = Tokens.text2, style = Type.s13)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (line in listOf("Moodle: your calendar export link", "SIGARRA: your username and password", "Or type your timetable by hand")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dot(Tokens.text3, 4.dp)
                    Text(line, color = Tokens.text2, style = Type.s13)
                }
            }
        }
        PillButton("Connect Moodle and SIGARRA", onConnect, kind = ButtonKind.PRIMARY)
    }
}

@Composable
private fun UniSections(uni: Uni, now: LocalDateTime) = BoxWithConstraints {
    val wide = maxWidth >= WIDE
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        ProfileCard(uni, now)
        for (problem in uni.problems) ProblemCard(problem.title, problem.text, problem.failed)
        Timetable(uni, now, wide)
        val exams = uni.exams(now)
        val deadlines = uni.deadlines(now)
        val lists = listOf<@Composable (Modifier) -> Unit>(
            { place ->
                Section("Exams", if (exams.isEmpty()) "" else "${exams.size} coming up", place) {
                    if (exams.isEmpty()) EmptyCard("No exams scheduled.") else ListCard(exams) { ExamRow(it) }
                }
            },
            { place ->
                Section("Deadlines", "Next ${Uni.DEADLINE_DAYS} days", place) {
                    if (deadlines.isEmpty()) EmptyCard("Nothing due in the next ${Uni.DEADLINE_DAYS} days.") else ListCard(deadlines) { DeadlineRow(it) }
                }
            },
        )
        if (wide) Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) { lists.forEach { it(Modifier.weight(1f)) } } else lists.forEach { it(Modifier) }
        val units = uni.units
        if (units.isNotEmpty()) Section("Course units", uni.unitCount) { Grid(units, least = 148.dp) { unit, place -> UnitCard(unit, place) } }
        val fees = uni.fees(now)
        val print = uni.printBalance
        if (fees != null || print != null) Section("Fees and printing") {
            Grid(listOfNotNull(fees, print), least = 260.dp) { card, place ->
                if (card is Fees) FeesCard(card, place) else MoneyCard("Printing balance", "$card", "Credit left for the faculty printers", place)
            }
        }
    }
}

@Composable
private fun OneLine(text: String, color: Color, style: TextStyle, modifier: Modifier = Modifier) =
    Text(text, modifier, color = color, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun ProfileCard(uni: Uni, now: LocalDateTime) {
    val profile = uni.profile
    Column(Modifier.fillMaxWidth().glass().padding(16.dp), Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).background(Tokens.fill3, CircleShape).clearAndSetSemantics {}, Alignment.Center) {
                FontScaleAtMost(1.3f) { Text(profile.initials, style = Type.s14.semibold()) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(profile.name, style = Type.h18)
                if (profile.programme.isNotEmpty()) OneLine(profile.programme, Tokens.text2, Type.s13)
                if (profile.tags.isNotEmpty()) OneLine(profile.tags, Tokens.text3, Type.s12.tabular())
            }
        }
        Grid(uni.stats(now), least = 90.dp, gap = 8.dp) { stat, place ->
            Column(place.background(Tokens.well, Tokens.radiusSm).padding(horizontal = 10.dp, vertical = 12.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(2.dp)) {
                OneLine(stat.label, Tokens.text3, Type.s12)
                OneLine(stat.value, Tokens.text1, Type.h16.tabular())
                OneLine(stat.note, Tokens.text3, Type.s12)
            }
        }
        Text(uni.synced, color = Tokens.text3, style = Type.s12)
    }
}

// ---------------------------------------------------------------- timetable

@Composable
private fun Timetable(uni: Uni, now: LocalDateTime, wide: Boolean) {
    val today = now.toLocalDate()
    // null follows today, so the timetable is on the right day when the app is opened tomorrow.
    var picked by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    val opening = uni.openingDay(today)
    val day = picked ?: opening
    fun step(weeks: Long) {
        // The same weekday a week further; from a weekend, Friday.
        val to = monday(day).plusWeeks(weeks).plusDays(minOf(day.weekday, 4).toLong())
        picked = to.takeIf { it != opening }
    }
    Section("Timetable", uni.weekLabel(day), end = { StepButtons("week", monday(day) == monday(today), { step(it) }) { picked = null } }) {
        val days = uni.weekOf(day)
        if (wide) WeekGrid(days, uni, now) else {
            FontScaleAtMost(1.4f) { DayPicker(days, day, today, uni) { picked = it.takeIf { it != opening } } }
            val lessons = uni.lessons(day)
            if (lessons.isEmpty()) EmptyCard("No classes on ${weekdayAndDate(day)}.") else ListCard(lessons) { LessonRow(it, now) }
        }
    }
}

@Composable
private fun DayPicker(days: List<LocalDate>, chosen: LocalDate, today: LocalDate, uni: Uni, onPick: (LocalDate) -> Unit) {
    Row(Modifier.fillMaxWidth().glass().padding(4.dp), Arrangement.spacedBy(4.dp)) {
        for (day in days) {
            val here = day == chosen
            val classes = uni.lessons(day).size
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(if (here) Tokens.fill3 else Color.Transparent)
                    .selectable(here, role = Role.Tab) { onPick(day) }.heightIn(min = 60.dp)
                    .clearAndSetSemantics { contentDescription = "${longDay(day)}, ${plural(classes, "class", "classes")}" },
                Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
            ) {
                Text(shortWeekday(day), color = if (here) Tokens.text2 else Tokens.text3, style = Type.s12.copy(lineHeight = 14.4.sp), maxLines = 1)
                Text(
                    "${day.dayOfMonth}", color = if (day == today) Tokens.accent else Tokens.text1,
                    style = Type.s16.tabular().run { if (here) semibold() else medium() },
                )
                Dot(if (classes > 0) Tokens.text3 else Color.Transparent, 4.dp)
            }
        }
    }
}

/** The class going on now is a block of the accent, like the event going on now on Today. */
@Composable
private fun LessonRow(lesson: Lesson, now: LocalDateTime) {
    val here = lesson.isNow(now)
    val past = lesson.isPast(now)
    fun color(usual: Color) = if (here) Tokens.onAccent else usual
    val bold = color(if (past) Tokens.text3 else Tokens.text1)
    Row(
        Modifier.fillMaxWidth().background(if (here) Tokens.accent else Color.Transparent).padding(horizontal = 16.dp, vertical = 12.dp).semantics(mergeDescendants = true) {},
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.widthIn(min = 48.dp)) {
            val (from, to) = lesson.time.split("–")
            Text(from, color = bold, style = Type.s13.medium().tabular().copy(lineHeight = 17.5.sp))
            Text(to, color = color(Tokens.text3), style = Type.s12.tabular().copy(lineHeight = 16.2.sp))
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(color(Tokens.courses[lesson.color]))
                Text(lesson.course, color = bold, style = Type.s14.semibold())
                if (lesson.type.isNotEmpty()) Text(lesson.type, color = color(Tokens.text3), style = Type.s12)
            }
            if (here) Text(lesson.left(now), color = Tokens.onAccent, style = Type.s12.semibold())
            lesson.name?.let { OneLine(it, color(Tokens.text2), Type.s13) }
            if (lesson.detail.isNotEmpty()) OneLine(lesson.detail, color(Tokens.text3), Type.s12)
        }
        if (lesson.room.isNotEmpty()) Column(horizontalAlignment = Alignment.End) {
            Text("Room", color = color(Tokens.text3), style = Type.s12.copy(lineHeight = 16.2.sp))
            Text(lesson.room, color = color(Tokens.text1), style = Type.s13.medium().tabular().copy(lineHeight = 17.5.sp))
        }
    }
}

private val HOUR = 48.dp
private val HOURS_WIDTH = 52.dp

/** The whole week at once, for a turned phone. */
@Composable
private fun WeekGrid(days: List<LocalDate>, uni: Uni, now: LocalDateTime) = FontScaleAtMost(1.5f) {
    ZoomWithFont {
        val lessons = days.flatMap(uni::lessons)
        val first = minOf(8, lessons.minOfOrNull { it.start.hour } ?: 8)
        val last = maxOf(18, lessons.maxOfOrNull { (minuteOf(it.end, it.start.toLocalDate()) + 59) / 60 } ?: 18)
        val today = now.toLocalDate()
        fun y(minutes: Int) = HOUR * ((minutes - first * 60) / 60f)
        Column(Modifier.fillMaxWidth().glass().clip(Tokens.radius)) {
            Row(Modifier.padding(start = HOURS_WIDTH)) {
                for (day in days) Row(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(6.dp)) {
                    val color = if (day == today) Tokens.accent else null
                    Text(shortWeekday(day), Modifier.alignByBaseline(), color = color ?: Tokens.text3, style = Type.s12)
                    Text("${day.dayOfMonth}", Modifier.alignByBaseline(), color = color ?: Tokens.text1, style = Type.s14.medium().tabular())
                }
            }
            HorizontalDivider(color = Tokens.border)
            Row(
                Modifier.height(HOUR * (last - first)).drawBehind {
                    for (hour in 1 until last - first) HOUR.toPx().let { drawLine(Tokens.borderSubtle, Offset(HOURS_WIDTH.toPx(), it * hour), Offset(size.width, it * hour), 1.dp.toPx()) }
                },
            ) {
                Box(Modifier.width(HOURS_WIDTH)) {
                    for (hour in first until last) Text(
                        clock(hour * 60), Modifier.align(Alignment.TopEnd).padding(end = 8.dp).offset(y = if (hour == first) 2.dp else y(hour * 60) - 9.dp).clearAndSetSemantics {},
                        color = Tokens.text3, style = Type.s12.tabular(),
                    )
                }
                for (day in days) BoxWithConstraints(
                    Modifier.weight(1f).background(if (day == today) Color.White.copy(alpha = 0.025f) else Color.Transparent)
                        .drawBehind { drawLine(Tokens.borderSubtle, Offset.Zero, Offset(0f, size.height), 1.dp.toPx()) }.height(HOUR * (last - first)),
                ) {
                    val placed = remember(uni, day) {
                        sideBySide(uni.lessons(day).map { l -> minuteOf(l.start, day).let { Triple(l, it, maxOf(minuteOf(l.end, day), it + 30)) } })
                    }
                    val minute = minuteOf(now, today)
                    if (day == today && minute in first * 60..last * 60) Box(Modifier.offset(y = y(minute) - 1.dp).fillMaxWidth().height(2.dp).background(Tokens.accent))
                    for (p in placed) Block(p.item, now, Modifier.offset(maxWidth / p.lanes * p.lane, y(p.from)).size(maxWidth / p.lanes, y(p.to) - y(p.from)))
                }
            }
        }
    }
}

/** Minutes since [day] began; a class that ends at midnight ends at 24:00. */
private fun minuteOf(time: LocalDateTime, day: LocalDate) = ChronoUnit.MINUTES.between(day.atStartOfDay(), time).toInt()

@Composable
private fun Block(lesson: Lesson, now: LocalDateTime, modifier: Modifier) {
    val here = lesson.isNow(now)
    val past = lesson.isPast(now)
    fun color(usual: Color) = if (here) Tokens.onAccent else if (past) Tokens.text2 else usual
    val bar = if (here) Tokens.onAccent else Tokens.courses[lesson.color].copy(alpha = if (past) 0.5f else 1f)
    Column(
        modifier.padding(horizontal = 3.dp, vertical = 2.dp).clip(Tokens.radiusSm).background(if (here) Tokens.accent else if (past) Tokens.fill2 else Tokens.event)
            .drawBehind { 6.dp.toPx().let { drawRoundRect(bar, Offset(it, it), Size(3.dp.toPx(), (size.height - 2 * it).coerceAtLeast(0f)), CornerRadius(2.dp.toPx())) } }
            .padding(start = 14.dp, top = 4.dp, end = 6.dp)
            .clearAndSetSemantics { contentDescription = listOf(lesson.time, lesson.name ?: lesson.course, lesson.detail, lesson.room).filter { it.isNotEmpty() }.joinToString() },
    ) {
        val small = Type.s12.copy(lineHeight = 16.2.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OneLine(lesson.course, color(Tokens.text1), small.semibold())
            OneLine(lesson.type, color(Tokens.text2), small)
        }
        OneLine(lesson.time, color(Tokens.textOnPage), small.tabular())
        OneLine(lesson.room, color(Tokens.textOnPage), small)
    }
}

// ---------------------------------------------------------------- exams, deadlines, course units and fees

@Composable
private fun ExamRow(exam: Exam) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.widthIn(min = 44.dp).background(Tokens.well, Tokens.radiusSm).padding(horizontal = 6.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(shortMonth(exam.date), color = Tokens.text3, style = Type.s12.copy(lineHeight = 14.4.sp))
            Text("${exam.date.dayOfMonth}", style = Type.h16.tabular().copy(lineHeight = 19.2.sp))
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(Tokens.courses[exam.color])
                if (exam.course.isNotEmpty()) Text(exam.course, style = Type.s13.semibold())
                OneLine(exam.season, Tokens.text3, Type.s12, Modifier.weight(1f))
                Text(exam.countdown, color = if (exam.soon) Tokens.warning else Tokens.text2, style = Type.s13.tabular())
            }
            OneLine(exam.name, Tokens.text1, Type.s14)
            Text(exam.detail, color = Tokens.text3, style = Type.s12)
        }
    }
}

@Composable
private fun DeadlineRow(deadline: Deadline) {
    val links = LocalUriHandler.current
    val open = deadline.link?.let { link -> Modifier.clickable(onClickLabel = "open in Moodle", role = Role.Button) { links.open(link) } } ?: Modifier
    Row(Modifier.fillMaxWidth().then(open).padding(horizontal = 16.dp, vertical = 12.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Row(Modifier.widthIn(min = 56.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Dot(Tokens.courses[deadline.color])
            Text(deadline.course, color = Tokens.text2, style = Type.s12.semibold())
        }
        Column(Modifier.weight(1f)) {
            Text(deadline.title, style = Type.s14, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(deadline.due, color = Tokens.text3, style = Type.s12)
        }
        Text(deadline.countdown, color = if (deadline.late) Tokens.danger else if (deadline.soon) Tokens.warning else Tokens.text2, style = Type.s13.tabular())
    }
}

@Composable
private fun UnitCard(unit: CourseUnit, modifier: Modifier) {
    Column(modifier.glass().padding(16.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Dot(Tokens.courses[unit.color])
            Text(unit.acronym, Modifier.weight(1f), style = Type.s14.semibold())
            if (unit.grade.isNotEmpty()) {
                Text("Grade", color = Tokens.text3, style = Type.s12)
                Text(unit.grade, style = Type.s13.medium().tabular())
            }
        }
        Text(unit.name, color = Tokens.text2, style = Type.s13.copy(lineHeight = 18.2.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (unit.detail.isNotEmpty()) Text(unit.detail, Modifier.padding(top = 4.dp), color = Tokens.text3, style = Type.s12)
    }
}

@Composable
private fun MoneyCard(label: String, amount: String, note: String, modifier: Modifier, owed: Boolean = false, more: @Composable () -> Unit = {}) {
    Column(modifier.glass().padding(16.dp), Arrangement.spacedBy(2.dp)) {
        Text(label, color = Tokens.text3, style = Type.s12)
        Text(amount, color = if (owed) Tokens.danger else Tokens.text1, style = Type.h28.semibold().tabular().copy(lineHeight = 35.sp))
        Text(note, color = Tokens.text2, style = Type.s13)
        more()
    }
}

@Composable
private fun FeesCard(fees: Fees, modifier: Modifier) = MoneyCard("Tuition fees", fees.balance, fees.note, modifier, fees.owed) {
    fees.unpaid.forEachIndexed { i, payment ->
        HorizontalDivider(Modifier.padding(top = if (i == 0) 12.dp else 6.dp), color = Tokens.border)
        Row(Modifier.padding(top = 6.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                OneLine(payment.description, Tokens.text1, Type.s13)
                payment.due?.let { Text(it, color = if (payment.late) Tokens.danger else Tokens.text3, style = Type.s12) }
            }
            Text(payment.amount, style = Type.s13.medium().tabular(), textAlign = TextAlign.End)
        }
    }
}
