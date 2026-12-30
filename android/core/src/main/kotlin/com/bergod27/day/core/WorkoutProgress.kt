package com.bergod27.day.core

import java.time.LocalDate
import kotlin.math.ceil

// What the Progress tab shows. The web app's side of this is the second half of
// modules/workouts/workouts.js and all of insights.js.

/** A number next to the one before it. */
class Trend(val stat: Stat, val up: Boolean)

class MuscleMap(
    /** Working sets for each muscle, the most trained first. */
    val sets: List<Pair<Muscle, Int>>,
    /** How strongly to colour each muscle on the figure, from 1 to 4. */
    val levels: Map<Muscle, Int>,
)

enum class WeekMetric(val label: String, val about: String) { WORKOUTS("Workouts", "Workouts per week"), VOLUME("Volume", "Volume lifted per week"), TIME("Time", "Time trained per week") }

/** One week in the chart. [text] is its value in short, [label] its date under it, if it has one, and [about] all of it. */
class WeekBar(val value: Double, val text: String, val label: String, val about: String)

/** The last weeks, oldest first, each from Monday to Sunday. */
class Heatmap(
    /** Colours from 1 to 4, 0 for a day without a workout and null for a day still to come. */
    val weeks: List<List<Int?>>,
    /** A month's name over the week it starts in. */
    val months: List<String>, val about: String,
)

class RecordLine(val exercise: String, val what: String, val gain: String, val day: String)
class Recovery(val muscle: Muscle, val ready: Boolean, internal val sets: Int, val day: String) {
    /** "Ready · 9 sets" */
    val about: String get() = "${if (ready) "Ready" else "Recovering"} · ${plural(sets, "set")}"
}
class ExerciseLine(val name: String, val muscle: Muscle, val about: String, val best: String)

fun Workouts.trends(today: LocalDate): List<Trend> {
    val byWeek = all.filter { it.date <= today }.groupBy { monday(it.date) }
    val now = byWeek[monday(today)].orEmpty()
    val before = byWeek[monday(today).minusWeeks(1)].orEmpty()
    fun trend(label: String, count: (List<Workout>) -> Double, text: (Double) -> String) = Trend(Stat(label, text(count(now)), "Last week ${text(count(before))}"), count(now) > count(before))
    var run = 0
    var longest = 0
    for (week in byWeek.keys.sorted()) { run = if (week.minusWeeks(1) in byWeek) run + 1 else 1; longest = maxOf(longest, run) }
    val streak = generateSequence(monday(today).let { if (it in byWeek) it else it.minusWeeks(1) }) { it.minusWeeks(1) }.takeWhile { it in byWeek }.count()
    return listOf(
        trend("Workouts this week", { it.size.toDouble() }, ::plain),
        trend("Volume this week", { workouts -> workouts.sumOf { it.volume } }) { if (it >= 10_000) "${plain(roundTo(it / 1000, 1))}k $unit" else weight(it) },
        trend("Working sets this week", { workouts -> workouts.sumOf(::workingSets).toDouble() }, ::plain),
        Trend(Stat("Week streak", plural(streak, "week"), "Longest ${plural(longest, "week")}"), up = false),
    )
}

private fun workingSets(workout: Workout) = workout.exercises.sumOf { it.working.size }

/** The darkest colour is for the most sets; one set still shows. */
private fun level(sets: Int, most: Int) = ceil(sets * 4.0 / most.coerceAtLeast(1)).toInt().coerceAtLeast(1)

fun Workouts.heatmap(weeks: Int, today: LocalDate): Heatmap {
    val start = monday(today).minusWeeks(weeks - 1L)
    val sets = all.filter { it.date in start..today }.groupBy { it.date }.mapValues { (_, workouts) -> workouts.sumOf(::workingSets) }
    val most = sets.values.maxOrNull() ?: 0
    val mondays = List(weeks) { start.plusWeeks(it.toLong()) }
    val names = mondays.map(::shortMonth).let { months -> months.mapIndexed { i, month -> if (month != months.getOrNull(i - 1)) month else "" } }
    return Heatmap(
        mondays.map { monday -> (0L..6L).map { monday.plusDays(it) }.map { day -> if (day > today) null else sets[day]?.let { level(it, most) } ?: 0 } },
        // A name is wider than a week, so it goes when the next month starts right after it.
        names.mapIndexed { i, name -> if (names.getOrNull(i + 1).isNullOrEmpty()) name else "" },
        "${plural(sets.size, "day")} trained in the last $weeks weeks",
    )
}

fun Workouts.muscleMap(days: Int, today: LocalDate): MuscleMap {
    val exercises = all.filter { it.date in today.minusDays(days - 1L)..today }.flatMap { it.exercises }
    val sets = exercises.groupBy { muscle(it.name) }.mapValues { (_, done) -> done.sumOf { it.working.size } }.filterValues { it > 0 }
    val onBody = sets.filterKeys { it.side != null }
    val most = onBody.values.maxOrNull() ?: 0
    return MuscleMap(sets.toSortedMap().toList().sortedByDescending { it.second }, onBody.mapValues { level(it.value, most) })
}

/** The last twelve weeks, this one at the end. */
fun Workouts.weeks(metric: WeekMetric, today: LocalDate): List<WeekBar> = (11L downTo 0L).map { ago ->
    val monday = monday(today).minusWeeks(ago)
    val workouts = all.filter { it.date >= monday && it.date < monday.plusWeeks(1) }
    val name = monthDay(monday)
    val (value, short, long) = when (metric) {
        WeekMetric.WORKOUTS -> workouts.size.toDouble().let { Triple(it, plain(it), plural(workouts.size, "workout")) }
        WeekMetric.VOLUME -> workouts.sumOf { it.volume }.let { Triple(it, if (it >= 1000) thousands(it) else whole(it), weight(it)) }
        WeekMetric.TIME -> workouts.sumOf { it.minutes }.let { Triple(it, duration(it), duration(it)) }
    }
    WeekBar(value, short, if (ago == 0L) "This wk" else if (ago % 3 == 0L) name else "", "Week of $name: $long")
}

/** "14.2k" */
private fun thousands(value: Double) = "${plain(roundTo(value / 1000, 1))}k"

/** The latest times an exercise beat its earlier best. */
fun Workouts.latestRecords(today: LocalDate, limit: Int = 6): List<RecordLine> {
    val best = HashMap<String, Best>()
    val lines = ArrayList<RecordLine>()
    for (workout in all.asReversed()) for (exercise in workout.exercises.filter { it.key.isNotEmpty() }) {
        val now = Best(exercise.working)
        val before = best[exercise.key]
        best[exercise.key] = before?.with(now) ?: now
        val (what, gain) = when (now.beats(before ?: continue) ?: continue) {
            Best.Kind.ONE_REP_MAX -> "Est. 1RM ${short(now.oneRepMax)} $unit" + now.set!!.let { " · ${plain(it.weight)} × ${plain(it.reps)}" } to "${short(now.oneRepMax - before.oneRepMax)} $unit"
            Best.Kind.WEIGHT -> "Heaviest ${short(now.weight)} $unit" to "${short(now.weight - before.weight)} $unit"
            Best.Kind.REPS -> "Best set ${plain(now.reps)} reps" to "${short(now.reps - before.reps)} reps"
            Best.Kind.DISTANCE -> "Longest ${short(now.distance)} $distanceUnit" to "${short(now.distance - before.distance)} $distanceUnit"
        }
        lines += RecordLine(tidy(exercise.name), what, "+$gain", daysAgo(workout.date, today))
    }
    return lines.takeLast(limit).asReversed()
}

private fun short(value: Double) = plain(roundTo(value, 2))

/** How long each muscle has rested since its last working sets. Two days is enough. */
fun Workouts.recovery(today: LocalDate): List<Recovery> = all.asReversed().filter { it.date <= today }
    .flatMap { workout -> workout.exercises.filter { it.working.isNotEmpty() }.map { Triple(muscle(it.name), workout.date, it.working.size) } }
    .filter { it.first.side != null }.groupBy { it.first }
    .map { (muscle, done) ->
        val last = done.maxOf { it.second }
        last to Recovery(muscle, today.toEpochDay() - last.toEpochDay() >= 2, done.filter { it.second == last }.sumOf { it.third }, daysSince(last, today))
    }
    .sortedWith(compareByDescending<Pair<LocalDate, Recovery>> { it.first }.thenByDescending { it.second.sets }).map { it.second }

private fun daysSince(day: LocalDate, today: LocalDate) = (today.toEpochDay() - day.toEpochDay()).let { if (it > 1) "$it days ago" else relativeDay(day, today)!! }

/** Every exercise ever done, the most frequent first. */
fun Workouts.exercises(today: LocalDate): List<ExerciseLine> = history.values
    .sortedWith(compareByDescending<List<Pair<Workout, LoggedExercise>>> { it.size }.thenBy { it.last().second.key })
    .map { times ->
        val progress = ExerciseProgress(this, times)
        val muscle = muscle(progress.name)
        ExerciseLine(progress.name, muscle, "${muscle.label} · ${plural(times.size, "session")} · last ${daysAgo(times.last().first.date, today).lowercase()}", progress.best)
    }

fun Workouts.progress(exercise: String): ExerciseProgress? = history[nameKey(exercise)]?.let { ExerciseProgress(this, it) }

enum class ExerciseMetric(val label: String) {
    ONE_REP_MAX("Est. 1RM"), HEAVIEST("Heaviest"), VOLUME("Volume"), BEST_SET("Best set"), REPS("Total reps"), DISTANCE("Distance"), TIME("Time");

    val about: String get() = if (this == ONE_REP_MAX) "Estimated one-rep max from your best set (Epley)" else "Per session"
}

/** One exercise over time, from the [times] it was done, oldest first. */
class ExerciseProgress internal constructor(private val log: Workouts, times: List<Pair<Workout, LoggedExercise>>) {
    /** One session of the exercise, added up. */
    private class Session(val date: LocalDate, val sets: List<LoggedSet>) {
        val working = sets.filter { !it.warmup }
        val best = working.maxByOrNull { it.oneRepMax }?.takeIf { it.oneRepMax > 0 }
        val heaviest = working.maxOfOrNull { it.weight } ?: 0.0
        val mostReps = working.maxOfOrNull { it.reps } ?: 0.0
        val reps = working.sumOf { it.reps }
        val volume = working.sumOf { it.reps * it.weight }
        val distance = working.sumOf { it.distance }
        val minutes = working.sumOf { it.minutes }
    }

    private val sessions = times.map { (workout, exercise) -> Session(workout.date, exercise.sets) }
    private val cardio = sessions.any { it.distance > 0 || it.minutes > 0 }
    private val weighted = !cardio && sessions.any { it.heaviest > 0 }

    val name: String = tidy(times.last().second.name)
    val muscle: Muscle = log.muscle(name)
    val about: String = listOfNotNull(muscle.label, log.equipment(name).takeIf { !cardio }, "first logged ${fullDate(sessions.first().date)}").joinToString(" · ")

    private fun best(of: (Session) -> Double) = sessions.maxOf(of)
    private fun number(value: Double, unit: String) = "${plain(roundTo(value, 1))} $unit"

    /** The best so far, in short. */
    val best: String get() = when {
        cardio -> best { it.distance }.let { if (it > 0) number(it, log.distanceUnit) else duration(best { it.minutes }) }
        weighted -> number(best { it.heaviest }, log.unit)
        else -> "${plain(best { it.mostReps })} reps"
    }

    val tiles: List<Pair<String, String>> get() = buildList {
        if (cardio) {
            add("Longest" to number(best { it.distance }, log.distanceUnit))
            add("Most time" to duration(best { it.minutes }))
            sessions.filter { it.distance > 0 && it.minutes > 0 }.minOfOrNull { it.minutes / it.distance }?.let { add("Best pace" to "${stopwatch(roundTo(it * 60).toInt())} /${log.distanceUnit}") }
        } else if (weighted) {
            val top = sessions.asReversed().filter { it.best != null }.maxByOrNull { it.best!!.oneRepMax }?.best
            add("Heaviest" to number(best { it.heaviest }, log.unit))
            add("Est. 1RM" to number(top?.oneRepMax ?: 0.0, log.unit))
            if (top != null) add("Best set" to "${plain(top.weight)} × ${plain(top.reps)}")
            add("Best volume" to log.weight(best { it.volume }))
        } else {
            add("Best set" to "${plain(best { it.mostReps })} reps")
            add("Most in a session" to "${plain(best { it.reps })} reps")
        }
        add("Sessions" to "${sessions.size}")
    }

    /** What the chart can show. */
    val metrics: List<ExerciseMetric> = when {
        cardio -> listOf(ExerciseMetric.DISTANCE, ExerciseMetric.TIME)
        weighted -> listOf(ExerciseMetric.ONE_REP_MAX, ExerciseMetric.HEAVIEST, ExerciseMetric.VOLUME)
        else -> listOf(ExerciseMetric.BEST_SET, ExerciseMetric.REPS)
    }

    fun series(metric: ExerciseMetric): List<Pair<LocalDate, Double>> = sessions.map { session ->
        session.date to when (metric) {
            ExerciseMetric.ONE_REP_MAX -> session.best?.oneRepMax ?: 0.0
            ExerciseMetric.HEAVIEST -> session.heaviest
            ExerciseMetric.VOLUME -> session.volume
            ExerciseMetric.BEST_SET -> session.mostReps
            ExerciseMetric.REPS -> session.reps
            ExerciseMetric.DISTANCE -> session.distance
            ExerciseMetric.TIME -> session.minutes
        }
    }.filter { it.second > 0 }

    /** A value of [metric] on the chart's axis. */
    fun axis(metric: ExerciseMetric, value: Double): String = if (metric == ExerciseMetric.VOLUME && value >= 1000) thousands(value) else plain(roundTo(value, 1))

    fun text(metric: ExerciseMetric, value: Double): String = number(value, when (metric) {
        ExerciseMetric.ONE_REP_MAX, ExerciseMetric.HEAVIEST, ExerciseMetric.VOLUME -> log.unit
        ExerciseMetric.BEST_SET, ExerciseMetric.REPS -> "reps"
        ExerciseMetric.DISTANCE -> log.distanceUnit
        ExerciseMetric.TIME -> "min"
    })

    /** The heaviest set for few, some and many reps: the range, the set and its day. */
    val bestByReps: List<Triple<String, String, String>> get() = if (!weighted) emptyList() else RANGES.mapNotNull { (range, label) ->
        val (day, set) = sessions.flatMap { session -> session.working.filter { it.weight != 0.0 && it.reps >= range.first && it.reps <= range.last }.map { session.date to it } }
            .maxWithOrNull(compareBy({ it.second.weight }, { it.second.reps })) ?: return@mapNotNull null
        Triple(label, "${plain(set.weight)} ${log.unit} × ${plain(set.reps)}", fullDate(day))
    }

    /** Every session, newest first: its day and its sets. */
    val days: List<Pair<String, String>> get() = sessions.asReversed().map { fullDate(it.date) to log.summary(it.sets) }

    private companion object {
        val RANGES = listOf(1..1 to "1 rep", 2..3 to "2–3 reps", 4..6 to "4–6 reps", 7..10 to "7–10 reps", 11..15 to "11–15 reps", 16..Int.MAX_VALUE to "16+ reps")
    }
}
