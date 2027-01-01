package com.bergod27.day.core

import java.time.LocalDate
import kotlin.math.floor
import kotlin.math.pow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The meals document ("pd.meals.v1"). The web app's modules/meals/meals.js owns the format, and
// what is worked out from it must be the same there and here (MealsParityTest).

/** Rounds halves up, like the web app. */
internal fun roundTo(value: Double, decimals: Int = 0): Double = 10.0.pow(decimals).let { floor(value * it + 0.5) / it }

enum class Slot(val id: String, val label: String, internal val start: String, internal val end: String) {
    BREAKFAST("breakfast", "Pequeno-almoço", "08:00", "08:30"),
    LUNCH("lunch", "Almoço", "13:00", "13:45"),
    SNACK("snack", "Lanche", "16:30", "16:45"),
    DINNER("dinner", "Jantar", "20:00", "20:45"),
}

private fun JsonObject.macros() = Macros(number("kcal") ?: 0.0, number("protein") ?: 0.0, number("carbs") ?: 0.0, number("fat") ?: 0.0)
private fun Macros.json() = mapOf("kcal" to jsonNumber(kcal), "protein" to jsonNumber(protein), "carbs" to jsonNumber(carbs), "fat" to jsonNumber(fat))

/** Something that was eaten, with its numbers as they were then: changing a food later doesn't change the past. */
class Eaten internal constructor(internal val json: JsonObject) {
    val id: String get() = json.text("id").orEmpty()
    val name: String = Foods.name(json.text("name").orEmpty())
    val macros: Macros = json.macros()

    /** "60 g"; null for something added without a weight. */
    val grams: String? = json.number("grams")?.takeIf { it > 0 }?.let { "${Pt.whole(it)} g" }

    internal constructor(name: String, grams: Double, macros: Macros) : this(JsonObject(mapOf("id" to json(newId()), "name" to json(name), "grams" to jsonNumber(grams)) + macros.json()))
}

/** One line of the week plan: a food, a saved meal or a note. */
class Planned internal constructor(internal val json: JsonObject) {
    val id: String get() = json.text("id").orEmpty()
    internal val food = json.text("foodId").orEmpty()
    internal val meal = json.text("mealId").orEmpty()
    internal val grams = json.number("grams") ?: 0.0
    internal val note = json.text("text").orEmpty()
    internal val isFood = json.text("kind") == "food"
    internal val isMeal = json.text("kind") == "meal"
    val isNote: Boolean get() = !isFood && !isMeal
}

data class Ingredient(val food: String, val grams: Double)

/** A meal that is eaten often, to log or plan in one go. */
data class SavedMeal(val id: String, val name: String, val items: List<Ingredient>)

/** An amount on its way to a goal. */
data class Progress(val label: String, val value: Double, val goal: Double, val unit: String) {
    val part: Double get() = if (goal > 0) (value / goal).coerceIn(0.0, 1.0) else 0.0

    /** Past the goal by more than a twentieth. */
    val over: Boolean get() = goal > 0 && value > goal * 1.05
}

/** Something to buy for the week; [id] is the food's. */
data class ToBuy(val id: String, val name: String, val amount: String, val done: Boolean)

class Meals(internal val doc: JsonObject) {
    val goals: Macros = (doc.obj("goals") ?: EMPTY).let {
        Macros(it.number("kcal") ?: 2200.0, it.number("protein") ?: 140.0, it.number("carbs") ?: 250.0, it.number("fat") ?: 70.0)
    }
    val waterGoal: Double = doc.obj("goals")?.number("water") ?: 2000.0

    /** One glass, in ml: what the water button adds. */
    val glass: Double = doc.obj("profile")?.number("glass")?.takeIf { it > 0 } ?: 250.0

    /** The foods that were added by hand. */
    val mine: List<Food> = doc.objects("customFoods").map { Food(it.text("id").orEmpty(), it.text("name").orEmpty(), it.macros(), Foods.MINE) }
    internal val allFoods get() = Foods.all + mine
    val saved: List<SavedMeal> = doc.objects("meals").map { meal ->
        SavedMeal(meal.text("id").orEmpty(), meal.text("name").orEmpty(), meal.objects("items").map { Ingredient(it.text("foodId").orEmpty(), it.number("grams") ?: 0.0) })
    }
    private fun food(id: String) = Foods[id] ?: mine.find { it.id == id }

    fun eaten(day: LocalDate, slot: Slot): List<Eaten> = doc.obj("log")?.obj(day.toString())?.objects(slot.id).orEmpty().map(::Eaten)
    fun eaten(day: LocalDate): Macros = Slot.entries.flatMap { eaten(day, it) }.sum { it.macros }
    fun water(day: LocalDate): Double = doc.obj("water")?.number(day.toString()) ?: 0.0
    fun plan(day: LocalDate, slot: Slot): List<Planned> = doc.obj("plan")?.obj(day.toString())?.objects(slot.id).orEmpty().map(::Planned)

    /** What the day has so far, against the goals: calories first. */
    fun progress(day: LocalDate): List<Progress> = eaten(day).let {
        listOf(Progress("Calorias", it.kcal, goals.kcal, "kcal"), Progress("Proteína", it.protein, goals.protein, "g"), Progress("Hidratos", it.carbs, goals.carbs, "g"), Progress("Gordura", it.fat, goals.fat, "g"))
    }
    fun waterProgress(day: LocalDate): Progress = Progress("Água", water(day), waterGoal, "ml")

    /** "Faltam 1297 kcal hoje" */
    fun left(day: LocalDate): String = (goals.kcal - eaten(day).kcal).let { if (it >= 0) "Faltam ${Pt.whole(it)} kcal hoje" else "${Pt.whole(-it)} kcal acima do objetivo" }

    fun macros(meal: SavedMeal): Macros = meal.items.sum { food(it.food)?.macros(it.grams) ?: Macros() }
    fun macros(planned: List<Planned>): Macros = planned.sum { p ->
        if (p.isFood) food(p.food)?.macros(p.grams) ?: Macros() else saved.find { p.isMeal && it.id == p.meal }?.let(::macros) ?: Macros()
    }

    fun label(item: Ingredient): String = "${food(item.food)?.name ?: item.food} · ${Pt.whole(item.grams)} g"
    fun label(planned: Planned): String = when {
        planned.isFood -> "${food(planned.food)?.name ?: "Alimento desconhecido"} · ${Pt.whole(planned.grams)} g"
        planned.isMeal -> saved.find { it.id == planned.meal }?.name ?: "Refeição apagada"
        else -> planned.note
    }

    /** What goes in the log for [items]. */
    internal fun entries(items: List<Ingredient>): List<Eaten> = items.mapNotNull { (id, grams) ->
        food(id)?.let { food -> Eaten(food.name, grams, food.macros(grams).run { Macros(roundTo(kcal, 1), roundTo(protein, 1), roundTo(carbs, 1), roundTo(fat, 1)) }) }
    }
    internal fun entries(pick: Pick, grams: Double): List<Eaten> = when (pick) {
        is Pick.OneFood -> entries(listOf(Ingredient(pick.food.id, grams)))
        is Pick.OneMeal -> entries(pick.meal.items)
        is Pick.Unknown -> emptyList()
    }

    /** What a plan puts in the log when it was eaten. Its notes have no numbers, so they stay out. */
    internal fun entriesOf(planned: List<Planned>): List<Eaten> = planned.flatMap { p ->
        entries(if (p.isFood) listOf(Ingredient(p.food, p.grams)) else saved.find { p.isMeal && it.id == p.meal }?.items.orEmpty())
    }

    /** Planned meals, on the schedule at the usual times. */
    internal fun schedule(day: LocalDate): List<DayEvent> = Slot.entries.mapNotNull { slot ->
        val planned = plan(day, slot).ifEmpty { return@mapNotNull null }
        DayEvent(
            id = "meal-$day-${slot.id}", title = "${slot.label}: ${planned.joinToString { label(it) }}",
            start = slot.start, end = slot.end, category = Category.MEAL, source = "meal plan",
        )
    }

    /** What the plan of the week from [monday] needs, with what was ticked off. */
    fun shopping(monday: LocalDate): List<ToBuy> {
        val needed = (0L..6L).flatMap { doc.obj("plan")?.obj(monday.plusDays(it).toString())?.run { keys.flatMap(::objects) }.orEmpty() }.map(::Planned)
            .flatMap { p -> if (p.isFood) listOf(Ingredient(p.food, p.grams)) else saved.find { p.isMeal && it.id == p.meal }?.items.orEmpty() }
        val done = doc.obj("shopping")?.obj(monday.toString()) ?: EMPTY
        return needed.groupBy({ it.food }, { it.grams }).map { (id, amounts) ->
            val grams = amounts.sum()
            ToBuy(id, food(id)?.name ?: id, if (grams >= 1000) "${Pt.number(grams / 1000)} kg" else "${Pt.whole(grams)} g", done.flag(id))
        }.sortedBy { fold(it.name) }
    }

    // For undo: a change that puts things back to what they are now.
    internal fun logAsNow(day: LocalDate): (JsonObject) -> JsonObject = asNow(listOf("log" to day))
    internal fun planAsNow(monday: LocalDate): (JsonObject) -> JsonObject = asNow((0L..6L).map { "plan" to monday.plusDays(it) })
    private fun asNow(places: List<Pair<String, LocalDate>>): (JsonObject) -> JsonObject {
        val was = places.map { (part, day) -> Triple(part, "$day", doc.obj(part)?.get("$day")) }
        return { doc -> was.fold(doc) { all, (part, day, value) -> all.with(part to (all.obj(part) ?: EMPTY).with(day to value)) } }
    }
}

private fun <T> List<T>.sum(of: (T) -> Macros): Macros = fold(Macros()) { sum, it -> sum + of(it) }

// ---------------------------------------------------------------- changes

/** Changes a field of one of the document's parts that are kept by day. */
private fun JsonObject.on(part: String, day: LocalDate, change: (JsonObject) -> JsonObject?): JsonObject {
    val days = obj(part) ?: EMPTY
    return with(part to days.with("$day" to change(days.obj("$day") ?: EMPTY)))
}
private fun JsonObject.append(slot: Slot, items: List<JsonObject>) = with(slot.id to JsonArray((get(slot.id) as? JsonArray).orEmpty() + items))
internal fun JsonObject.without(list: String, id: String) = with(list to JsonArray(objects(list).filter { it.text("id") != id }))

internal fun JsonObject.eat(day: LocalDate, slot: Slot, entries: List<Eaten>): JsonObject = on("log", day) { it.append(slot, entries.map(Eaten::json)) }
/** With another [Eaten] in its place, which has the same id. */
internal fun JsonObject.eatInstead(day: LocalDate, slot: Slot, now: JsonObject): JsonObject =
    on("log", day) { it.with(slot.id to JsonArray(it.objects(slot.id).map { old -> if (old.text("id") == now.text("id")) now else old })) }
internal fun JsonObject.uneat(day: LocalDate, slot: Slot, id: String): JsonObject = on("log", day) { it.without(slot.id, id) }

fun JsonObject.addWater(day: LocalDate, ml: Double): JsonObject {
    val water = obj("water") ?: EMPTY
    val total = roundTo((water.number("$day") ?: 0.0) + ml).toLong()
    return with("water" to water.with("$day" to if (total > 0) JsonPrimitive(total) else null))
}

/** What was typed, to plan: a saved meal, a food, or else a note. */
internal fun Meals.planned(typed: String, grams: Double): Planned? {
    val fields = when (val pick = find(typed) ?: return null) {
        is Pick.OneFood -> mapOf("kind" to json("food"), "foodId" to json(pick.food.id), "grams" to jsonNumber(grams))
        is Pick.OneMeal -> mapOf("kind" to json("meal"), "mealId" to json(pick.meal.id))
        is Pick.Unknown -> mapOf("kind" to json("note"), "text" to json(pick.text))
    }
    return Planned(JsonObject(mapOf("id" to json(newId())) + fields))
}
internal fun JsonObject.plan(day: LocalDate, slot: Slot, planned: Planned): JsonObject = on("plan", day) { it.append(slot, listOf(planned.json)) }
internal fun JsonObject.unplan(day: LocalDate, slot: Slot, id: String): JsonObject = on("plan", day) { it.without(slot.id, id) }
internal fun JsonObject.clearWeek(monday: LocalDate): JsonObject = with("plan" to (obj("plan") ?: EMPTY).with(*Array(7) { "${monday.plusDays(it.toLong())}" to null }))

/** The plan of the week before on this one, day by day; null when there was none. */
internal fun JsonObject.copyWeek(monday: LocalDate): JsonObject? {
    val before = (0L..6L).mapNotNull { i -> obj("plan")?.obj("${monday.plusDays(i - 7)}")?.let { monday.plusDays(i) to it } }
    if (before.none { (_, plan) -> plan.keys.any { plan.objects(it).isNotEmpty() } }) return null
    return before.fold(this) { doc, (day, plan) ->
        doc.on("plan", day) { JsonObject(plan.mapValues { (slot, _) -> JsonArray(plan.objects(slot).map { it.with("id" to json(newId())) }) }) }
    }
}
internal fun JsonObject.buy(monday: LocalDate, food: String, done: Boolean): JsonObject = on("shopping", monday) { it.with(food to JsonPrimitive(done)) }

internal fun JsonObject.saveMeal(meal: SavedMeal): JsonObject {
    val new = JsonObject(mapOf("id" to json(meal.id), "name" to json(meal.name), "items" to JsonArray(meal.items.map { JsonObject(mapOf("foodId" to json(it.food), "grams" to jsonNumber(it.grams))) })))
    val meals = objects("meals")
    return with("meals" to JsonArray(if (meals.any { it.text("id") == meal.id }) meals.map { if (it.text("id") == meal.id) new else it } else meals + new))
}

internal fun JsonObject.addFood(name: String, per100: Macros): JsonObject =
    with("customFoods" to JsonArray(objects("customFoods") + JsonObject(mapOf("id" to json("c-${newId()}"), "name" to json(name)) + per100.json())))

// ---------------------------------------------------------------- backups

/** The whole document, with the fields that an older or a new one doesn't have yet. */
internal fun JsonObject.complete(): JsonObject {
    fun JsonObject.fill(defaults: JsonObject) = with(*defaults.filterKeys { this[it] == null || this[it] == JsonNull }.map { it.key to it.value }.toTypedArray())
    val filled = fill(NEW_MEALS)
    val log = filled.obj("log") ?: EMPTY
    return filled.with(
        "goals" to (filled.obj("goals") ?: EMPTY).fill(NEW_MEALS.obj("goals")!!), "profile" to (filled.obj("profile") ?: EMPTY).fill(NEW_MEALS.obj("profile")!!),
        "log" to JsonObject(log.mapValues { (_, day) ->
            (day as? JsonObject)?.let { slots -> JsonObject(slots.mapValues { (_, entries) -> (entries as? JsonArray)?.let { list -> JsonArray(list.map { (it as? JsonObject)?.renamed() ?: it }) } ?: entries }) } ?: day
        }),
    )
}
private fun JsonObject.renamed() = text("name")?.let { name -> Foods.name(name).takeIf { it != name } }?.let { with("name" to json(it)) } ?: this

private val NEW_MEALS = parseObject(
    """{"version":1,"goals":{"kcal":2200,"protein":140,"carbs":250,"fat":70,"water":2000},"customFoods":[],"meals":[],"plan":{},"log":{},"shopping":{},"water":{},"body":{},
    "profile":{"sex":"","birthYear":null,"height":null,"activity":1.375,"goal":"maintain","rate":0.5,"glass":250}}""",
)!!

internal fun noMeals(): JsonObject = NEW_MEALS

/** The meals as a file or a text to keep. */
fun Meals.backup(pretty: Boolean = true): String = doc.complete().toText(pretty)

/** A backup read back; null when the text is something else. */
internal fun readMealsBackup(text: String): JsonObject? = readBackup(text)?.takeIf { it.int("version") == 1 && it.obj("log") != null }?.complete()
