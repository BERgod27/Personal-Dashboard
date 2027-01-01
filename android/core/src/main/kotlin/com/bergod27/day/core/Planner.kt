package com.bergod27.day.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.random.Random
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The planner document ("personal-dashboard.v1"), described at the top of js/store.js.
// Planner reads it; the functions below it return the document with one change made.

data class Event(
    val id: String,
    val title: String,
    val date: LocalDate,
    val start: String?,
    val end: String?,
    val category: Category,
    val weekly: Boolean,
    val notes: String,
    val sample: Boolean,
    private val until: LocalDate?,
    private val skip: Set<LocalDate>,
) {
    fun occursOn(day: LocalDate): Boolean = when {
        date == day -> true
        !weekly || day < date -> false
        until != null && day > until -> false
        day in skip -> false
        else -> day.dayOfWeek == date.dayOfWeek
    }
}

data class Task(
    val id: String,
    val title: String,
    val due: LocalDate?,
    val done: Boolean,
    val category: Category,
    val notes: String,
    val sample: Boolean,
    val created: String,
    /** The day it was ticked off, as the web app reads it: the first ten letters of the UTC time. */
    private val doneOn: String?,
) {
    /** Due that day; today also shows what is overdue or undated, and what was ticked off today. */
    fun showsOn(day: LocalDate, today: LocalDate): Boolean = when {
        due == day -> true
        day != today -> false
        due != null && due > today -> false
        else -> !done || doneOn == today.toString()
    }
}

enum class Kind(internal val list: String, val label: String) { EVENT("events", "event"), TASK("tasks", "task") }

class Planner(private val doc: JsonObject) {
    val events: List<Event> = doc.objects(Kind.EVENT.list).mapNotNull(::readEvent)
    val tasks: List<Task> = doc.objects(Kind.TASK.list).mapNotNull(::readTask)
    val hasSamples: Boolean get() = events.any { it.sample } || tasks.any { it.sample }

    fun note(day: LocalDate): String = doc.obj("notes")?.text(day.toString()).orEmpty()

    /** Workouts logged on a day; the web app's workout module owns them. */
    internal fun workouts(day: LocalDate): List<DayEvent> =
        doc.obj("modules")?.obj("workout")?.objects("sessions").orEmpty().filter { it.text("date") == day.toString() }.map {
            val count = (it["exercises"] as? JsonArray)?.size ?: 0
            DayEvent(
                id = "workout-${it.text("id")}",
                title = "${it.text("title").orEmpty().ifEmpty { "Workout" }} · $count exercise${if (count == 1) "" else "s"}",
                category = Category.WORKOUT, source = "workout",
            )
        }

    private fun readEvent(e: JsonObject): Event? {
        return Event(
            id = e.text("id") ?: return null,
            title = e.text("title").orEmpty(),
            date = parseDate(e.text("date")) ?: return null,
            start = e.text("start")?.ifEmpty { null },
            end = e.text("end")?.ifEmpty { null },
            category = Category.of(e.text("category")),
            weekly = e.flag("weekly"),
            notes = e.text("notes").orEmpty(),
            sample = e.flag("sample"),
            until = parseDate(e.text("until")),
            skip = (e["skip"] as? JsonArray).orEmpty().mapNotNull { parseDate((it as? JsonPrimitive)?.content) }.toSet(),
        )
    }

    private fun readTask(t: JsonObject): Task? {
        return Task(
            id = t.text("id") ?: return null,
            title = t.text("title").orEmpty(),
            due = parseDate(t.text("due")),
            done = t.flag("done"),
            category = Category.of(t.text("category")),
            notes = t.text("notes").orEmpty(),
            sample = t.flag("sample"),
            created = t.text("created").orEmpty(),
            doneOn = t.text("doneAt")?.take(10),
        )
    }
}

/** What the item editor holds when Save is pressed. */
data class ItemDraft(
    val kind: Kind,
    val title: String,
    val category: Category,
    val date: LocalDate?,
    val start: String,
    val end: String,
    val weekly: Boolean,
    val notes: String,
)

/** Ids look like the web app's: the time in base 36 and five random letters. */
fun newId(now: Instant = Instant.now()): String =
    now.toEpochMilli().toString(36) + (1..5).map { "0123456789abcdefghijklmnopqrstuvwxyz".random(Random) }.joinToString("")

private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.ROOT).withZone(ZoneOffset.UTC)
internal fun stamp(now: Instant): JsonElement = JsonPrimitive(STAMP.format(now))

fun JsonObject.add(item: QuickItem, id: String, now: Instant): JsonObject =
    if (item.isEvent) addEvent(id, item.title, item.date, item.start, item.end, item.category, item.weekly) else addTask(id, item.title, item.date, item.category, now)

internal fun JsonObject.addEvent(id: String, title: String, date: LocalDate, start: String?, end: String?, category: Category, weekly: Boolean): JsonObject = append(Kind.EVENT, id, mapOf(
    "title" to json(title), "date" to json("$date"), "start" to json(start), "end" to json(end),
    "category" to json(category.id), "weekly" to JsonPrimitive(weekly), "notes" to json(""),
))

internal fun JsonObject.addTask(id: String, title: String, due: LocalDate?, category: Category, now: Instant): JsonObject =
    append(Kind.TASK, id, mapOf("title" to json(title), "due" to json(due?.toString())) + newTask(now) + mapOf("category" to json(category.id), "notes" to json("")))

/**
 * Saves the editor's fields over item [id], or as a new item when there is none. An event turned
 * into a task (or back) is a new item too. [day] is the day on screen, for an event without a date.
 */
fun JsonObject.save(draft: ItemDraft, id: String?, was: Kind, day: LocalDate, newId: String, now: Instant): JsonObject {
    val common = mapOf("title" to json(draft.title), "category" to json(draft.category.id), "notes" to json(draft.notes))
    val fields = if (draft.kind == Kind.EVENT) {
        val end = if (draft.end > draft.start) draft.end else clock((minutes(draft.start) ?: 0) + 60)
        common + mapOf(
            "date" to json((draft.date ?: day).toString()), "start" to json(draft.start), "end" to json(end),
            "weekly" to JsonPrimitive(draft.weekly),
        )
    } else {
        common + mapOf("due" to json(draft.date?.toString()))
    }
    if (id != null && draft.kind == was && objects(was.list).any { it.text("id") == id }) {
        return change(was, id) { it.with(*fields.toList().toTypedArray(), "sample" to null) }
    }
    val rest = if (id != null) delete(was, id) else this
    return rest.append(draft.kind, newId, if (draft.kind == Kind.TASK) newTask(now) + fields else fields)
}

fun JsonObject.setDone(taskId: String, done: Boolean, now: Instant): JsonObject = change(Kind.TASK, taskId) {
    it.with("done" to JsonPrimitive(done), "doneAt" to if (done) stamp(now) else json(null))
}

fun JsonObject.delete(kind: Kind, id: String): JsonObject = filter(kind) { it.text("id") != id }

/** Takes a weekly event off one day. Its first day moves a week on instead, to a day not skipped. */
fun JsonObject.skipDay(eventId: String, day: LocalDate): JsonObject = change(Kind.EVENT, eventId) { e ->
    val skip = (e["skip"] as? JsonArray).orEmpty()
    if (e.text("date") == day.toString()) {
        var next = day.plusWeeks(1)
        while (json(next.toString()) in skip) next = next.plusWeeks(1)
        e.with("date" to json(next.toString()))
    } else {
        e.with("skip" to JsonArray(skip + json(day.toString())))
    }
}

fun JsonObject.setNote(day: LocalDate, note: String): JsonObject =
    with("notes" to (obj("notes") ?: EMPTY).with(day.toString() to if (note.isBlank()) null else json(note)))

fun JsonObject.removeSamples(): JsonObject = Kind.entries.fold(this) { doc, kind -> doc.filter(kind) { !it.flag("sample") } }

private fun newTask(now: Instant): Map<String, JsonElement> =
    mapOf("done" to JsonPrimitive(false), "doneAt" to json(null), "created" to stamp(now))

private fun JsonObject.list(kind: Kind): List<JsonElement> = (get(kind.list) as? JsonArray).orEmpty()

internal fun JsonObject.append(kind: Kind, id: String, fields: Map<String, JsonElement>): JsonObject =
    with(kind.list to JsonArray(list(kind) + JsonObject(mapOf("id" to json(id)) + fields)))

private fun JsonObject.filter(kind: Kind, keep: (JsonObject) -> Boolean): JsonObject =
    with(kind.list to JsonArray(list(kind).filter { it !is JsonObject || keep(it) }))

internal fun JsonObject.change(kind: Kind, id: String, change: (JsonObject) -> JsonObject): JsonObject =
    with(kind.list to JsonArray(list(kind).map { if (it is JsonObject && it.text("id") == id) change(it) else it }))
