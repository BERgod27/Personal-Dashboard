package com.bergod27.day.core

import java.time.LocalDate
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** What a tap on Refeições does: a change to the meals document, what to say about it, and for some the way back. */
class Outcome internal constructor(val said: String?, val change: ((JsonObject) -> JsonObject)?, val undo: ((JsonObject) -> JsonObject)? = null)

private fun says(text: String) = Outcome(text, null)
private fun does(change: (JsonObject) -> JsonObject) = Outcome(null, change)

/** The numbers of a food as they were typed. */
data class TypedMacros(val kcal: String = "", val protein: String = "", val carbs: String = "", val fat: String = "") {
    internal val macros get() = Macros(Pt.parse(kcal) ?: 0.0, Pt.parse(protein) ?: 0.0, Pt.parse(carbs) ?: 0.0, Pt.parse(fat) ?: 0.0)
}

// ---------------------------------------------------------------- the day

/** Logs what was typed; null when that is nothing. */
fun Meals.eat(typed: String, grams: Double, day: LocalDate, slot: Slot): Outcome? = when (val pick = find(typed)) {
    null -> null
    is Pick.Unknown -> says(pick.problem)
    else -> entries(pick, grams).let { entries -> does { it.eat(day, slot, entries) } }
}

fun Meals.uneat(item: Eaten, day: LocalDate, slot: Slot): Outcome = Outcome("${item.name} removido", { it.uneat(day, slot, item.id) }, logAsNow(day))

/** Logs what was planned as eaten: one meal or the whole day. */
fun Meals.eatPlan(day: LocalDate, slot: Slot? = null): Outcome {
    val eaten = (if (slot == null) Slot.entries else listOf(slot)).associateWith { entriesOf(plan(day, it)) }
    val count = eaten.values.sumOf { it.size }
    if (count == 0) return says("As notas do plano não têm valores para registar")
    val said = if (slot != null) "${slot.label} registado" else plural(count, "item planeado registado", "itens planeados registados")
    return Outcome(said, { eaten.entries.fold(it) { doc, (at, items) -> if (items.isEmpty()) doc else doc.eat(day, at, items) } }, logAsNow(day))
}

/** Something that is in no list of foods, such as a meal out. */
fun Meals.eatQuickly(name: String, typed: TypedMacros, day: LocalDate, slot: Slot): Outcome {
    val macros = typed.macros
    if (name.isBlank() || macros.kcal <= 0) return says("Indica um nome e as calorias")
    val entry = Eaten(name.trim(), 0.0, macros)
    return does { it.eat(day, slot, listOf(entry)) }
}

fun Meals.drink(ml: Double, day: LocalDate): Outcome = does { it.addWater(day, ml) }

/** Nothing typed takes the day's weight away. */
fun Meals.weigh(typed: String, day: LocalDate): Outcome {
    val kg = Pt.parse(typed)
    if (typed.isNotBlank() && (kg == null || kg <= 20 || kg >= 400)) return says("Indica o peso em kg, por exemplo 72,5")
    return does { it.measure(day, Measure.WEIGHT, kg) }
}

// ---------------------------------------------------------------- the week

/** Plans what was typed: a saved meal, a food, or else a note. Null when nothing was. */
fun Meals.plan(typed: String, grams: Double, day: LocalDate, slot: Slot): Outcome? = planned(typed, grams)?.let { item -> does { it.plan(day, slot, item) } }

fun Meals.unplan(item: Planned, day: LocalDate, slot: Slot): Outcome =
    Outcome("${label(item)} removido", { it.unplan(day, slot, item.id) }, planAsNow(day.minusDays(day.weekday.toLong())))

/** The plan of the week before on this one, day by day. */
fun Meals.copyWeek(monday: LocalDate): Outcome {
    if (doc.copyWeek(monday) == null) return says("A semana passada não tem plano para copiar")
    return Outcome("Plano da semana passada copiado", { it.copyWeek(monday) ?: it }, planAsNow(monday))
}

fun Meals.clearWeek(monday: LocalDate): Outcome = Outcome("Semana limpa", { it.clearWeek(monday) }, planAsNow(monday))
fun Meals.buy(item: ToBuy, done: Boolean, monday: LocalDate): Outcome = does { it.buy(monday, item.id, done) }

// ---------------------------------------------------------------- foods and saved meals

fun Meals.save(meal: SavedMeal): Outcome {
    if (meal.name.isBlank() || meal.items.isEmpty()) return says("Dá um nome à refeição e adiciona pelo menos um ingrediente")
    val named = meal.copy(id = meal.id.ifEmpty(::newId), name = meal.name.trim())
    return does { it.saveMeal(named) }
}
fun Meals.delete(meal: SavedMeal): Outcome = does { it.without("meals", meal.id) }

fun Meals.addFood(name: String, per100: TypedMacros): Outcome {
    val kcal = Pt.parse(per100.kcal)
    if (name.isBlank() || kcal == null || kcal < 0) return says("Indica o nome do alimento e as calorias")
    if (allFoods.named(name) { it.name } != null) return says("Já existe um alimento com esse nome")
    return does { it.addFood(name.trim(), per100.macros) }
}
fun Meals.delete(food: Food): Outcome = does { it.without("customFoods", food.id) }

// ---------------------------------------------------------------- the body

/** Keeps the measurements of a day; one that is empty is taken away. */
fun Meals.measure(typed: Map<Measure, String>, day: LocalDate): Outcome {
    val values = typed.mapValues { Pt.parse(it.value) }
    if (typed.any { (what, text) -> text.isNotBlank() && values[what].let { it == null || it <= 0 || it >= 400 } }) return says("Os valores têm de ser números positivos")
    return Outcome("Medições de ${Pt.shortDay(day)} guardadas", { values.entries.fold(it) { doc, (what, value) -> doc.measure(day, what, value) } })
}
fun Meals.deleteMeasurements(day: LocalDate): Outcome = does { it.deleteMeasurements(day) }

// ---------------------------------------------------------------- goals and data

fun Meals.aim(goal: Goal, value: Double): Outcome = does { it.setGoal(goal, value) }
fun Meals.aim(targets: Targets): Outcome =
    Outcome("Objetivos atualizados", { targets.goals.run { it.setGoal(Goal.KCAL, kcal).setGoal(Goal.PROTEIN, protein).setGoal(Goal.CARBS, carbs).setGoal(Goal.FAT, fat) } })

private fun profile(name: String, value: JsonElement) = does { it.with("profile" to (it.obj("profile") ?: EMPTY).with(name to value)) }
fun Meals.setSex(sex: String): Outcome = profile("sex", json(sex))
fun Meals.setActivity(activity: Double): Outcome = profile("activity", jsonNumber(activity))
fun Meals.setAim(goal: String): Outcome = profile("goal", json(goal))
fun Meals.setRate(rate: Double): Outcome = profile("rate", jsonNumber(rate))
fun Meals.set(which: PersonNumber, value: Double?, today: LocalDate): Outcome = profile(which.id, value?.takeIf { it in which.range(today) }?.let(::jsonNumber) ?: JsonNull)

/** The website asks twice but can't bring anything back; here it can. */
fun Meals.deleteAll(): Outcome = Outcome("Tudo apagado", { noMeals() }, { doc })

fun Meals.restore(backup: String): Outcome {
    if (backup.isBlank()) return says("Cola primeiro uma cópia na caixa")
    val restored = readMealsBackup(backup) ?: return says("Isso não é uma cópia de segurança das refeições")
    return Outcome("Cópia de segurança restaurada", { restored }, { doc })
}
