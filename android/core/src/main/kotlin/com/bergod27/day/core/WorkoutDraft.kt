package com.bergod27.day.core

import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicLong
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The workout in progress, or an old one being edited. It stays on this phone until it is saved.

/** A set as it is being typed. [load] is the weight or, for cardio, the distance; [amount] is the reps or the minutes. */
data class DraftSet(val key: Long, val load: String = "", val amount: String = "", val done: Boolean = false, val warmup: Boolean = false)

data class DraftExercise(
    val key: Long, val name: String, val cardio: Boolean,
    /** Seconds of rest; null for the usual. */
    val rest: Int?,
    /** The reps a template asks for, such as "6–8". */
    val target: String?,
    val sets: List<DraftSet>,
) {
    /** What to say when a set can't be ticked. */
    val needs: String get() = if (cardio) "Enter a distance or time first" else "Enter the reps first"
}

data class Draft(
    val date: LocalDate, val title: String = "", val notes: String = "",
    /** When it began, in milliseconds; null for an old one. */
    val startedAt: Long? = null,
    /** The id of the workout being edited. */
    val editing: String? = null,
    val exercises: List<DraftExercise> = emptyList(),
) {
    private val sets get() = exercises.flatMap { it.sets }

    /** "12:30" since it began. */
    fun clock(now: Instant): String = stopwatch(((now.toEpochMilli() - (startedAt ?: now.toEpochMilli())) / 1000).toInt())

    /** "3 / 12" sets done. */
    val progress: String get() = "${sets.count { it.done }} / ${sets.size}"

    internal val volume: Double get() = exercises.filter { !it.cardio }.flatMap { it.sets }.filter { it.done && !it.warmup }.sumOf { value(it.load) * value(it.amount) }

    fun changeExercise(at: Int, change: (DraftExercise) -> DraftExercise) = copy(exercises = exercises.mapIndexed { i, exercise -> if (i == at) change(exercise) else exercise })
    fun changeSet(exercise: Int, at: Int, change: (DraftSet) -> DraftSet) = changeExercise(exercise) { it.copy(sets = it.sets.mapIndexed { i, set -> if (i == at) change(set) else set }) }

    /** One more set, with the numbers of the one before it, like a paper log. */
    fun addSet(exercise: Int) = changeExercise(exercise) { it.copy(sets = it.sets + (it.sets.lastOrNull()?.copy(key = nextKey(), done = false, warmup = false) ?: DraftSet(nextKey()))) }

    fun add(exercise: DraftExercise) = copy(exercises = exercises + exercise)
    fun move(exercise: Int, by: Int) = copy(exercises = exercises.toMutableList().apply { add(exercise + by, removeAt(exercise)) })

    fun remove(exercise: Int) = copy(exercises = exercises.filterIndexed { i, _ -> i != exercise })
    fun remove(exercise: Int, set: Int) = changeExercise(exercise) { it.copy(sets = it.sets.filterIndexed { i, _ -> i != set }) }

    /** Puts back what was removed. */
    fun restore(at: Int, exercise: DraftExercise) = copy(exercises = exercises.toMutableList().apply { add(at.coerceAtMost(size), exercise) })
    fun restore(exercise: Long, at: Int, set: DraftSet) = copy(exercises = exercises.map { if (it.key == exercise) it.copy(sets = it.sets.toMutableList().apply { add(at.coerceAtMost(size), set) }) else it })

    internal fun toJson() = JsonObject(mapOf(
        "date" to json(date.toString()), "title" to json(title), "notes" to json(notes), "startedAt" to JsonPrimitive(startedAt), "editing" to json(editing),
        "exercises" to JsonArray(exercises.map { ex ->
            JsonObject(mapOf("name" to json(ex.name), "cardio" to JsonPrimitive(ex.cardio), "rest" to JsonPrimitive(ex.rest), "target" to json(ex.target), "sets" to JsonArray(ex.sets.map {
                JsonObject(mapOf("load" to json(it.load), "amount" to json(it.amount), "done" to JsonPrimitive(it.done), "warmup" to JsonPrimitive(it.warmup)))
            })))
        }),
    ))

    companion object {
        private val keys = AtomicLong()
        internal fun nextKey() = keys.incrementAndGet()

        internal fun read(json: JsonObject): Draft? = Draft(
            parseDate(json.text("date")) ?: return null, json.text("title").orEmpty(), json.text("notes").orEmpty(), json.text("startedAt")?.toLongOrNull(), json.text("editing"),
            json.objects("exercises").map { ex ->
                DraftExercise(nextKey(), ex.text("name").orEmpty(), ex.flag("cardio"), ex.int("rest"), ex.text("target"), ex.objects("sets").map {
                    DraftSet(nextKey(), it.text("load").orEmpty(), it.text("amount").orEmpty(), it.flag("done"), it.flag("warmup"))
                })
            },
        )

        /** What was typed, as a number. */
        internal fun value(text: String): Double = text.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0
    }
}

/** What stands around the fields of a set. */
class SetRow(
    /** "W" for a warm-up, or which working set it is. */
    val number: String,
    /** The same set last time. */
    val previous: String, val canCopy: Boolean,
    val loadHint: String, val amountHint: String,
)

// ---------------------------------------------------------------- starting one

private fun started(day: LocalDate, now: Instant) = Draft(day, startedAt = now.toEpochMilli())

fun emptyDraft(day: LocalDate, now: Instant): Draft = started(day, now)

/** The same exercises and sets again, without the numbers: those show as last time's. */
fun Workouts.again(workout: Workout, day: LocalDate, now: Instant): Draft = started(day, now).copy(
    title = workout.title, exercises = workout.exercises.map { ex -> draft(ex).copy(sets = ex.sets.map { DraftSet(Draft.nextKey(), warmup = it.warmup) }) },
)

fun Workouts.from(template: Template, day: LocalDate, now: Instant): Draft = started(day, now).copy(
    title = template.name, exercises = template.exercises.map { ex -> newExercise(ex.name).copy(target = ex.reps, sets = List(ex.sets) { DraftSet(Draft.nextKey()) }) },
)

fun Workouts.edit(workout: Workout): Draft = Draft(workout.date, workout.title, workout.notes, editing = workout.id, exercises = workout.exercises.map(::draft))

private fun Workouts.draft(exercise: LoggedExercise): DraftExercise {
    val cardio = isCardio(exercise)
    fun typed(value: Double) = if (cardio && value == 0.0) "" else plain(value)
    return DraftExercise(Draft.nextKey(), exercise.name, cardio, exercise.rest, null, exercise.sets.map { set ->
        val (load, amount) = if (cardio) set.distance to set.minutes else set.weight to set.reps
        DraftSet(Draft.nextKey(), typed(load), typed(amount), done = true, warmup = set.warmup)
    })
}

/** An old entry keeps what it was logged with; a new one goes by its muscle. */
private fun Workouts.isCardio(exercise: LoggedExercise) = exercise.sets.any { it.cardio } || exercise.sets.none { it.reps > 0 } && muscle(exercise.name) == Muscle.CARDIO

/** An exercise to add: as many sets as last time. */
fun Workouts.newExercise(name: String, except: String? = null): DraftExercise {
    val last = last(name, except)?.second
    val cardio = last?.let { isCardio(it) } ?: (muscle(name) == Muscle.CARDIO)
    val sets = last?.sets?.map { DraftSet(Draft.nextKey(), warmup = it.warmup) } ?: List(if (cardio) 1 else 3) { DraftSet(Draft.nextKey()) }
    return DraftExercise(Draft.nextKey(), tidy(name), cardio, last?.rest, null, sets)
}

// ---------------------------------------------------------------- logging

/** "Quads · Barbell · 3 × 6–8 · last 2 days ago" */
fun Workouts.about(exercise: DraftExercise, draft: Draft, today: LocalDate): String = listOfNotNull(
    muscle(exercise.name).label, equipment(exercise.name).takeIf { !exercise.cardio },
    exercise.target?.let { target -> "${exercise.sets.count { !it.warmup }} × $target" }, last(exercise.name, draft.editing)?.let { "last ${daysAgo(it.first.date, today).lowercase()}" },
).joinToString(" · ")

internal fun Workouts.equipment(name: String): String? = Exercises[name]?.equipment

fun Workouts.volume(draft: Draft): String = weight(draft.volume)

/** What the first number of a set is in; "+kg" for a weight on top of the body's own. */
fun Workouts.loadUnit(exercise: DraftExercise, draft: Draft): String = if (exercise.cardio) distanceUnit else if (isBodyweight(exercise, draft)) "+$unit" else unit

/** Done without a weight, so a number typed there is extra. */
private fun Workouts.isBodyweight(exercise: DraftExercise, draft: Draft): Boolean = !exercise.cardio &&
    (equipment(exercise.name) == "Bodyweight" || last(exercise.name, draft.editing)?.second?.sets.orEmpty().run { isNotEmpty() && all { it.weight == 0.0 } })

/** The same set last time: warm-ups go with warm-ups, working sets with working sets. */
private fun Workouts.previous(exercise: DraftExercise, at: Int, draft: Draft): LoggedSet? {
    val warmup = exercise.sets[at].warmup
    return last(exercise.name, draft.editing)?.second?.sets?.filter { it.warmup == warmup }?.getOrNull(exercise.sets.take(at).count { it.warmup == warmup })
}

fun Workouts.rows(exercise: DraftExercise, draft: Draft): List<SetRow> {
    val bodyweight = isBodyweight(exercise, draft)
    fun number(value: Double?) = value?.takeIf { it != 0.0 }?.let(::plain)
    return exercise.sets.mapIndexed { i, set ->
        val last = previous(exercise, i, draft)
        SetRow(
            number = if (set.warmup) "W" else "${exercise.sets.take(i + 1).count { !it.warmup }}",
            previous = if (last == null) "–" else if (last.cardio) cardio(last) else if (last.weight != 0.0) "${plain(last.weight)} × ${plain(last.reps)}" else "${plain(last.reps)} reps",
            canCopy = last != null,
            loadHint = if (exercise.cardio) number(last?.distance).orEmpty() else number(last?.weight) ?: if (bodyweight) "BW" else "",
            amountHint = if (exercise.cardio) number(last?.minutes).orEmpty() else if (last != null) number(last.reps).orEmpty() else exercise.target.orEmpty(),
        )
    }
}

/** Fills in last time's numbers: over what is there, or only where nothing is typed. */
fun Workouts.copyPrevious(draft: Draft, exercise: Int, at: Int, over: Boolean = true): Draft {
    val ex = draft.exercises[exercise]
    val last = previous(ex, at, draft) ?: return draft
    val (load, amount) = if (ex.cardio) last.distance to last.minutes else last.weight to last.reps
    return draft.changeSet(exercise, at) { set ->
        set.copy(
            load = if ((over || set.load.isEmpty()) && (load != 0.0 || !ex.cardio && !last.cardio)) plain(load) else set.load,
            amount = if ((over || set.amount.isEmpty()) && amount != 0.0) plain(amount) else set.amount,
        )
    }
}

/** Ticks a set, with last time's numbers where nothing was typed, or takes the tick back. null when there is nothing to tick. */
fun Workouts.tick(draft: Draft, exercise: Int, at: Int): Draft? {
    val ex = draft.exercises[exercise]
    if (ex.sets[at].done) return draft.changeSet(exercise, at) { it.copy(done = false) }
    val filled = copyPrevious(draft, exercise, at, over = false)
    val set = filled.exercises[exercise].sets[at]
    if (Draft.value(set.amount) == 0.0 && !(ex.cardio && Draft.value(set.load) != 0.0)) return null
    return filled.changeSet(exercise, at) { it.copy(done = true) }
}

// ---------------------------------------------------------------- saving it

/** The draft as a workout for [saveWorkout], without the sets that have no numbers; null when none has. */
fun Workouts.finished(draft: Draft, id: String, now: Instant): JsonObject? {
    val exercises = draft.exercises.mapNotNull { ex ->
        val sets = ex.sets.mapNotNull { set ->
            val load = Draft.value(set.load)
            val amount = Draft.value(set.amount)
            if (if (ex.cardio) load <= 0 && amount <= 0 else amount <= 0) return@mapNotNull null
            val numbers = if (ex.cardio) mapOf("km" to jsonNumber(load), "min" to jsonNumber(amount)) else mapOf("reps" to jsonNumber(amount), "weight" to jsonNumber(load))
            JsonObject(if (set.warmup) numbers + ("warmup" to JsonPrimitive(true)) else numbers)
        }
        if (sets.isEmpty() || ex.name.isBlank()) return@mapNotNull null
        val saved = mapOf("name" to json(tidy(ex.name)), "sets" to JsonArray(sets))
        JsonObject(if (ex.rest == null || ex.rest == rest) saved else saved + ("rest" to JsonPrimitive(ex.rest)))
    }
    if (exercises.isEmpty()) return null
    val session = mapOf("id" to json(draft.editing ?: id), "date" to json(draft.date.toString()), "title" to json(tidy(draft.title)), "notes" to json(draft.notes.trim()), "exercises" to JsonArray(exercises))
    if (draft.editing != null) return JsonObject(session)
    val minutes = roundTo((now.toEpochMilli() - (draft.startedAt ?: 0)) / 60_000.0).toLong()
    return JsonObject(session + ("createdAt" to JsonPrimitive(now.toEpochMilli())) + if (minutes in 1..600) mapOf("duration" to JsonPrimitive(minutes)) else emptyMap())
}

/** What to say about a [finished] workout, once it is in this log. */
fun Workouts.saved(workout: JsonObject): String = if ("createdAt" !in workout) "Changes saved"
    else listOfNotNull("Workout saved", records[workout.text("id")]?.let { plural(it.size, "new PR") }).joinToString(" · ")
