package com.bergod27.day.core

import java.time.LocalDate
import java.time.YearMonth
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The gym log: the planner document's modules.workout. The web app's modules/workouts/workouts.js
// owns the format; what is counted and said here follows it (WorkoutsParityTest).

/** One set as it was logged: a weight and reps or, for cardio, a distance and minutes. */
class LoggedSet(val weight: Double, val reps: Double, val distance: Double, val minutes: Double, val warmup: Boolean, val cardio: Boolean) {
    /** The estimated one-rep max (Epley). */
    internal val oneRepMax: Double get() = if (reps > 0 && weight > 0) weight * (1 + reps / 30) else 0.0
}

class LoggedExercise(val name: String, internal val rest: Int?, val sets: List<LoggedSet>) {
    internal val key = nameKey(name)
    internal val working: List<LoggedSet> get() = sets.filter { !it.warmup }
}

class Workout(
    val id: String, val date: LocalDate,
    /** Empty when it has no name. */
    val title: String,
    val notes: String,
    /** How long it took, or 0. */
    val minutes: Double,
    val exercises: List<LoggedExercise>, internal val createdAt: Double,
) {
    val volume: Double get() = exercises.sumOf { exercise -> exercise.working.sumOf { it.reps * it.weight } }
    val setCount: Int get() = exercises.sumOf { it.sets.size }
}

/** A workout with a name, to start again. */
class Routine(val workout: Workout, val muscles: List<Muscle>, val exercises: String)

val REST_CHOICES = listOf(0, 30, 45, 60, 90, 120, 150, 180, 240, 300)

/** "45s", "1:30" or "Off" */
fun restLabel(seconds: Int): String = if (seconds == 0) "Off" else if (seconds < 60) "${seconds}s" else stopwatch(seconds)

/** "1:30" or, from an hour on, "1:02:30" */
fun stopwatch(seconds: Int): String {
    fun two(n: Int) = "$n".padStart(2, '0')
    val hours = seconds / 3600
    return if (hours > 0) "$hours:${two(seconds % 3600 / 60)}:${two(seconds % 60)}" else "${seconds / 60}:${two(seconds % 60)}"
}

/** "45 min" or "1h 05m" */
internal fun duration(minutes: Double): String = roundTo(minutes).toInt().let { if (it >= 60) "${it / 60}h ${"${it % 60}".padStart(2, '0')}m" else "$it min" }

class Workouts(planner: JsonObject) {
    private val doc = planner.log()

    /** Kilograms and kilometres, or pounds and miles. Only a label: numbers stay as they were typed. */
    val unit: String = if (doc.text("unit") == "lb") "lb" else "kg"
    val distanceUnit: String = if (unit == "lb") "mi" else "km"

    /** Seconds of rest after a set, for an exercise without its own. */
    val rest: Int = doc.int("rest")?.takeIf { it in REST_CHOICES } ?: 90

    /** Newest first. */
    val all: List<Workout> = doc.objects("sessions").mapNotNull(::read).sortedWith(compareByDescending<Workout> { it.date }.thenByDescending { it.createdAt })

    private fun read(s: JsonObject): Workout? = Workout(
        id = s.text("id") ?: return null, date = parseDate(s.text("date")) ?: return null,
        title = s.text("title").orEmpty(), notes = s.text("notes").orEmpty(), minutes = s.number("duration") ?: 0.0, createdAt = s.number("createdAt") ?: 0.0,
        exercises = s.objects("exercises").map { ex ->
            LoggedExercise(ex.text("name").orEmpty(), ex.int("rest"), ex.objects("sets").map { set ->
                fun number(key: String) = set.number(key) ?: 0.0
                LoggedSet(
                    number("weight"), number("reps"), number("km"), number("min"), set.flag("warmup"),
                    cardio = (set.text("km") ?: set.text("min")) != null && number("reps") == 0.0,
                )
            })
        },
    )

    operator fun get(id: String): Workout? = all.find { it.id == id }

    // ---------------------------------------------------------------- exercises

    private val ownMuscles = doc.obj("muscles") ?: EMPTY
    private val muscles = HashMap<String, Muscle>()

    fun muscle(name: String): Muscle = nameKey(name).let { key ->
        muscles.getOrPut(key) { Muscle.of(ownMuscles.text(key)) ?: Exercises[key]?.muscle ?: Exercises.guess(name) }
    }

    /** Every time an exercise was done, oldest first. */
    internal val history: Map<String, List<Pair<Workout, LoggedExercise>>> by lazy {
        all.asReversed().flatMap { workout -> workout.exercises.map { workout to it } }.filter { it.second.key.isNotEmpty() }.groupBy { it.second.key }
    }

    /** The last time an exercise was done, not counting the workout [except]. */
    internal fun last(name: String, except: String? = null): Pair<Workout, LoggedExercise>? =
        history[nameKey(name)].orEmpty().groupBy { it.first }.entries.lastOrNull { it.key.id != except }?.value?.first()

    /** An exercise in a few words: "3×8 @ 60kg, 1×6 @ 65kg". */
    internal fun summary(sets: List<LoggedSet>): String = buildList {
        var i = 0
        while (i < sets.size) {
            val set = sets[i]
            if (set.cardio) { add(cardio(set)); i++; continue }
            val same = sets.drop(i).takeWhile { it.reps == set.reps && it.weight == set.weight }.size
            add("$same×${plain(set.reps)}" + if (set.weight != 0.0) " @ ${plain(set.weight)}$unit" else " (bodyweight)")
            i += same
        }
    }.joinToString()

    internal fun cardio(set: LoggedSet): String = listOfNotNull(
        if (set.distance != 0.0) "${plain(roundTo(set.distance, 1))} $distanceUnit" else null, if (set.minutes != 0.0) "${plain(roundTo(set.minutes, 1))} min" else null,
    ).joinToString(" in ")

    /** The set that says most about an exercise: the farthest, or the one with the highest one-rep max. */
    fun bestSet(exercise: LoggedExercise): String {
        val working = exercise.working
        val farthest = working.filter { it.cardio }.maxByOrNull { it.distance }
        if (farthest != null) return cardio(farthest)
        val best = working.maxByOrNull { if (it.oneRepMax > 0) it.oneRepMax else it.reps / 1000 } ?: return ""
        return if (best.weight != 0.0) "${plain(best.weight)} $unit × ${plain(best.reps)}" else "${plain(best.reps)} reps"
    }

    /** The exercises of a workout that beat every earlier time, by workout. The first time doesn't count. */
    internal val records: Map<String, Set<String>> by lazy {
        val best = HashMap<String, Best>()
        val out = HashMap<String, MutableSet<String>>()
        for (workout in all.asReversed()) for (exercise in workout.exercises.filter { it.key.isNotEmpty() }) {
            val now = Best(exercise.working)
            val before = best[exercise.key]
            if (before != null && now.beats(before) != null) out.getOrPut(workout.id, ::HashSet) += exercise.key
            best[exercise.key] = before?.with(now) ?: now
        }
        out
    }

    fun isRecord(workout: Workout, exercise: LoggedExercise): Boolean = exercise.key in records[workout.id].orEmpty()

    /** "3 PRs" */
    fun recordCount(workout: Workout): String? = records[workout.id]?.let { plural(it.size, "PR") }

    // ---------------------------------------------------------------- the start screen

    /** Monday to Sunday of this week, and whether something was logged. */
    fun week(today: LocalDate): List<Pair<LocalDate, Boolean>> = (0L..6L).map { monday(today).plusDays(it) }.map { it to (it in byDay) }

    fun weekCount(today: LocalDate): String = plural(thisWeek(today).size, "workout")

    private fun thisWeek(today: LocalDate) = monday(today).let { monday -> all.filter { it.date >= monday } }

    fun stats(today: LocalDate): List<Stat> {
        val minutes = thisWeek(today).sumOf { it.minutes }
        val weeks = all.mapTo(HashSet()) { monday(it.date) }
        // Up to this week or, before its first workout, up to the last one.
        val streak = generateSequence(monday(today).let { if (it in weeks) it else it.minusWeeks(1) }) { it.minusWeeks(1) }.takeWhile { it in weeks }.count()
        val last = all.firstOrNull()
        return listOf(
            Stat("Volume this week", weight(thisWeek(today).sumOf { it.volume }), if (minutes > 0) "${duration(minutes)} trained" else ""),
            Stat("Streak", plural(streak, "week"), if (streak > 0) "with a workout" else "Train this week to start one"),
            Stat("Last workout", last?.let { daysAgo(it.date, today) } ?: "–", if (last == null) "Nothing logged yet" else last.title.ifEmpty { "Workout" }),
        )
    }

    /** "14,220 kg" */
    internal fun weight(value: Double) = "${whole(value)} $unit"

    /** The workouts with a name, each at its latest. */
    val routines: List<Routine> by lazy {
        all.filter { nameKey(it.title).isNotEmpty() && it.exercises.isNotEmpty() }.distinctBy { nameKey(it.title) }.take(6).map { workout ->
            val names = workout.exercises.map { it.name }
            Routine(workout, muscles(names), names.take(4).joinToString(" · ") + if (names.size > 4) " · +${names.size - 4} more" else "")
        }
    }

    /** The first five muscles the exercises work. */
    fun muscles(exercises: List<String>): List<Muscle> = exercises.map(::muscle).distinct().take(5)

    // ---------------------------------------------------------------- history

    /** How many workouts each day has. */
    val byDay: Map<LocalDate, Int> by lazy { all.groupingBy { it.date }.eachCount() }

    fun count(month: YearMonth): Int = all.count { YearMonth.from(it.date) == month }

    fun timeSpent(workout: Workout): String? = workout.minutes.takeIf { it > 0 }?.let(::duration)
    fun lifted(workout: Workout): String? = workout.volume.takeIf { it > 0 }?.let(::weight)
}

/** An exercise's best numbers: one-rep max, weight, reps without a weight, and distance. */
internal class Best(val oneRepMax: Double, val weight: Double, val reps: Double, val distance: Double, val set: LoggedSet?) {
    constructor(sets: List<LoggedSet>) : this(
        sets.maxOfOrNull { it.oneRepMax } ?: 0.0, sets.maxOfOrNull { it.weight } ?: 0.0, sets.filter { it.weight == 0.0 }.maxOfOrNull { it.reps } ?: 0.0,
        sets.maxOfOrNull { it.distance } ?: 0.0, sets.maxByOrNull { it.oneRepMax }?.takeIf { it.oneRepMax > 0 },
    )

    enum class Kind { ONE_REP_MAX, WEIGHT, REPS, DISTANCE }

    /** What is better here than [before], the most telling first. */
    fun beats(before: Best): Kind? = when {
        oneRepMax > before.oneRepMax + 1e-9 -> Kind.ONE_REP_MAX
        weight > before.weight -> Kind.WEIGHT
        weight == 0.0 && before.weight == 0.0 && reps > before.reps -> Kind.REPS
        distance > before.distance -> Kind.DISTANCE
        else -> null
    }

    fun with(o: Best) = Best(maxOf(oneRepMax, o.oneRepMax), maxOf(weight, o.weight), maxOf(reps, o.reps), maxOf(distance, o.distance), null)
}

// ---------------------------------------------------------------- changing the log

/** The log in a planner document, or an empty one. */
internal fun JsonObject.log(): JsonObject = obj("modules")?.obj("workout")?.takeIf { it["sessions"] is JsonArray }
    ?: JsonObject(mapOf("version" to JsonPrimitive(1), "unit" to json("kg"), "sessions" to JsonArray(emptyList())))

private fun JsonObject.changeLog(change: (JsonObject) -> JsonObject): JsonObject =
    with("modules" to (obj("modules") ?: EMPTY).with("workout" to change(log())))

private fun JsonObject.changeSessions(change: (JsonArray) -> List<JsonElement>) = changeLog { it.with("sessions" to JsonArray(change(it["sessions"] as JsonArray))) }

/** Adds a workout, or changes the one with its id. */
fun JsonObject.saveWorkout(session: JsonObject): JsonObject = changeSessions { all ->
    val id = session.text("id")
    if (all.none { (it as? JsonObject)?.text("id") == id }) all + session
    else all.map { old -> if (old is JsonObject && old.text("id") == id) JsonObject(old + session) else old }
}

fun JsonObject.deleteWorkout(id: String): JsonObject = changeSessions { all -> all.filter { (it as? JsonObject)?.text("id") != id } }

/** Adds the workouts that are not in the log yet. */
internal fun JsonObject.addWorkouts(sessions: List<JsonObject>): JsonObject = changeSessions { all ->
    val known = all.mapNotNullTo(HashSet()) { (it as? JsonObject)?.text("id") }
    all + sessions.filter { known.add(it.text("id").orEmpty()) }
}

fun JsonObject.setRest(seconds: Int): JsonObject = changeLog { it.with("rest" to JsonPrimitive(seconds)) }

fun JsonObject.setPounds(pounds: Boolean): JsonObject = changeLog { it.with("unit" to json(if (pounds) "lb" else "kg")) }

/** Remembers the muscle of an exercise that is not in the library. */
fun JsonObject.setMuscle(exercise: String, muscle: Muscle): JsonObject = changeLog {
    it.with("muscles" to (it.obj("muscles") ?: EMPTY).with(nameKey(exercise) to json(muscle.id)))
}
