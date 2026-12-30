package com.bergod27.day.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double

/** The Workouts page must say and log the same as the website's, word for word and tap by tap (tools/fixtures/workouts.mjs). */
class WorkoutsParityTest {
    private val web = parseObject(javaClass.getResource("/workouts.json")!!.readText())!!
    private val planners = web.objects("logs").map { JsonObject(mapOf("modules" to JsonObject(mapOf("workout" to it)))) }
    private val afternoon = LocalDateTime.parse("2026-10-07T18:05").atZone(ZoneId.systemDefault()).toInstant()

    private fun state(on: Boolean, today: Boolean, picked: Boolean = false) = listOfNotNull("is-on".takeIf { on }, "is-today".takeIf { today }, "is-sel".takeIf { picked }).joinToString(" ")
    private fun thumb(muscle: Muscle) = "[${muscle.id}]"
    private fun figure(side: Side, levels: Map<Muscle, Int>) = (listOf(side.name.lowercase()) + levels.map { (muscle, level) -> muscle.id + level }.sorted()).joinToString(" ")
    private fun MutableList<String>.add(vararg words: String?) = words.forEach { if (it != null) add(it) }

    @Test
    fun `every screen has the same words in the same order`() {
        for (screen in web.objects("screens")) {
            val log = Workouts(planners[screen.int("log")!!])
            val today = LocalDateTime.parse(screen.text("at")).toLocalDate()
            assertWords(screen, when (screen.text("screen")) {
                "start" -> start(log, today)
                "history" -> history(log, today, screen.text("histMonth")?.let(YearMonth::parse) ?: YearMonth.from(today), parseDate(screen.text("histDay")))
                else -> screen.text("progressEx")?.let { exercise(log.progress(it)!!, screen.text("metric")) }
                    ?: progress(log, today, screen.int("muscleDays") ?: 30, WeekMetric.valueOf(screen.text("weekMetric")?.uppercase() ?: "WORKOUTS"))
            })
        }
    }

    private fun start(log: Workouts, today: LocalDate) = buildList {
        add("This week", log.weekCount(today))
        for ((day, trained) in log.week(today)) add(state(trained, day == today), shortWeekday(day).take(1))
        log.stats(today).forEach { add(it.label, it.value, it.note) }
        add("New workout", "Start empty and add exercises as you go, or start from one of your routines.")
        if (log.routines.isNotEmpty()) add("Routines", "From the workouts you named")
        for (routine in log.routines) {
            add(routine.workout.title, daysAgo(routine.workout.date, today))
            routine.muscles.forEach { add(thumb(it)) }
            add(routine.exercises)
        }
        if (log.all.isEmpty()) add("Name a workout when you finish it, for example “Push day”, and it becomes a routine you can start again.")
        add("Templates", "Common splits to start from")
        for (template in Exercises.templates) {
            add(template.name, template.program)
            log.muscles(template.exercises.map { it.name }).forEach { add(thumb(it)) }
            add(template.exercises.joinToString(" · ") { it.name }, template.size)
        }
    }

    private fun history(log: Workouts, today: LocalDate, month: YearMonth, picked: LocalDate?) = buildList {
        add(monthYear(month.atDay(1)), plural(log.count(month), "workout"))
        "MTWTFSS".forEach { add("$it") }
        for (day in (1..month.lengthOfMonth()).map(month::atDay)) add(state(day in log.byDay, day == today, day == picked), "${day.dayOfMonth}")
        if (picked != null) add(longDay(picked))
        var shown: YearMonth? = null
        for (workout in log.all.filter { picked == null || it.date == picked }) {
            if (picked == null && YearMonth.from(workout.date) != shown) add(monthYear(workout.date))
            shown = YearMonth.from(workout.date)
            add(workout.title.ifEmpty { "Workout" }, longDay(workout.date), log.timeSpent(workout), log.lifted(workout), plural(workout.setCount, "set"))
            log.recordCount(workout)?.let { add("(trophy)", it) }
            for (exercise in workout.exercises) {
                add(thumb(log.muscle(exercise.name)), "${exercise.sets.size} ×", exercise.name)
                if (log.isRecord(workout, exercise)) add("(trophy)")
                add(log.bestSet(exercise))
            }
            add(workout.notes)
        }
    }

    private fun progress(log: Workouts, today: LocalDate, days: Int, metric: WeekMetric) = buildList {
        log.trends(today).forEach { add(it.stat.label, it.stat.value, if (it.up) "(up)" else null, it.stat.note) }

        val calendar = log.heatmap(17, today)
        add("Training calendar", calendar.about, "Mon", "Wed", "Fri")
        for ((month, week) in calendar.months zip calendar.weeks) { add(month); week.forEach { add(if (it == null) "is-future" else "l$it") } }

        val muscles = log.muscleMap(days, today)
        add("Muscles trained", "Working sets per muscle group")
        Side.entries.forEach { add(figure(it, muscles.levels), it.label) }
        muscles.sets.forEach { (muscle, sets) -> add(muscle.label, "$sets") }
        if (muscles.sets.isEmpty()) add("Nothing logged in the last $days days.")

        val weeks = log.weeks(metric, today)
        add("Last 12 weeks", metric.about)
        for (week in weeks) add(week.about.takeIf { week.value > 0 }, week.text.takeIf { week.value > 0 && week.value == weeks.maxOf { it.value } }, week.label)

        val records = log.latestRecords(today)
        add("Recent records", "Each time you beat an earlier best", if (records.isEmpty()) "Beat an earlier best and it shows up here." else null)
        records.forEach { add("(trophy)", it.exercise, it.what, it.gain, it.day) }
        val recovery = log.recovery(today)
        add("Recovery", "Time since each muscle group was last trained", if (recovery.isEmpty()) "Log a workout to see which muscles are rested." else null)
        recovery.forEach { add(it.muscle.label, it.about, it.day) }

        add("Exercises", "Tap one for its chart and records")
        log.exercises(today).forEach { add(thumb(it.muscle), it.name, it.about, "Best", it.best) }
    }

    private fun exercise(e: ExerciseProgress, chosen: String?) = buildList {
        val ids = mapOf("volume" to ExerciseMetric.VOLUME, "top" to ExerciseMetric.HEAVIEST, "min" to ExerciseMetric.TIME, "reps" to ExerciseMetric.REPS)
        val metric = ids[chosen]?.takeIf { it in e.metrics } ?: e.metrics.first()
        add(thumb(e.muscle), e.name, e.about)
        e.tiles.forEach { (label, value) -> add(label, value) }
        add(metric.label, metric.about)
        val series = e.series(metric)
        series.forEach { (day, value) -> add("${shortDay(day)}: ${e.text(metric, value)}") }
        add(if (series.isEmpty()) "No numbers for this yet." else null, if (e.days.size < 2) "Log this exercise again to see a trend." else null)
        if (e.bestByReps.isNotEmpty()) add("Best by rep range", "Heaviest working set at each rep count")
        e.bestByReps.forEach { (reps, set, day) -> add(reps, set, day) }
        add("History")
        e.days.forEach { (day, sets) -> add(day, sets) }
    }

    @Test
    fun `every tap does the same to the workout and to the log`() {
        for ((number, play) in (web["plays"] as JsonArray).withIndex()) {
            var planner = planners[0]
            var draft: Draft? = null
            var replace: Int? = null
            var now = afternoon
            for ((at, step) in (play as JsonArray).map { it as JsonObject }.withIndex()) {
                val log = Workouts(planner)
                val ex = step.int("ex") ?: 0
                val set = step.int("set") ?: 0
                val value = step.text("value").orEmpty()
                val today = LocalDate.ofInstant(now, ZoneId.systemDefault())
                val was = draft ?: emptyDraft(today, now)
                var said: String? = null
                when (val what = step.text("a") ?: step.text("f") ?: step.text("do")) {
                    "wait" -> now = now.plusMillis((step.number("minutes")!! * 60_000).toLong())
                    "start" -> draft = was
                    "start-template" -> draft = log.from(Exercises.templates[step.int("i")!!], today, now)
                    "start-from" -> draft = log.again(log[step.text("id")!!]!!, today, now)
                    "edit" -> draft = log.edit(log[step.text("id")!!]!!)
                    "done" -> log.tick(was, ex, set).let { if (it == null) said = was.exercises[ex].needs else draft = it }
                    "use-prev" -> draft = log.copyPrevious(was, ex, set)
                    "warm" -> draft = was.changeSet(ex, set) { it.copy(warmup = !it.warmup) }
                    "add-set" -> draft = was.addSet(ex)
                    "del-set" -> {
                        val removed = was.remove(ex, set)
                        draft = if (step.flag("undo")) was.exercises[ex].let { removed.restore(it.key, set, it.sets[set]) } else removed
                        said = "Set ${set + 1} removed"
                    }
                    "del-ex" -> { draft = was.remove(ex); said = "${was.exercises[ex].name} removed" }
                    "move-up" -> draft = was.move(ex, -1)
                    "move-down" -> draft = was.move(ex, 1)
                    "add-ex" -> replace = null
                    "replace" -> replace = ex
                    "pick" -> log.newExercise(step.text("name")!!, was.editing).let { new -> draft = replace?.let { was.changeExercise(it) { new } } ?: was.add(new) }
                    "rest" -> draft = was.changeExercise(ex) { it.copy(rest = value.toInt()) }
                    "title" -> draft = was.copy(title = value)
                    "notes" -> draft = was.copy(notes = value)
                    "date" -> draft = was.copy(date = LocalDate.parse(value))
                    "weight", "km" -> draft = was.changeSet(ex, set) { it.copy(load = value) }
                    "reps", "min" -> draft = was.changeSet(ex, set) { it.copy(amount = value) }
                    "save" -> {
                        val workout = log.finished(was, "new", now)
                        if (workout == null) said = "Fill in at least one set first"
                        else { planner = planner.saveWorkout(workout); draft = null; said = Workouts(planner).saved(workout) }
                    }
                    else -> error("The test doesn't know $what")
                }

                val where = "play $number, step $at: ${JsonObject(step - "words" - "log")}"
                assertEquals(step.text("toast"), said, where)
                draft?.let { if ("words" in step) assertWords(step, live(Workouts(planner), it, now)) }
                step.obj("log")?.let { assertEquals(it.objects("sessions").map(::plain), planner.log().objects("sessions").map(::plain), where) }
            }
        }
    }

    private fun live(log: Workouts, draft: Draft, now: Instant) = buildList {
        val today = LocalDate.ofInstant(now, ZoneId.systemDefault())
        val old = draft.editing?.let(log::get)
        add(if (old != null) "Editing workout" else "Workout in progress", draft.title)
        add("Duration", if (old != null) log.timeSpent(old) ?: "–" else draft.clock(now), "Volume", log.volume(draft), "Sets", draft.progress, "Date", "${draft.date}")
        for (exercise in draft.exercises) {
            add(thumb(log.muscle(exercise.name)), exercise.name, log.about(exercise, draft, today), restLabel(exercise.rest ?: log.rest))
            add("Set", "Previous", log.loadUnit(exercise, draft), if (exercise.cardio) "min" else "Reps")
            for ((set, row) in exercise.sets zip log.rows(exercise, draft)) {
                add("row" + (if (set.done) " is-done" else "") + if (set.warmup) " is-warm" else "")
                add(row.number, row.previous, "${row.loadHint}|${set.load}", "${row.amountHint}|${set.amount}")
            }
        }
        if (draft.exercises.isEmpty()) add("[other]", "No exercises yet", "Add the first one to start logging sets.")
        add("Notes", draft.notes)
    }

    @Test
    fun `the exercise search finds the same`() {
        for (pick in web.objects("picks")) {
            val muscle = Muscle.of(pick.text("muscle"))
            val found = Workouts(planners[0]).search(pick.text("q").orEmpty(), muscle, pick.text("eq"))
            assertWords(pick, buildList {
                add("Add exercise", "All")
                Muscle.entries.forEach { add(it.label) }
                if (found.equipment.isNotEmpty()) add("Any equipment")
                addAll(found.equipment)
                found.new?.let { (name, its) -> add(thumb(its), "Add “$name”", "New exercise · ${its.label}" + if (muscle == null) " (pick a muscle above to change it)" else "") }
                fun list(title: String, exercises: List<FoundExercise>) {
                    if (exercises.isNotEmpty()) add(title)
                    exercises.forEach { add(thumb(it.muscle), it.name, it.about, it.times) }
                }
                list("Done before", found.doneBefore)
                list("Popular", found.popular)
                list(found.title, found.others)
            })
        }
    }

    @Test
    fun `how to do an exercise`() {
        for (exercise in web.objects("howTo")) assertWords(exercise, buildList {
            val e = Exercises[exercise.text("name")!!]
            if (e?.muscle?.side == null) return@buildList
            e.sides.forEach { add(figure(it, e.levels)) }
            add(e.muscle.label, e.also?.let { "· $it" })
            addAll(e.steps())
        })
    }

    @Test
    fun `files are read and written the same`() {
        assertEquals(web.text("csv"), Workouts(planners[0]).toCsv())
        for (file in web.objects("imports")) {
            val planner = planners[file.int("log")!!]
            val pounds = file.text("unit") == "lb"
            val found = Workouts(planner.setPounds(pounds)).import(file.text("text")!!, afternoon)
            val where = "${file.text("name")} in ${file.text("unit")}"
            assertEquals(file.text("toast"), found.message, where)
            assertEquals(file.objects("new").map(::plain), found.into(planner).log().objects("sessions").drop(planner.log().objects("sessions").size).map(::plain), where)
        }
        val backup = workoutBackup(planners[0])
        assertEquals("Imported 11 workouts", Workouts(planners[2]).import(backup).message)
        assertEquals("Imported 0 workouts", Workouts(planners[0]).import(backup).message)
        assertEquals("Imported 4 workouts", Workouts(planners[0]).import(planners[1].toString()).message)
        for (text in listOf("", "{}", "[1]", "{\"sessions\":")) assertEquals("That is not a workouts backup", Workouts(planners[0]).import(text).message)
    }

    /** Without what is made up, and with every number written the same way. */
    private fun plain(session: JsonObject): JsonElement = numbers(if (session.text("id") in KNOWN) session else JsonObject(session - "id"))
    private fun numbers(json: JsonElement): JsonElement = when (json) {
        is JsonObject -> JsonObject(json.mapValues { numbers(it.value) })
        is JsonArray -> JsonArray(json.map(::numbers))
        is JsonPrimitive -> if (json.isString || json.flagged) json else JsonPrimitive(json.double)
    }
    private val JsonPrimitive.flagged get() = content == "true" || content == "false"

    private companion object {
        val KNOWN = (1..15).map { "w$it" }
    }
}
