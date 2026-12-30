package com.bergod27.day.core

import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Workouts as files: the backup, and spreadsheets (CSV) from this app, Strong, Hevy and FitNotes.
// The web app's side of this is modules/workouts/transfer.js.

private val PRETTY = Json { prettyPrint = true }

/** The whole log, to keep or to take somewhere else. */
fun workoutBackup(planner: JsonObject, pretty: Boolean = true): String =
    planner.log().let { if (pretty) PRETTY.encodeToString(JsonObject.serializer(), it) else it.toString() }

/** What was found in a file: workouts that are not in the log yet, and what to say about it. */
class WorkoutImport internal constructor(private val sessions: List<JsonObject>, val message: String) {
    val isEmpty: Boolean get() = sessions.isEmpty()
    fun into(planner: JsonObject): JsonObject = planner.addWorkouts(sessions)
}

/** Reads a backup or a spreadsheet. */
fun Workouts.import(text: String, now: Instant = Instant.now()): WorkoutImport {
    val content = text.trim('\uFEFF', ' ', '\n', '\r', '\t')
    return if (content.isEmpty() || content.startsWith('{') || content.startsWith('[')) importBackup(content) else importCsv(text, now)
}

private fun Workouts.importBackup(text: String): WorkoutImport {
    val json = parseObject(text)
    // A backup of the whole dashboard has the workouts further in.
    val log = listOfNotNull(json, json?.obj("modules")?.obj("workout")).find { it["sessions"] is JsonArray }
        ?: return WorkoutImport(emptyList(), "That is not a workouts backup")
    val known = all.mapTo(HashSet()) { it.id }
    val new = log.objects("sessions").filter { !it.text("date").isNullOrEmpty() && it["exercises"] is JsonArray }
        .map { if (it.text("id").isNullOrEmpty()) it.with("id" to json(newId())) else it }.filter { known.add(it.text("id")!!) }
    return WorkoutImport(new, "Imported ${plural(new.size, "workout")}")
}

private fun Workouts.importCsv(text: String, now: Instant): WorkoutImport {
    val file = try {
        readCsv(text, unit)
    } catch (e: Failure) {
        return WorkoutImport(emptyList(), "Could not read that CSV. ${e.message}")
    }
    val ids = all.mapTo(HashSet()) { it.id }
    val known = all.mapTo(HashSet()) { w -> signature(w.date.toString(), w.exercises.map { it.key to it.sets.size }) }
    val new = file.sessions.filter { s ->
        // The same day, exercises and number of sets: the same workout once more.
        val signature = signature(s.text("date")!!, s.objects("exercises").map { nameKey(it.text("name")!!) to it.objects("sets").size })
        s.text("id") !in ids && signature !in known && ids.add(s.text("id")!!) && known.add(signature)
    }.mapIndexed { i, s -> s.with("createdAt" to JsonPrimitive(now.toEpochMilli() + i)) }
    val twice = file.sessions.size - new.size
    val from = if (file.format in APPS) " from ${file.format}" else ""
    return WorkoutImport(new, listOfNotNull(
        if (new.isEmpty()) "Nothing new to import" else "Imported ${plural(new.size, "workout")}$from",
        if (twice > 0) "$twice already in your log" else null, if (file.skipped > 0) "${plural(file.skipped, "row")} skipped" else null,
    ).joinToString(" · "))
}

private fun signature(date: String, exercises: List<Pair<String, Int>>) = Triple(date, exercises.map { it.first }.sorted(), exercises.sumOf { it.second })

// ---------------------------------------------------------------- writing

/** One line for each set. */
fun Workouts.toCsv(): String = buildList {
    add(listOf("date", "workout", "duration_min", "exercise", "set", "warmup", "weight_$unit", "reps", "distance_$distanceUnit", "time_min", "notes", "session_id"))
    for (w in all.asReversed()) for (ex in w.exercises) ex.sets.forEachIndexed { i, set ->
        fun number(value: Double, show: Boolean) = if (show) plain(value) else ""
        add(listOf(
            w.date.toString(), w.title, number(w.minutes, w.minutes > 0), ex.name, "${i + 1}", if (set.warmup) "yes" else "",
            number(set.weight, !set.cardio), number(set.reps, !set.cardio), number(set.distance, set.distance > 0), number(set.minutes, set.minutes > 0), w.notes, w.id,
        ))
    }
}.joinToString("") { row -> row.joinToString(",", postfix = "\r\n", transform = ::cell) }

private val FORMULA = Regex("^[=+\\-@\t\r]")
private val NUMBER = Regex("[+-]?\\d+(\\.\\d+)?")

/** A text that starts like a formula gets an apostrophe, or a spreadsheet would run it. */
private fun cell(text: String): String {
    val safe = if (FORMULA.containsMatchIn(text) && !NUMBER.matches(text)) "'$text" else text
    return if (safe.any { it in "\",\n\r" }) "\"${safe.replace("\"", "\"\"")}\"" else safe
}

// ---------------------------------------------------------------- reading

internal class CsvFile(val sessions: List<JsonObject>, val format: String, val skipped: Int)

private val APPS = setOf("Strong", "Hevy", "FitNotes")

/** What the columns are called in the files of the different apps, and in spreadsheets kept by hand. The first name found wins. */
private val COLUMNS = mapOf(
    "exercise" to listOf("exercise", "exercise name", "exercise title", "exercicio"),
    "date" to listOf("date", "workout date", "entry date", "start time", "data"),
    "end" to listOf("end time"),
    "workout" to listOf("workout", "workout name", "title", "treino"),
    "durationMin" to listOf("duration min"),
    "duration" to listOf("duration"),
    "setIndex" to listOf("set", "set order", "set index"),
    "setType" to listOf("set type"),
    "warmup" to listOf("warmup", "warm up"),
    "weightKg" to listOf("weight kg", "weight kgs"),
    "weightLb" to listOf("weight lb", "weight lbs"),
    "weight" to listOf("weight", "peso", "carga"),
    "weightUnit" to listOf("weight unit"),
    "reps" to listOf("reps", "repetitions", "repeticoes"),
    "distanceKm" to listOf("distance km"),
    "distanceMi" to listOf("distance mi"),
    "distance" to listOf("distance"),
    "distanceUnit" to listOf("distance unit"),
    "seconds" to listOf("seconds", "duration seconds"),
    "minutes" to listOf("time min", "duration minutes"),
    "time" to listOf("time"),
    "notes" to listOf("workout notes", "notes", "description", "comment", "notas"),
    "id" to listOf("session id"),
)

private const val KG_PER_LB = 0.45359237
private const val KM_PER_MI = 1.609344
private val NOT_IN_A_NAME = Regex("[^a-z0-9]+")
private val YES = Regex("yes|true|1|y|x")

internal fun readCsv(text: String, unit: String): CsvFile {
    val rows = parseCsv(text)
    if (rows.size < 2) throw Failure("No rows found")
    val header = rows[0].map { fold(it).replace(NOT_IN_A_NAME, " ").trim() }
    val columns = HashMap<String, Int>()
    for ((field, names) in COLUMNS) names.map(header::indexOf).firstOrNull { it >= 0 && it !in columns.values }?.let { columns[field] = it }
    if ("exercise" !in columns || "date" !in columns) throw Failure("Needs a date column and an exercise column")
    val format = format(header)

    class Session(val id: String, val date: LocalDate, val title: String, val start: LocalDateTime?) {
        var notes = ""
        var end: LocalDateTime? = null
        var minutes = 0.0
        val exercises = LinkedHashMap<String, Pair<String, MutableList<JsonObject>>>()
    }
    val sessions = LinkedHashMap<List<Any?>, Session>()
    var skipped = 0
    for (cells in rows.drop(1)) {
        val row = CsvRow(cells, columns, unit)
        val name = tidy(row["exercise"])
        val (date, time) = parseWhen(row["date"]) ?: (null to null)
        if (name.isEmpty() || date == null) { skipped++; continue }
        if (row["setIndex"].equals("rest timer", ignoreCase = true)) continue   // Strong writes its rest timers as rows
        val set = row.set() ?: run { skipped++; null } ?: continue

        val id = row["id"]
        val title = row["workout"]
        // Without an id, a workout is a day and a name; two of the same on one day start at different times.
        val key = if (id.isNotEmpty()) listOf(id) else listOf(date, title, time.takeIf { format == "Hevy" || format == "Strong" })
        val session = sessions.getOrPut(key) { Session(id.ifEmpty { newId() }, date, title, time?.let(date::atTime)) }
        if (session.notes.isEmpty()) session.notes = row["notes"]
        parseWhen(row["end"])?.let { (day, end) -> if (end != null) session.end = day.atTime(end) }
        if (session.minutes == 0.0) session.minutes = if (row["durationMin"].isNotEmpty()) row.number("durationMin") else parseMinutes(row["duration"])
        session.exercises.getOrPut(nameKey(name)) { name to ArrayList() }.second += set
    }
    return CsvFile(sessions.values.map { s ->
        val end = s.end
        val minutes = roundTo(if (s.minutes > 0) s.minutes else if (s.start != null && end != null) Duration.between(s.start, end).toMillis() / 60_000.0 else 0.0)
        JsonObject(mapOf(
            "id" to json(s.id), "date" to json(s.date.toString()), "title" to json(s.title), "notes" to json(s.notes),
            "exercises" to JsonArray(s.exercises.values.map { (name, sets) -> JsonObject(mapOf("name" to json(name), "sets" to JsonArray(sets))) }),
        ) + if (minutes in 1.0..600.0) mapOf("duration" to jsonNumber(minutes)) else emptyMap())
    }, format, skipped)
}

private fun format(header: List<String>): String {
    fun has(name: String) = header.any { name in it }
    return when {
        has("session id") && (has("weight kg") || has("weight lb")) -> "Dashboard"
        has("exercise title") && has("start time") -> "Hevy"
        has("workout name") && has("set order") -> "Strong"
        has("category") && (has("weight unit") || has("weight kg") || has("weight lbs")) -> "FitNotes"
        else -> "CSV"
    }
}

private class CsvRow(private val cells: List<String>, private val columns: Map<String, Int>, private val unit: String) {
    // The apostrophe is the one toCsv() puts before a text that looks like a formula.
    operator fun get(field: String): String = columns[field]?.let(cells::getOrNull).orEmpty().trim().let { if (it.length > 1 && it[0] == '\'' && it[1] in "=+-@") it.drop(1) else it }

    fun number(field: String): Double = LEADING_NUMBER.find(get(field).replaceFirst(',', '.'))?.value?.toDoubleOrNull() ?: 0.0

    private fun weight(): Double {
        val (value, from) = when {
            get("weightKg").isNotEmpty() -> number("weightKg") to "kg"
            get("weightLb").isNotEmpty() -> number("weightLb") to "lb"
            else -> number("weight") to get("weightUnit").lowercase().let { if ("lb" in it) "lb" else if ("kg" in it) "kg" else unit }
        }
        return roundTo(if (from == unit) value else if (from == "lb") value * KG_PER_LB else value / KG_PER_LB, 2)
    }

    private fun distance(): Double {
        val mine = if (unit == "lb") "mi" else "km"
        val name = get("distanceUnit").lowercase()
        val (value, from) = when {
            get("distanceKm").isNotEmpty() -> number("distanceKm") to "km"
            get("distanceMi").isNotEmpty() -> number("distanceMi") to "mi"
            "mi" in name -> number("distance") to "mi"
            name in listOf("m", "meter", "meters", "metre", "metres") -> number("distance") / 1000 to "km"
            else -> number("distance") to if ("km" in name) "km" else mine
        }
        return roundTo(if (from == mine) value else if (from == "mi") value * KM_PER_MI else value / KM_PER_MI, 2)
    }

    private fun minutes(): Double = roundTo(if (get("minutes").isNotEmpty()) number("minutes") else if (get("seconds").isNotEmpty()) number("seconds") / 60 else parseMinutes(get("time")), 2)

    /** The set on this row; null when it has no numbers. */
    fun set(): JsonObject? {
        val reps = roundTo(number("reps"))
        val distance = distance()
        val minutes = minutes()
        val numbers = when {
            reps > 0 -> mapOf("reps" to reps, "weight" to weight())
            distance > 0 || minutes > 0 -> mapOf("km" to distance, "min" to minutes).filterValues { it > 0 }
            else -> return null
        }.mapValues { jsonNumber(it.value) }
        val warmup = "warm" in get("setType").lowercase() || get("setIndex").equals("w", ignoreCase = true) || YES.matches(get("warmup").lowercase())
        return JsonObject(if (warmup) numbers + ("warmup" to JsonPrimitive(true)) else numbers)
    }
}

private val LEADING_NUMBER = Regex("^[+-]?(\\d+\\.?\\d*|\\.\\d+)")

/** Quoted cells with commas, line breaks and doubled quotes in them. A spreadsheet with decimal commas has semicolons between its cells. */
internal fun parseCsv(text: String): List<List<String>> {
    val content = text.removePrefix("\uFEFF")
    val separator = content.lineSequence().first().let { line -> if (line.count { it == ';' } > line.count { it == ',' }) ';' else ',' }
    val rows = ArrayList<List<String>>()
    var row = ArrayList<String>()
    val cell = StringBuilder()
    var quoted = false
    fun endCell() { row += cell.toString(); cell.clear() }
    fun endRow() { endCell(); if (row.any { it.isNotEmpty() }) rows += row; row = ArrayList() }
    var i = 0
    while (i < content.length) {
        val c = content[i]
        when {
            quoted && c == '"' && content.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
            c == '"' -> quoted = !quoted
            quoted -> cell.append(c)
            c == separator -> endCell()
            c == '\n' || c == '\r' -> { endRow(); if (c == '\r' && content.getOrNull(i + 1) == '\n') i++ }
            else -> cell.append(c)
        }
        i++
    }
    endRow()
    return rows
}

private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
private const val TIME = "(?:,? (\\d{1,2}):(\\d{2}))?"
private val ISO = Regex("^(\\d{4})-(\\d{1,2})-(\\d{1,2})(?:[ T](\\d{1,2}):(\\d{2}))?")
private val DAY_MONTH = Regex("^(\\d{1,2}) ([A-Za-z]{3})[a-z]* (\\d{4})$TIME")       // Hevy: "1 Jan 2024, 07:41"
private val MONTH_DAY = Regex("^([A-Za-z]{3})[a-z]* (\\d{1,2}),? (\\d{4})$TIME")      // "Jan 1, 2024"
private val NUMBERS = Regex("^(\\d{1,2})[/.](\\d{1,2})[/.](\\d{4})$TIME")             // the day first, as in Portugal

/** A day, and the time if there is one; null when it is not a date. */
internal fun parseWhen(text: String): Pair<LocalDate, LocalTime?>? {
    fun month(name: String) = (MONTHS.indexOf(name.lowercase()) + 1).toString()
    val (year, month, day, hour, minute) = ISO.find(text)?.destructured?.toList()
        ?: DAY_MONTH.find(text)?.destructured?.let { (d, m, y, h, min) -> listOf(y, month(m), d, h, min) }
        ?: MONTH_DAY.find(text)?.destructured?.let { (m, d, y, h, min) -> listOf(y, month(m), d, h, min) }
        ?: NUMBERS.find(text)?.destructured?.let { (a, b, y, h, min) -> if (b.toInt() > 12) listOf(y, a, b, h, min) else listOf(y, b, a, h, min) }
        ?: return null
    return try {
        LocalDate.of(year.toInt(), month.toInt(), day.toInt()) to if (hour.isEmpty()) null else LocalTime.of(hour.toInt(), minute.toInt())
    } catch (e: DateTimeException) {
        null
    }
}

private val HOURS = Regex("(\\d+(?:\\.\\d+)?)\\s*h", RegexOption.IGNORE_CASE)
private val MINUTES = Regex("(\\d+(?:\\.\\d+)?)\\s*m(?!s)", RegexOption.IGNORE_CASE)
private val SECONDS = Regex("(\\d+(?:\\.\\d+)?)\\s*s", RegexOption.IGNORE_CASE)
private val CLOCK = Regex("^(\\d+):(\\d{2})(?::(\\d{2}))?$")

/** "1h 5m", "45m", "1:05:00", "3900" (seconds) or "65" (minutes), in minutes. */
internal fun parseMinutes(text: String): Double {
    fun part(regex: Regex) = regex.find(text)?.groupValues?.get(1)?.toDouble() ?: 0.0
    val clock = CLOCK.find(text)?.groupValues
    return when {
        text.any { it in "hmsHMS" } && text.any { it.isDigit() } -> part(HOURS) * 60 + part(MINUTES) + part(SECONDS) / 60
        clock != null -> if (clock[3].isEmpty()) clock[1].toDouble() + clock[2].toDouble() / 60 else clock[1].toDouble() * 60 + clock[2].toDouble() + clock[3].toDouble() / 60
        else -> (LEADING_NUMBER.find(text.replaceFirst(',', '.'))?.value?.toDoubleOrNull() ?: 0.0).let { if (it < 600) it else it / 60 }
    }
}
