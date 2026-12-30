package com.bergod27.day.core

import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlinx.serialization.json.JsonObject

// What the Uni page shows, worked out from the data the server syncs from SIGARRA and Moodle
// ("uni/1", described in modules/uni/README.md). It follows modules/uni/panel.js (UniParityTest).

/** A class. [name] is the course's full name and [color] its number among the page's course colours. */
class Lesson(
    val course: String, val color: Int, val type: String, val name: String?, val detail: String, val room: String,
    val start: LocalDateTime, val end: LocalDateTime,
) {
    val time: String get() = "${CLOCK.format(start)}–${CLOCK.format(end)}"
    fun isNow(now: LocalDateTime) = now >= start && now < end
    fun isPast(now: LocalDateTime) = end <= now
    fun left(now: LocalDateTime) = "Now · ends in ${roundTo(hours(now, end) * 60).toInt().coerceAtLeast(1)} min"
}

class Exam(val course: String, val color: Int, val season: String, val name: String, val date: LocalDate, val detail: String, val countdown: String, val soon: Boolean)

class Deadline(val course: String, val color: Int, val title: String, val link: String?, val due: String, val countdown: String, val soon: Boolean, val late: Boolean)

class CourseUnit(val acronym: String, val color: Int, val name: String, val grade: String, val detail: String)

class Profile(val initials: String, val name: String, val programme: String, val tags: String)

/** A small label, a number and what it counts. */
class Stat(val label: String, val value: String, val note: String)

class Fees(val balance: String, val owed: Boolean, val note: String, val unpaid: List<Payment>)
class Payment(val description: String, val due: String?, val late: Boolean, val amount: String)

/** A source that did not sync, or only in part. */
class SyncProblem(val title: String, val text: String, val failed: Boolean)

class Uni(private val doc: JsonObject) {
    private val classes = doc.objects("classes")
    private val courses = doc.objects("courses")
    private val exams = doc.objects("exams")
    private val deadlines = doc.objects("deadlines")

    /** One colour per course, the same everywhere on the page. */
    private val colors: Map<String, Int> =
        (courses.map { it.text("acronym") } + (classes + exams + deadlines).map { it.text("course") })
            .filterNot { it.isNullOrEmpty() }.distinct().withIndex().associate { (i, code) -> code!! to i % 8 }

    /** Full names by course code: from the course units, or else an exam or a class. */
    private val names: Map<String, String> =
        ((classes.asReversed() + exams.asReversed()).map { it.text("course") to it.text("course_name") } + courses.map { it.text("acronym") to it.text("name") })
            .mapNotNull { (code, name) -> if (code.isNullOrEmpty() || name.isNullOrEmpty()) null else code to name }.toMap()   // the last one stays

    private val lessons: Map<LocalDate, List<Lesson>> = classes.mapNotNull { c ->
        val course = c.text("course").orEmpty()
        val type = c.text("type").orEmpty()
        Lesson(
            course, color(course), type, names[course], detail(TYPES[type] ?: type, c.text("teacher_name").orEmpty().ifEmpty { c.text("teacher") }, c.text("group")),
            c.text("room").orEmpty(), time(c.text("start")) ?: return@mapNotNull null, time(c.text("end")) ?: return@mapNotNull null,
        )
    }.sortedBy { it.start }.groupBy { it.start.toLocalDate() }

    private fun color(course: String?) = colors[course] ?: 0

    fun lessons(day: LocalDate): List<Lesson> = lessons[day].orEmpty()

    /** Where the timetable opens: today, or next Monday on a weekend without classes. */
    fun openingDay(today: LocalDate): LocalDate = if (today.weekday >= 5 && lessons(today).isEmpty()) monday(today).plusWeeks(1) else today

    /** Monday to Friday, and the days of the weekend that have classes or are [chosen]. */
    fun weekOf(chosen: LocalDate): List<LocalDate> = (0L..6L).map { monday(chosen).plusDays(it) }.filter { it.weekday < 5 || it == chosen || it in lessons }

    /** "28 Sept – 4 Oct · 9 classes" */
    fun weekLabel(chosen: LocalDate): String = monday(chosen).let { first ->
        "${MONTH_DAY.format(first)} – ${MONTH_DAY.format(first.plusDays(6))} · ${plural((0L..6L).sumOf { lessons(first.plusDays(it)).size }, "class", "classes")}"
    }

    val profile: Profile = (doc.obj("profile") ?: EMPTY).let { p ->
        val programme = p.objects("programmes").firstOrNull() ?: EMPTY
        val name = p.text("name").orEmpty().ifEmpty { "Uni" }
        val initials = name.split(Regex("\\s+")).mapNotNull { it.firstOrNull() }.filter { it.isUpperCase() }
        Profile(
            initials = if (initials.size > 1) "${initials.first()}${initials.last()}" else "${initials.firstOrNull() ?: "U"}",
            name = name, programme = programme.text("name").orEmpty(),
            tags = detail(
                programme.text("acronym"), programme.text("year")?.let { year -> year.toIntOrNull()?.let { "${ordinal(it)} year" } ?: year },
                p.strings("faculties").joinToString().uppercase(), p.text("number")?.ifEmpty { null }?.let { "up" + it.removePrefix("up").removePrefix("UP") },
            ),
        )
    }

    fun stats(now: LocalDateTime): List<Stat> {
        val left = lessons(now.toLocalDate()).count { it.end > now }
        val due = deadlines.count { d -> time(d.text("due"))?.let { it >= now && it <= now.plusDays(7) } == true }
        val exam = coming(now).firstOrNull()
        val days = exam?.let { (_, start) -> daysTo(start, now).coerceAtLeast(0) }
        return listOf(
            Stat("Today", "$left", "${plural(left, "class", "classes").substringAfter(' ')} left"),
            Stat("Next 7 days", "$due", "due"),
            Stat("Next exam", if (days == null) "–" else if (days == 0) "Today" else plural(days, "day"), exam?.first?.run { text("course").orEmpty().ifEmpty { "Exam" } } ?: "None scheduled"),
        )
    }

    val synced: String
        get() {
            val at = time(doc.text("generated_at"))
            val from = doc.obj("sources").orEmpty().keys.joinToString(" and ") { if (it == "manual") "your timetable" else SOURCES[it] ?: it }
            return (if (at == null) "Not synced yet" else "Synced ${shortDay(at.toLocalDate())}, ${CLOCK.format(at)}") + if (from.isEmpty()) "" else " from $from"
        }

    val problems: List<SyncProblem>
        get() {
            val sources = doc.obj("sources").orEmpty().mapNotNull { (id, source) -> (source as? JsonObject)?.let { (SOURCES[id] ?: id) to it } }
            return sources.filter { !it.second.flag("ok") }.map { (name, s) ->
                SyncProblem("$name did not sync.", s.text("error").orEmpty() + if (s.text("synced_at").isNullOrEmpty()) "" else " Showing the last good data.", failed = true)
            } + sources.filter { it.second.flag("ok") && it.second.strings("warnings").isNotEmpty() }.map { (name, s) ->
                SyncProblem("Part of $name was not refreshed.", "${s.strings("warnings").joinToString("; ")}. Showing the last good data.", failed = false)
            }
        }

    /** Exams that are not over, with their start, soonest first. */
    private fun coming(now: LocalDateTime): List<Pair<JsonObject, LocalDateTime>> = exams.mapNotNull { x ->
        val start = time(x.text("start")) ?: return@mapNotNull null
        if ((time(x.text("end")) ?: start) > now) x to start else null
    }.sortedBy { it.second }

    fun exams(now: LocalDateTime): List<Exam> = coming(now).take(6).map { (x, start) ->
        val days = daysTo(start, now)
        val course = x.text("course").orEmpty()
        val rooms = x.strings("rooms")
        Exam(
            course, color(course), SEASONS[x.text("season")] ?: x.text("season_name").orEmpty(),
            name = x.text("course_name").orEmpty().ifEmpty { names[course] ?: course }, date = start.toLocalDate(),
            detail = detail(
                WEEKDAY.format(start), if (x.flag("all_day")) "Time not set yet" else "${CLOCK.format(start)}–${time(x.text("end"))?.let(CLOCK::format)}",
                if (rooms.isEmpty()) null else "Rooms ${rooms.joinToString()}",
            ),
            countdown = if (now >= start) "now" else if (days == 0) until(start, now) else if (days == 1) "tomorrow" else "in $days days",
            soon = days <= 2,
        )
    }

    /** The next two weeks, and what was missed in the last two days. */
    fun deadlines(now: LocalDateTime): List<Deadline> = deadlines.mapNotNull { d -> time(d.text("due"))?.let { d to it } }
        .filter { (_, due) -> due >= now.minusDays(2) && due <= now.plusDays(DEADLINE_DAYS) }.sortedBy { it.second }.map { (d, due) ->
            val course = d.text("course").orEmpty()
            Deadline(
                course.ifEmpty { "–" }, color(course), d.text("title").orEmpty(),
                link = d.text("url")?.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) },
                due = "${shortDay(due.toLocalDate())}, ${CLOCK.format(due)}", countdown = until(due, now), soon = due >= now && hours(now, due) < 48, late = due < now,
            )
        }

    val units: List<CourseUnit>
        get() = courses.map { u ->
            CourseUnit(
                u.text("acronym").orEmpty().ifEmpty { u.text("code").orEmpty() }, color(u.text("acronym")), u.text("name").orEmpty(), u.text("grade").orEmpty(),
                detail(u.text("ects")?.let { "$it ECTS" }, u.text("semester"), u.text("year")?.ifEmpty { null }?.let { "Year $it" }),
            )
        }

    /** "4 this year · 24 ECTS" */
    val unitCount: String
        get() = "${courses.size} this year" + courses.sumOf { it.number("ects") ?: 0.0 }.let { if (it > 0) " · ${plain(it)} ECTS" else "" }

    fun fees(now: LocalDateTime): Fees? {
        val fees = doc.obj("finance")?.obj("fees") ?: return null
        val balance = fees.number("balance_value")
        val unpaid = fees.objects("unpaid")
        val owed = if (balance != null) balance < 0 else unpaid.isNotEmpty()
        val next = parseDate(fees.text("next_due"))
        return Fees(
            balance = fees.text("balance").orEmpty().ifEmpty { balance?.let(::euros) ?: "Nothing owed" }, owed = owed,
            note = if (!owed) "All paid up" else if (next != null) "Next payment by ${shortDay(next)}" else "Payment pending",
            unpaid = unpaid.take(4).map { p ->
                val due = parseDate(p.text("deadline"))
                val late = due != null && due < now.toLocalDate()
                Payment(p.text("description").orEmpty(), due?.let { "${if (late) "was due" else "due"} ${shortDay(it)}" }, late, p.number("amount_due")?.let(::euros).orEmpty())
            },
        )
    }

    val printBalance: String? get() = doc.obj("finance")?.text("print_balance")?.ifEmpty { null }

    companion object {
        const val DEADLINE_DAYS = 14L
    }
}

private val SEASONS = mapOf(
    "MT" to "Mini-test", "EN" to "Normal season", "ER" to "Resit season", "EC" to "Completion season", "EE" to "Special season", "EAE" to "Special season",
)
private val SOURCES = mapOf("sigarra" to "SIGARRA", "moodle" to "Moodle", "manual" to "Your timetable")
private val TYPES = mapOf(
    "T" to "Lecture", "TP" to "Theory-practical", "PL" to "Lab", "P" to "Practical", "OT" to "Tutorial", "S" to "Seminar", "E" to "Internship",
)

private val CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
private val WEEKDAY = DateTimeFormatter.ofPattern("EEE", Locale.UK)
private val SHORT_DAY = DateTimeFormatter.ofPattern("EEEE d MMM", Locale.UK)
private val MONTH_DAY = DateTimeFormatter.ofPattern("d MMM", Locale.UK)

/** "Friday 4 Sept" */
private fun shortDay(day: LocalDate) = SHORT_DAY.format(day)

fun monday(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/** The date and time written in "2026-10-05T08:30+01:00". The server always writes Lisbon time. */
private fun time(iso: String?): LocalDateTime? = try {
    iso?.let { LocalDateTime.parse(it.take(16)) }
} catch (e: DateTimeException) {
    null
}

private fun hours(from: LocalDateTime, to: LocalDateTime) = ChronoUnit.SECONDS.between(from, to) / 3600.0
private fun daysTo(day: LocalDateTime, now: LocalDateTime) = ChronoUnit.DAYS.between(now.toLocalDate(), day.toLocalDate()).toInt()

private fun until(due: LocalDateTime, now: LocalDateTime): String {
    val h = hours(now, due)
    val days = roundTo(h / 24).toInt()
    return when {
        h < 0 -> "overdue"
        h < 1 -> "in ${roundTo(h * 60).toInt().coerceAtLeast(1)} min"
        h < 24 -> "in ${roundTo(h).toInt()}h"
        days == 1 -> "tomorrow"
        else -> "in $days days"
    }
}

/** What there is of these, with dots between. */
private fun detail(vararg parts: String?) = parts.filterNot { it.isNullOrEmpty() }.joinToString(" · ")

fun plural(count: Int, one: String, many: String = one + "s") = "$count ${if (count == 1) one else many}"

private fun ordinal(n: Int) = "$n" + if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }

/** "6" and "7.5", without needless zeros. */
internal fun plain(value: Double): String = value.toBigDecimal().stripTrailingZeros().toPlainString()

/** "-69,70 €", as in Portugal. */
private fun euros(value: Double) = String.format(Locale.ROOT, "%.2f", value).replace('.', ',') + "\u00a0€"
