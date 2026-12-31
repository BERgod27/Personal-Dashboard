package com.bergod27.day.core

import java.time.LocalDate
import kotlin.math.max
import kotlinx.serialization.json.JsonObject

/** One thing on a day's schedule. [source] names the module that owns it; null means it can be edited. */
data class DayEvent(
    val id: String,
    val title: String,
    val start: String? = null,
    val end: String? = null,
    val category: Category,
    val weekly: Boolean = false,
    val sample: Boolean = false,
    val source: String? = null,
    internal val notes: String = "",
)

data class DayTask(
    val id: String,
    val title: String,
    val due: LocalDate?,
    val done: Boolean,
    val category: Category,
    val sample: Boolean = false,
    val source: String? = null,
    val created: String = "",
)

/** Everything that lands on a day: the planner, classes and exams, workouts and planned meals. */
class Agenda(private val planner: Planner, private val meals: Meals, uni: JsonObject?) {
    private val classes = uni?.objects("classes").orEmpty().groupBy { it.text("start")?.take(10) }
    private val exams = uni?.objects("exams").orEmpty().groupBy { it.text("start")?.take(10) }
    private val deadlines = uni?.objects("deadlines").orEmpty().groupBy { it.text("due")?.take(10) }

    fun events(day: LocalDate): List<DayEvent> {
        val own = planner.events.filter { it.occursOn(day) }
            .map { DayEvent(it.id, it.title, it.start, it.end, it.category, it.weekly, it.sample, notes = it.notes) }
        return (own + uniEvents(day) + planner.workouts(day) + meals.schedule(day)).sortedBy { it.start.orEmpty() }
    }

    fun tasks(day: LocalDate, today: LocalDate): List<DayTask> {
        val own = planner.tasks.filter { it.showsOn(day, today) }
            .map { DayTask(it.id, it.title, it.due, it.done, it.category, it.sample, created = it.created) }
        return own + deadlines[day.toString()].orEmpty().map { d ->
            val course = d.text("course").orEmpty()
            DayTask(
                id = d.text("id").orEmpty(),
                title = (if (course.isEmpty()) "" else "$course: ") + "${d.text("title")} (${time(d.text("due"))})",
                due = day, done = false, category = Category.UNI, source = "Moodle",
            )
        }
    }

    private fun uniEvents(day: LocalDate): List<DayEvent> {
        val key = day.toString()
        return classes[key].orEmpty().map { c ->
            val name = listOfNotNull(c.text("course"), c.text("type")).filter { it.isNotEmpty() }.joinToString(" ")
            val room = c.text("room").orEmpty()
            uniEvent(c, if (room.isEmpty()) name else "$name · $room", timed = true)
        } + exams[key].orEmpty().map { x ->
            val rooms = x.strings("rooms")
            val name = x.text("course").orEmpty().ifEmpty { x.text("course_name").orEmpty() }
            uniEvent(x, "Exam: $name" + if (rooms.isEmpty()) "" else " · ${rooms.joinToString()}", timed = !x.flag("all_day"))
        }
    }

    private fun uniEvent(item: JsonObject, title: String, timed: Boolean) = DayEvent(
        id = item.text("id").orEmpty(), title = title,
        start = if (timed) time(item.text("start")) else null, end = if (timed) time(item.text("end")) else null,
        category = Category.UNI, source = "SIGARRA",
    )

    /** The clock time written in "2026-10-05T08:30+01:00". The server always writes Lisbon time. */
    private fun time(iso: String?): String? = iso?.drop(11)?.take(5)?.ifEmpty { null }
}

/** Something on a timeline, in minutes, with its lane among what it overlaps. */
data class Placed<T>(val item: T, val from: Int, val to: Int, val lane: Int, val lanes: Int)

/** Puts overlapping events side by side. [events] are in order of their start; untimed ones are left out. */
fun placeEvents(events: List<DayEvent>): List<Placed<DayEvent>> = sideBySide(events.mapNotNull { event ->
    val from = minutes(event.start) ?: return@mapNotNull null
    // An event without an end, or with one before its start, is drawn 20 minutes long.
    val to = max(minutes(event.end ?: event.start)?.takeIf { it > 0 } ?: (from + 60), from + 20)
    Triple(event, from, to)
})

/** Things with their start and end in minutes, in order of their start. */
fun <T> sideBySide(items: List<Triple<T, Int, Int>>): List<Placed<T>> {
    val placed = mutableListOf<Placed<T>>()
    val group = mutableListOf<Placed<T>>()   // what overlaps, directly or through one another
    val laneEnds = mutableListOf<Int>()
    fun closeGroup() {
        group.mapTo(placed) { it.copy(lanes = laneEnds.size) }
        group.clear()
        laneEnds.clear()
    }
    for ((item, from, to) in items) {
        if (laneEnds.all { it <= from }) closeGroup()
        var lane = laneEnds.indexOfFirst { it <= from }
        if (lane < 0) { lane = laneEnds.size; laneEnds += to } else laneEnds[lane] = to
        group += Placed(item, from, to, lane, 0)
    }
    closeGroup()
    return placed
}
