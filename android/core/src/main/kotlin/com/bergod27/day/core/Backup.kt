package com.bergod27.day.core

import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// "Data and backup", like js/store.js: the whole planner as a text to keep. That is every event, task, note and
// workout. The meals are a document of their own, with a backup of their own (Meals.kt).

private val BLANK = parseObject("""{"schema":1,"events":[],"tasks":[],"notes":{},"modules":{}}""")!!

/** A planner with nothing in it. */
fun blankPlanner(): JsonObject = BLANK

/** Everything in the planner, to keep or to take somewhere else. */
fun plannerBackup(planner: JsonObject, now: Instant = Instant.now(), pretty: Boolean = true): String =
    JsonObject(mapOf("exported" to stamp(now)) + planner.parts()).toText(pretty)

/** The planner in a backup; null when the text is something else, or not all of it. */
fun readPlannerBackup(text: String): JsonObject? = readBackup(text)?.takeIf { it["events"] is JsonArray || it["tasks"] is JsonArray }?.parts()

/** With every part that a planner has, and nothing else. */
private fun JsonObject.parts() = JsonObject(BLANK.mapValues { (name, empty) -> this[name]?.takeIf { it::class == empty::class && name != "schema" } ?: empty })

/** What is in a planner, in words. */
fun contents(planner: JsonObject): String {
    val notes = planner.obj("notes").orEmpty().values.count { (it as? JsonPrimitive)?.contentOrNull?.isNotBlank() == true }
    return "${plural(planner.objects("events").size, "event")}, ${plural(planner.objects("tasks").size, "task")}, ${plural(notes, "note")} and ${plural(planner.log().objects("sessions").size, "workout")}"
}
