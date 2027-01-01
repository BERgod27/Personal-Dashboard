package com.bergod27.day.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// What Ask tutor fills in and looks up: the website's js/tutor-data.js, for this app's documents (TutorTest).

/** Something to fill in: saved, taken back since, or waiting for a tap. js/tutor-actions.js says what its fields are. */
class Entry internal constructor(internal val json: JsonObject) {
    internal val type: String = json.text("type").orEmpty()
    internal val data: JsonObject = json.obj("data") ?: EMPTY
    internal val field: String? = json.obj("need")?.text("field")

    val saved: Boolean = json.text("state") == "saved"
    val takenBack: Boolean = json.text("state") == "undone"
    val isDone: Boolean get() = type == "done"
    val isMove: Boolean get() = type == "move"
    val isCopy: Boolean get() = type == "copy"
    val isChange: Boolean get() = type == "change"
    val isDelete: Boolean get() = type == "delete"

    /** Why it waits for a tap, in words; null when it doesn't. */
    val hold: String? = json.text("hold")

    /** The unit of a number that is still missing. */
    val need: String? = json.obj("need")?.text("unit")

    /** A food that is in no list: what it could be instead. Null for anything else. */
    val options: List<Option>? = if (json.text("missing") == "food") json.objects("options").map(::Option) else null

    class Option internal constructor(internal val json: JsonObject) {
        val name: String = json.text("name").orEmpty()
        val detail: String = "${plain(json.number("grams") ?: 0.0)} g · ${plain(json.number("kcal") ?: 0.0)} kcal" + if (json.obj("estimate") != null) " · a guess" else ""
    }

    internal fun heldFor(reason: String) = if (hold == null) Entry(json.with("hold" to json(reason))) else this
    internal fun offering(option: Option) = Entry(json.with("options" to JsonArray(json.objects("options") + option.json), "hold" to json("“${data.text("name")}” is not in your food list. Is it one of these?")))
    internal fun alongside(other: Entry) = Entry(json.with("data" to data.with("date" to other.data["date"], "slot" to other.data["slot"])))
    internal fun filled(number: Double) = Entry(json.with("data" to data.with(field!! to jsonNumber(number)), "need" to null))
    internal fun chosen(option: Option) = Entry(json.with("data" to JsonObject(data + option.json)))
}

/** A line of the chat: what it is about, and the rest of it in small letters. */
data class Line(val title: String, val detail: String) {
    internal val json get() = JsonObject(mapOf("title" to json(title), "detail" to json(detail)))
}

/** What was looked up, and the page it came from, by the name the website has for it. [empty] is for when nothing was found. */
class LookUp internal constructor(val title: String, val rows: List<Line>, val page: String, val empty: String) {
    internal constructor(json: JsonObject) : this(
        json.text("title").orEmpty(), json.objects("rows").map { Line(it.text("title").orEmpty(), it.text("detail").orEmpty()) }, json.text("page").orEmpty(), json.text("empty").orEmpty(),
    )
    internal val json get() = JsonObject(mapOf("title" to json(title), "rows" to JsonArray(rows.map { it.json }), "page" to json(page)) + if (empty.isEmpty()) emptyMap() else mapOf("empty" to json(empty)))
}

internal class TutorData(private val dashboard: Dashboard, private val now: () -> Instant) {
    private val time get() = LocalDateTime.ofInstant(now(), ZoneId.systemDefault())
    private val today get() = time.toLocalDate()
    private val planner get() = dashboard.state.value.planner
    private val meals get() = Meals(dashboard.state.value.meals)

    // ---------------------------------------------------------------- what the checks need to know

    fun context(): JsonObject {
        val meals = meals
        val time = time
        return JsonObject(mapOf(
            "today" to json("${time.toLocalDate()}"), "now" to JsonPrimitive(time.hour * 60 + time.minute),
            "tasks" to JsonArray(openTasks().map { JsonObject(mapOf("id" to json(it.id), "title" to json(it.title))) }),
            "glass" to jsonNumber(meals.glass), "unit" to json(Workouts(planner).unit), "weight" to (meals.latest(Measure.WEIGHT, time.toLocalDate())?.let(::jsonNumber) ?: json(null)),
            "used" to JsonArray(planner.log().objects("sessions").asReversed().flatMap { session -> session.objects("exercises").mapNotNull { it.text("name") } }.distinct().map(::json)),
        ))
    }

    private fun openTasks() = Planner(planner).tasks.filter { !it.done }.sortedBy { it.due?.toString() ?: "9" }

    /** Every food, and the saved meals: each counts as one food that weighs as much as the whole meal. */
    fun foods(): JsonElement = meals.run {
        fun row(id: String, name: String, of: Macros, vararg more: Pair<String, JsonElement>) = JsonObject(mapOf("id" to json(id), "name" to json(name), "kcal" to jsonNumber(of.kcal), "protein" to jsonNumber(of.protein), "carbs" to jsonNumber(of.carbs), "fat" to jsonNumber(of.fat), *more))
        JsonArray(Foods.all.map { row(it.id, it.name, it.per100, "builtin" to JsonPrimitive(true)) } + mine.map { row(it.id, it.name, it.per100) } +
            saved.map { meal -> weight(meal).let { row(MEAL + meal.id, meal.name, macros(meal).times(100 / it), "grams" to jsonNumber(it)) } })
    }
    private fun weight(meal: SavedMeal) = meal.items.sumOf { it.grams }.takeIf { it != 0.0 } ?: 1.0

    // ---------------------------------------------------------------- from one day to another

    private val JsonObject.from: LocalDate get() = parseDate(text("from")) ?: today
    private fun foodToMove(d: JsonObject): List<Pair<Slot, Eaten>> {
        if (!d.flag("food")) return emptyList()
        val ids = (d["foods"] as? JsonArray)?.let { d.strings("foods") }
        val names = (d["names"] as? JsonArray)?.let { d.strings("names").map(::fold) }
        return Slot.entries.filter { d.text("slot") == null || it.id == d.text("slot") }.flatMap { slot -> meals.eaten(d.from, slot).map { slot to it } }
            .filter { (_, eaten) -> (names == null || fold(eaten.name) in names) && (ids == null || eaten.id in ids) }
    }
    private fun waterToMove(d: JsonObject) = if (d.flag("water")) meals.water(d.from) else 0.0
    private fun workoutsToMove(d: JsonObject) = if (d.flag("workouts")) planner.log().objects("sessions").filter { it.text("date") == "${d.from}" && (d["sessions"] !is JsonArray || it.id in d.strings("sessions")) } else emptyList()

    /** What moveOf() in js/tutor-actions.js asked for, as an entry for the chat; or, when there is nothing to move, a sentence. */
    fun move(asked: JsonObject, hold: String?): Pair<Entry?, String?> {
        val food = foodToMove(asked)
        val water = waterToMove(asked)
        val sessions = workoutsToMove(asked)
        val parts = listOfNotNull(
            if (food.size > 3) "${food.size} foods" else food.joinToString { it.second.name }.ifEmpty { null },
            if (water != 0.0) "${plain(water)} ml of water" else null,
            if (sessions.size > 1) "${sessions.size} workouts" else sessions.firstOrNull()?.let { it.text("title").orEmpty().ifEmpty { "Workout" } },
        )
        if (parts.isEmpty()) {
            val what = asked.strings("names").firstOrNull() ?: asked.text("slot") ?: if (asked.flag("workouts")) "workout" else if (asked.flag("food")) "food" else "water"
            return null to "There is no $what logged ${dayName(asked.from)}, so nothing was moved."
        }
        return Entry(JsonObject(mapOf("type" to json(asked.text("as") ?: "move"), "data" to asked.with("title" to json(parts.joinToString(" and "))))).with("hold" to hold?.let(::json))) to null
    }

    private fun move(d: JsonObject): JsonObject {
        val food = foodToMove(d)
        val water = waterToMove(d)
        val sessions = workoutsToMove(d).map { it.id }
        if (food.isNotEmpty() || water != 0.0) dashboard.edit(MEALS) { doc -> doc.moveFood(d.from, d.day, food.associate { (slot, it) -> it.id to (slotOf(d.text("toSlot")) ?: slot) }).moveWater(d.from, d.day, water) }
        if (sessions.isNotEmpty()) dashboard.edit(PLANNER) { it.moveWorkouts(sessions, d.from, d.day) }
        return JsonObject(buildMap {
            if (food.isNotEmpty()) put("food", JsonArray(food.map { (slot, it) -> JsonArray(listOf(json(it.id), json(slot.id))) }))
            if (water != 0.0) put("water", jsonNumber(water))
            if (sessions.isNotEmpty()) put("sessions", JsonArray(sessions.map(::json)))
        })
    }

    private fun moveBack(d: JsonObject, undo: JsonObject) {
        val food = (undo["food"] as? JsonArray).orEmpty().map { it as JsonArray }.associate { (id, slot) -> (id as JsonPrimitive).content to (slotOf((slot as JsonPrimitive).content) ?: Slot.SNACK) }
        val water = minOf(undo.amount("water"), meals.water(d.day))
        if (food.isNotEmpty() || water != 0.0) dashboard.edit(MEALS) { it.moveFood(d.day, d.from, food).moveWater(d.day, d.from, water) }
        undo.strings("sessions").let { ids -> if (ids.isNotEmpty()) dashboard.edit(PLANNER) { it.moveWorkouts(ids, d.day, d.from) } }
    }

    private fun slotOf(id: String?) = Slot.entries.find { it.id == id }
    private fun JsonObject.moveFood(from: LocalDate, to: LocalDate, places: Map<String, Slot>): JsonObject =
        Slot.entries.flatMap { slot -> Meals(this).eaten(from, slot).filter { it.id in places }.map { slot to it } }.let { going ->
            going.fold(going.fold(this) { doc, (slot, it) -> doc.uneat(from, slot, it.id) }) { doc, (_, it) -> doc.eat(to, places.getValue(it.id), listOf(it)) }
        }
    private fun JsonObject.moveWater(from: LocalDate, to: LocalDate, ml: Double) = if (ml == 0.0) this else addWater(from, -ml).addWater(to, ml)
    private fun JsonObject.moveWorkouts(ids: List<String>, from: LocalDate, to: LocalDate) =
        log().objects("sessions").filter { it.id in ids && it.text("date") == "$from" }.fold(this) { doc, it -> doc.saveWorkout(it.with("date" to json("$to"))) }

    // ---------------------------------------------------------------- saving and taking back

    /** Saves it, with what [undo] will need. */
    fun apply(entry: Entry): Entry {
        val d = entry.data
        val undo = when (entry.type) {
            "food" -> logFood(d)
            "move" -> move(d)
            "copy" -> foodToMove(d).map { (slot, it) -> (slotOf(d.text("toSlot")) ?: slot) to Eaten(it.json.with("id" to json(newId(now())))) }.let { copies ->
                dashboard.edit(MEALS) { copies.fold(it) { doc, (slot, food) -> doc.eat(d.day, slot, listOf(food)) } }
                JsonObject(mapOf("ids" to JsonArray(copies.map { json(it.second.id) })))
            }
            "water" -> EMPTY.also { dashboard.edit(MEALS) { it.addWater(d.day, d.amount("ml")) } }
            "weight" -> {
                var before = 0.0
                dashboard.edit(MEALS) { before = Meals(it).measured(d.day, Measure.WEIGHT) ?: 0.0; it.measure(d.day, Measure.WEIGHT, d.amount("kg")) }
                JsonObject(mapOf("before" to jsonNumber(before)))
            }
            "sets" -> addSets(d, List(d.amount("sets").toInt()) { JsonObject(mapOf("reps" to jsonNumber(d.amount("reps")), "weight" to jsonNumber(d.amount("weight")))) })
            "cardio" -> {
                val km = d.amount("km").let { if (Workouts(planner).unit == "lb") roundTo(it / 1.609344, 2) else it }
                addSets(d, listOf(JsonObject(mapOf("km" to km, "min" to d.amount("min")).filterValues { it != 0.0 }.mapValues { jsonNumber(it.value) })))
            }
            "done" -> EMPTY.also { dashboard.edit(PLANNER) { it.setDone(d.id, true, now()) } }
            "change", "delete" -> there(d)?.let { was ->
                put(d, if (entry.isDelete) null else changed(d, was))
                JsonObject(mapOf("was" to was))
            } ?: EMPTY
            "task", "event" -> {
                val id = newId(now())
                val title = d.text("title").orEmpty()
                val category = parseQuickAdd(title, today, today).category
                dashboard.edit(PLANNER) {
                    if (entry.type == "task") it.addTask(id, title, parseDate(d.text("due")), category, now())
                    else it.addEvent(id, title, d.day, d.text("start"), d.text("end"), category, d.flag("weekly"))
                }
                JsonObject(mapOf("id" to json(id)))
            }
            else -> EMPTY
        }
        return Entry(entry.json.with("undo" to undo, "state" to json("saved"), "hold" to null, "options" to null, "need" to null))
    }

    fun undo(entry: Entry): Entry {
        if (!entry.saved) return entry
        val d = entry.data
        val undo = entry.json.obj("undo") ?: EMPTY
        when (entry.type) {
            "food", "copy" -> undo.strings("ids").let { ids ->
                // On any day: they may have been moved since.
                dashboard.edit(MEALS) { doc ->
                    doc.obj("log").orEmpty().keys.mapNotNull(::parseDate).fold(doc) { all, day ->
                        Slot.entries.flatMap { slot -> Meals(all).eaten(day, slot).filter { it.id in ids }.map { slot to it.id } }.fold(all) { log, (slot, id) -> log.uneat(day, slot, id) }
                    }
                }
            }
            "move" -> moveBack(d, undo)
            "water" -> dashboard.edit(MEALS) { it.addWater(d.day, -d.amount("ml")) }
            // A weight that was corrected since stays.
            "weight" -> dashboard.edit(MEALS) { if (abs((Meals(it).measured(d.day, Measure.WEIGHT) ?: 0.0) - d.amount("kg")) < 0.1) it.measure(d.day, Measure.WEIGHT, undo.amount("before")) else it }
            "sets", "cardio" -> dashboard.edit(PLANNER) { it.takeSets(undo) }
            "done" -> dashboard.edit(PLANNER) { it.setDone(d.id, false, now()) }
            "change", "delete" -> undo.obj("was")?.let { put(d, it) }
            "task" -> dashboard.edit(PLANNER) { it.delete(Kind.TASK, undo.id) }
            "event" -> dashboard.edit(PLANNER) { it.delete(Kind.EVENT, undo.id) }
        }
        return Entry(entry.json.with("state" to json("undone")))
    }

    // ---------------------------------------------------------------- changing and deleting what is there

    /** What an entry changes or deletes, as it is saved now; null when it is gone. Water and weight are one number a day. */
    private fun there(d: JsonObject): JsonObject? = when (d.text("kind")) {
        "food" -> slotOf(d.text("slot"))?.let { slot -> meals.eaten(d.day, slot).find { it.id == d.id }?.json }
        "water" -> meals.water(d.day).takeIf { it != 0.0 }?.let { JsonObject(mapOf("ml" to jsonNumber(it))) }
        "weight" -> meals.measured(d.day, Measure.WEIGHT)?.let { JsonObject(mapOf("kg" to jsonNumber(it))) }
        "task" -> planner.objects(Kind.TASK.list).find { it.text("id") == d.id }
        "event" -> planner.objects(Kind.EVENT.list).find { it.text("id") == d.id }
        "workout" -> planner.log().objects("sessions").find { it.text("id") == d.id }
        else -> null
    }

    private fun changed(d: JsonObject, was: JsonObject): JsonObject {
        val set = d.obj("set") ?: EMPTY
        val before = was.amount("grams")
        // What was eaten carries its own numbers, so they follow the weight.
        val part = if (d.text("kind") == "food" && before > 0) listOf("kcal", "protein", "carbs", "fat").map { it to jsonNumber(roundTo(was.amount(it) * set.amount("grams") / before, 1)) } else emptyList()
        return was.with(*(set.toList() + part).toTypedArray())
    }

    /** Puts it there the way [now] says, where it was or where it is missing; null takes it away. */
    private fun put(d: JsonObject, now: JsonObject?) {
        val there = there(d)
        when (val kind = d.text("kind")) {
            "food" -> slotOf(d.text("slot"))?.let { slot ->
                dashboard.edit(MEALS) { if (now == null) it.uneat(d.day, slot, d.id) else if (there == null) it.eat(d.day, slot, listOf(Eaten(now))) else it.eatInstead(d.day, slot, now) }
            }
            "water" -> dashboard.edit(MEALS) { it.addWater(d.day, (now?.amount("ml") ?: 0.0) - meals.water(d.day)) }
            "weight" -> dashboard.edit(MEALS) { it.measure(d.day, Measure.WEIGHT, now?.amount("kg") ?: 0.0) }
            "task", "event" -> (if (kind == "task") Kind.TASK else Kind.EVENT).let { list ->
                dashboard.edit(PLANNER) { if (now == null) it.delete(list, d.id) else if (there == null) it.append(list, d.id, now) else it.change(list, d.id) { now } }
            }
            "workout" -> dashboard.edit(PLANNER) { if (now == null) it.deleteWorkout(d.id) else it.saveWorkout(now) }
        }
    }

    /**
     * What is there now, for js/tutor-assistant.js, which says what it looks like: today and yesterday, the days that were
     * asked about, and what comes in the next week.
     */
    fun board(asked: List<LocalDate>, recent: List<Entry>): JsonObject {
        val time = time
        val today = today
        val meals = meals
        val state = dashboard.state.value
        val agenda = Agenda(Planner(state.planner), meals, state.uni)
        val past = (listOf(today, today.minusDays(1)) + asked.filter { it < today }).distinct()
        val coming = ((0L..7L).map(today::plusDays) + asked).distinct().sorted()
        fun row(vararg fields: Pair<String, JsonElement>) = JsonObject(mapOf(*fields))
        fun macros(of: Macros) = arrayOf("kcal" to jsonNumber(of.kcal), "protein" to jsonNumber(of.protein), "carbs" to jsonNumber(of.carbs), "fat" to jsonNumber(of.fat))
        val own = state.planner.objects(Kind.EVENT.list).mapNotNull { it.text("id") }.toSet()
        val log = Workouts(planner)
        return row(
            "today" to json("$today"), "now" to JsonPrimitive(time.hour * 60 + time.minute),
            "recent" to JsonArray(recent.flatMap { entry ->
                val undo = entry.json.obj("undo") ?: EMPTY
                undo.strings("ids") + listOfNotNull(undo.text("id"), undo.text("session"), entry.data.text("id")) + entry.data.strings("foods")
            }.map(::json)),
            "food" to JsonArray(past.flatMap { day -> Slot.entries.flatMap { slot -> meals.eaten(day, slot).map {
                row("key" to json(it.id), "name" to json(it.name), "date" to json("$day"), "slot" to json(slot.id), "grams" to jsonNumber(it.json.amount("grams")), *macros(it.macros))
            } } }),
            "eaten" to JsonArray(past.map { row("date" to json("$it"), *macros(meals.eaten(it))) }),
            "goals" to row(*macros(meals.goals)), "waterGoal" to jsonNumber(meals.waterGoal.takeIf { it != 0.0 } ?: 2000.0),
            "water" to JsonArray(past.filter { it == today || meals.water(it) != 0.0 }.map { row("date" to json("$it"), "ml" to jsonNumber(meals.water(it))) }),
            "weight" to JsonArray(meals.weighIns().takeLast(2).asReversed().map { row("date" to json("${it.day}"), "kg" to jsonNumber(it.kg)) }),
            "tasks" to JsonArray(openTasks().map { row("key" to json(it.id), "title" to json(it.title), "due" to json(it.due?.toString())) }),
            // A class every week is there once with a key: it is one thing to change. Workouts have their own list.
            "events" to JsonArray(mutableSetOf<String>().let { seen -> coming.flatMap { day -> agenda.events(day).filter { it.source != "workout" }.map { e ->
                row("key" to json(e.id.takeIf { it in own && seen.add(it) }), "title" to json(e.title), "date" to json("$day"), "start" to json(e.start), "end" to json(e.end), "weekly" to JsonPrimitive(e.weekly))
            } } }),
            "workouts" to JsonArray(planner.log().objects("sessions").filter { parseDate(it.text("date")) != null }.sortedByDescending { it.text("date") }.let { all -> (all.take(4) + all.filter { parseDate(it.text("date")) in asked }).distinct() }.map { s ->
                row("key" to json(s.id), "date" to json(s.text("date")), "title" to json(s.text("title").orEmpty()), "sets" to json(s.objects("exercises").joinToString { "${it.text("name")} ${sets(it.objects("sets"), log.unit)}" }))
            }),
        )
    }

    private val JsonObject.day: LocalDate get() = parseDate(text("date")) ?: today
    private val JsonObject.id: String get() = text("id").orEmpty()
    private fun JsonObject.amount(key: String): Double = number(key) ?: 0.0

    /** Logs a food, or a part of a saved meal. */
    private fun logFood(d: JsonObject): JsonObject = meals.run {
        val food = d.text("food").orEmpty()
        val grams = d.amount("grams")
        val meal = saved.find { it.id == food.removePrefix(MEAL) }
        val guess = d.obj("estimate")
        val entries = if (guess != null) listOf(Eaten(JsonObject(mapOf("id" to json(newId(now())), "name" to json(d.text("name")), "grams" to jsonNumber(grams)) + listOf("kcal", "protein", "carbs", "fat").associateWith { jsonNumber(roundTo(guess.amount(it) * grams / 100, 1)) })))
        else entries(meal?.items?.map { it.copy(grams = roundTo(it.grams * (grams / weight(meal)), 1)) } ?: listOf(Ingredient(food, grams)))
        val slot = Slot.entries.find { it.id == d.text("slot") } ?: Slot.SNACK
        if (entries.isNotEmpty()) dashboard.edit(MEALS) { it.eat(d.day, slot, entries) }
        JsonObject(mapOf("ids" to JsonArray(entries.map { json(it.id) })))
    }

    /** Sets go into that day's workout, or start one. */
    private fun addSets(d: JsonObject, sets: List<JsonObject>): JsonObject {
        val new = JsonObject(mapOf(
            "id" to json(newId(now())), "date" to json("${d.day}"), "title" to json(""), "notes" to json(""), "exercises" to JsonArray(emptyList()), "createdAt" to JsonPrimitive(now().toEpochMilli()),
        ))
        var undo = EMPTY
        dashboard.edit(PLANNER) { doc ->
            val session = doc.log().objects("sessions").filter { it.text("date") == "${d.day}" }.maxByOrNull { it.amount("createdAt") } ?: new
            val exercises = session.objects("exercises")
            val at = exercises.indexOfFirst { it.text("name").equals(d.text("exercise"), ignoreCase = true) }
            val exercise = exercises.getOrNull(at) ?: JsonObject(mapOf("name" to json(d.text("exercise"))))
            val more = exercise.with("sets" to JsonArray(exercise.objects("sets") + sets))
            undo = JsonObject(mapOf("session" to json(session.id), "name" to json(more.text("name")), "sets" to JsonArray(sets)))
            doc.saveWorkout(session.with("exercises" to JsonArray(if (at < 0) exercises + more else exercises.mapIndexed { i, it -> if (i == at) more else it })))
        }
        return undo
    }

    private fun JsonObject.takeSets(undo: JsonObject): JsonObject {
        val session = log().objects("sessions").find { it.id == undo.text("session") } ?: return this
        val exercises = session.objects("exercises")
        val at = exercises.indexOfFirst { it.text("name") == undo.text("name") }.also { if (it < 0) return this }
        val left = exercises[at].objects("sets").toMutableList()
        for (set in undo.objects("sets")) left.indexOfLast { SET.all { key -> it.amount(key) == set.amount(key) } }.let { if (it >= 0) left.removeAt(it) }
        val rest = exercises.mapIndexedNotNull { i, it -> if (i != at) it else if (left.isEmpty()) null else it.with("sets" to JsonArray(left)) }
        return if (rest.isEmpty()) deleteWorkout(session.id) else saveWorkout(session.with("exercises" to JsonArray(rest)))
    }

    // ---------------------------------------------------------------- words for the chat

    /** "today", "tomorrow", "Fri 1 Jan", with the year only when it is far off. */
    private fun dayName(day: LocalDate): String = relativeDay(day, today)?.lowercase()
        ?: ("${weekday(day).take(3)} ${day.dayOfMonth} ${month(day).take(3)}" + if (abs(day.toEpochDay() - today.toEpochDay()) > 300) " ${day.year}" else "")
    private fun dayTitle(day: LocalDate) = dayName(day).replaceFirstChar(Char::uppercase)

    private fun short(value: Double) = plain(roundTo(value, 1))
    private fun cardio(km: Double, min: Double, unit: String) = listOfNotNull(if (km != 0.0) "${short(km)} $unit" else null, if (min != 0.0) "${short(min)} min" else null).joinToString(" in ")
    private fun slotName(id: String?) = id.orEmpty().replaceFirstChar(Char::uppercase)

    /** What was saved and where, so that a wrong entry is easy to spot. */
    fun describe(entry: Entry): Line {
        val d = entry.data
        val on = if (d.text("date") == null || d.day == today) "" else " · ${dayName(d.day)}"
        val title = d.text("title").orEmpty()
        val exercise = d.text("exercise").orEmpty()
        return when (entry.type) {
            "food" -> Line(d.text("name").orEmpty(), (if (d.amount("grams") != 0.0) "${short(d.amount("grams"))} ${if (d.text("unit") == "ml") "ml" else "g"} · ${plain(d.amount("kcal"))} kcal · " else "") + slotName(d.text("slot")) + on)
            "water" -> Line("Water", "${plain(d.amount("ml"))} ml$on")
            "weight" -> Line("Weight", "${short(d.amount("kg"))} kg$on")
            "sets" -> Line(exercise, "${plain(d.amount("sets"))} × ${if (d.amount("reps") != 0.0) plain(d.amount("reps")) else "?"}" + (if (d.amount("weight") != 0.0) " at ${short(d.amount("weight"))} ${Workouts(planner).unit}" else "") + on)
            "cardio" -> Line(exercise, cardio(d.amount("km"), d.amount("min"), "km").ifEmpty { "Workout" } + on)
            "task" -> Line(title, "Task · " + (parseDate(d.text("due"))?.let { "due ${dayName(it)}" } ?: "no date"))
            "done" -> Line(title, "Ticked off")
            "delete" -> Line(title, listOfNotNull("From", d.text("slot")?.let(::slotName)?.lowercase(), parseDate(d.text("date"))?.takeIf { d.text("kind") != "task" }?.let(::dayName)).takeIf { it.size > 1 }?.joinToString(" ") ?: "")
            "change" -> {
                val set = d.obj("set") ?: EMPTY
                val was = d.obj("was") ?: EMPTY
                fun part(of: JsonObject) = listOfNotNull(
                    of.number("grams")?.let { "${short(it)} g" }, of.number("ml")?.let { "${plain(it)} ml" }, of.number("kg")?.let { "${short(it)} kg" },
                    (of.text("due") ?: of.text("date"))?.let(::parseDate)?.let(::dayName), of.text("start")?.let { it + (of.text("end")?.let { end -> "–$end" } ?: "") } ?: of.text("end")?.let { "until $it" },
                ).joinToString(" ")
                val (from, to) = part(was) to part(set)
                val parts = listOfNotNull(if (set.text("title") == null) null else "Was “$title”", if (to.isEmpty()) null else if (from.isEmpty()) "To $to" else "From $from to $to")
                Line(set.text("title") ?: title, parts.joinToString(" · "))
            }
            "move", "copy" -> {
                val same = d.from == d.day
                val here = d.text("slot")?.let(::slotName)
                val to = listOfNotNull(d.text("toSlot")?.let(::slotName), if (same) null else dayName(d.day)).joinToString(" ")
                Line(title, "From ${if (same) here ?: dayName(d.from) else listOfNotNull(here, dayName(d.from)).joinToString(" ")} to $to")
            }
            else -> Line(title, (if (d.flag("weekly")) "Every ${weekday(d.day)} from ${dayName(d.day)}" else dayTitle(d.day)) + (d.text("start")?.let { " · $it to ${d.text("end")}" } ?: " · all day"))
        }
    }

    // ---------------------------------------------------------------- look-ups, answered from what is saved

    fun answer(asked: JsonObject): LookUp {
        val today = today
        val on = parseDate(asked.text("date"))
        val day = on ?: today
        val state = dashboard.state.value
        val agenda = Agenda(Planner(state.planner), meals, state.uni)
        val next = asked.flag("next")
        val week = if (next) today.plusDays(7L - today.weekday) else today

        fun events(day: LocalDate, named: Boolean) = agenda.events(day).map { e -> Line(e.title, (if (named) "${dayTitle(day)} · " else "") + (e.start?.let { it + if (e.end != null) " to ${e.end}" else "" } ?: "all day")) }
        fun dueOn(due: LocalDate) = (if (due < today) "Overdue, was due " else "Due ") + dayName(due)
        fun due(from: LocalDate, days: Long) = (0 until days).flatMap { agenda.tasks(from.plusDays(it), today) }.filter { !it.done && it.due != null }.distinctBy { it.id }.map { Line(it.title, dueOn(it.due!!)) }

        return when (asked.text("what")) {
            "tasks" -> LookUp("Open tasks", openTasks().filter { on == null || it.due != null && it.due <= on }.map { Line(it.title, it.due?.let(::dueOn) ?: "No date") }, "today", "No open tasks.")
            "deadlines" -> LookUp(
                if (on != null) "Due ${dayName(on)}" else if (next) "Due next week" else "Due in the next 7 days",
                if (on != null) due(on, 1) else due(week, if (next) 7 else 8), "today", "Nothing is due then.",
            )
            "exams" -> {
                val rows = mutableListOf<Line>()
                var at = day
                while (rows.size < 5 && at < day.plusDays(120)) {
                    agenda.events(at).filter { EXAM.containsMatchIn("${it.title} ${it.notes}") }.mapTo(rows) { Line(it.title, dayTitle(at) + if (it.start != null) " · ${it.start}" else "") }
                    at = at.plusDays(1)
                }
                LookUp("Next exams", rows, "uni", "I can’t find any exams on your schedule.")
            }
            "food" -> meals.run {
                val eaten = Slot.entries.flatMap { slot -> eaten(day, slot).map { Line(it.name, "${slotName(slot.id)} · ${rounded(it.macros.kcal)} kcal" + (it.json.number("grams")?.takeIf { grams -> grams != 0.0 }?.let { grams -> " · ${short(grams)} g" } ?: "")) } }
                val all = eaten(day).run { Line("${rounded(kcal)} of ${rounded(goals.kcal)} kcal", "${rounded(protein)} g protein · ${rounded(carbs)} g carbs · ${rounded(fat)} g fat") }
                LookUp("Eaten ${dayName(day)}", if (eaten.isEmpty()) eaten else listOf(all) + eaten, "meals", "Nothing logged ${dayName(day)}.")
            }
            "water" -> LookUp("Water ${dayName(day)}", listOf(Line("${plain(meals.water(day))} ml", "Goal ${rounded(meals.waterGoal.takeIf { it != 0.0 } ?: 2000.0)} ml")), "meals", "")
            "weight" -> {
                val last = meals.weighIns().lastOrNull { it.day <= day }
                val pace = meals.weight(day)?.kgPerWeek?.let { " · ${if (it > 0) "+" else ""}${plain(it)} kg a week" }.orEmpty()
                LookUp("Weight", listOfNotNull(last?.let { Line("${short(it.kg)} kg", dayTitle(it.day) + pace) }), "meals", "No weight logged yet.")
            }
            "workouts" -> {
                val log = Workouts(planner)
                val sessions = planner.log().objects("sessions").filter { on == null || it.text("date") == "$on" }.sortedByDescending { it.text("date") }.let { if (on == null) it.take(1) else it }
                val last = sessions.firstOrNull()?.let { parseDate(it.text("date")) }
                LookUp(
                    if (on != null) "Workout ${dayName(on)}" else if (last != null) "Last workout, ${dayName(last)}" else "Workouts",
                    sessions.flatMap { it.objects("exercises") }.map { Line(it.text("name").orEmpty(), sets(it.objects("sets"), log.unit)) },
                    "workouts", if (on != null) "No workout logged ${dayName(on)}." else "No workouts logged yet.",
                )
            }
            else -> {
                val all = asked.flag("week") && on == null
                LookUp(
                    if (!all) dayTitle(day) else if (next) "Next week" else "The next 7 days",
                    if (all) (0L..6L).flatMap { events(week.plusDays(it), named = true) } + due(week, 7) else events(day, named = false) + due(day, 1),
                    "today", "Nothing on your schedule and nothing due.",
                )
            }
        }
    }

    private fun rounded(value: Double) = plain(roundTo(value))

    /** "3 × 8 at 60 kg, 6 at 65 kg" */
    private fun sets(sets: List<JsonObject>, unit: String): String {
        val said = sets.map { set ->
            val km = set.amount("km")
            val min = set.amount("min")
            if (km != 0.0 || min != 0.0) cardio(km, min, if (unit == "lb") "mi" else "km") else plain(set.amount("reps")) + if (set.amount("weight") != 0.0) " at ${short(set.amount("weight"))} $unit" else ""
        }
        return buildList {
            var i = 0
            while (i < said.size) {
                val same = said.drop(i).takeWhile { it == said[i] }.size
                add(if (same > 1) "$same × ${said[i]}" else said[i])
                i += same
            }
        }.joinToString()
    }

    private companion object {
        const val MEAL = "meal:"

        /** What two sets must share to be the same one: the Workouts page writes a day's sets anew when it is edited. */
        val SET = listOf("reps", "weight", "km", "min")

        /** The word on its own. Written out, because \b is not the same on Android and in a browser. */
        val EXAM = Regex("(?<![A-Za-z0-9_])(exam|exame|teste|test|frequ[eêÊ]ncia|midterm|recurso)(?![A-Za-z0-9_])", RegexOption.IGNORE_CASE)
    }
}
