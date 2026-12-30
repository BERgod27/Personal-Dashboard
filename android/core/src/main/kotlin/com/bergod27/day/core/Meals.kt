package com.bergod27.day.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow

// The part of the meals document ("pd.meals.v1") that Today shows. The web app's
// modules/meals/meals.js owns the format; the sums here follow it (WebParityTest).

data class Macros(val kcal: Double = 0.0, val protein: Double = 0.0, val carbs: Double = 0.0, val fat: Double = 0.0) {
    operator fun plus(o: Macros) = Macros(kcal + o.kcal, protein + o.protein, carbs + o.carbs, fat + o.fat)
}

/** The smoothed weight, and its change per week when there are enough weigh-ins to tell. */
data class Weight(val trend: Double, val kgPerWeek: Double?)

/** Rounds halves up, like the web app. */
internal fun roundTo(value: Double, decimals: Int = 0): Double = 10.0.pow(decimals).let { floor(value * it + 0.5) / it }

class Meals(private val doc: JsonObject, private val foods: Map<String, String>) {
    private enum class Slot(val id: String, val label: String, val start: String, val end: String) {
        BREAKFAST("breakfast", "Pequeno-almoço", "08:00", "08:30"),
        LUNCH("lunch", "Almoço", "13:00", "13:45"),
        SNACK("snack", "Lanche", "16:30", "16:45"),
        DINNER("dinner", "Jantar", "20:00", "20:45"),
    }

    val goals: Macros = (doc.obj("goals") ?: EMPTY).let {
        Macros(it.number("kcal") ?: 2200.0, it.number("protein") ?: 140.0, it.number("carbs") ?: 250.0, it.number("fat") ?: 70.0)
    }
    val waterGoal: Double = doc.obj("goals")?.number("water") ?: 2000.0

    /** One glass, in ml: what the water button adds. */
    val glass: Double = doc.obj("profile")?.number("glass")?.takeIf { it > 0 } ?: 250.0

    private val customFoods = doc.objects("customFoods").associate { it.text("id") to it.text("name") }
    private val savedMeals = doc.objects("meals").associate { it.text("id") to it.text("name") }

    fun eaten(day: LocalDate): Macros {
        val log = doc.obj("log")?.obj(day.toString()) ?: return Macros()
        return Slot.entries.flatMap { log.objects(it.id) }.fold(Macros()) { sum, e ->
            sum + Macros(e.number("kcal") ?: 0.0, e.number("protein") ?: 0.0, e.number("carbs") ?: 0.0, e.number("fat") ?: 0.0)
        }
    }

    fun water(day: LocalDate): Double = doc.obj("water")?.number(day.toString()) ?: 0.0

    /** Planned meals, on the schedule at the usual times. */
    internal fun planned(day: LocalDate): List<DayEvent> {
        val plan = doc.obj("plan")?.obj(day.toString()) ?: return emptyList()
        return Slot.entries.mapNotNull { slot ->
            val items = plan.objects(slot.id).ifEmpty { return@mapNotNull null }
            DayEvent(
                id = "meal-$day-${slot.id}", title = "${slot.label}: ${items.joinToString { label(it) }}",
                start = slot.start, end = slot.end, category = Category.MEAL, source = "meal plan",
            )
        }
    }

    private fun label(item: JsonObject): String = when (item.text("kind")) {
        "food" -> {
            val name = item.text("foodId").let { foods[it] ?: customFoods[it] } ?: "Alimento desconhecido"
            "$name · ${roundTo(item.number("grams") ?: 0.0).toLong()} g"
        }
        "meal" -> savedMeals[item.text("mealId")] ?: "Refeição apagada"
        else -> item.text("text").orEmpty()
    }

    /** An exponential moving average over the weigh-ins up to [day], so water swings don't show. */
    fun weight(day: LocalDate): Weight? {
        val weighIns = doc.obj("body").orEmpty().mapNotNull { (key, value) ->
            val date = parseDate(key)?.takeIf { it <= day }
            val kg = (value as? JsonObject)?.number("weight")?.takeIf { it > 0 }
            if (date != null && kg != null) date.toEpochDay() to kg else null
        }.sortedBy { it.first }
        val last = weighIns.zipWithNext().fold(weighIns.firstOrNull()?.second ?: return null) { trend, (before, now) ->
            trend + (1 - 0.9.pow(max(1.0, (now.first - before.first).toDouble()))) * (now.second - trend)
        }
        val recent = weighIns.filter { it.first >= day.toEpochDay() - 27 }
        return Weight(roundTo(last, 1), slope(recent)?.let { roundTo(it * 7, 1) })
    }

    /** Least-squares change in kg per day; null with fewer than two weigh-ins or seven days. */
    private fun slope(points: List<Pair<Long, Double>>): Double? {
        if (points.size < 2 || points.last().first - points.first().first < 7) return null
        val meanDay = points.map { it.first.toDouble() }.average()
        val meanKg = points.map { it.second }.average()
        return points.sumOf { (d, kg) -> (d - meanDay) * (kg - meanKg) } / points.sumOf { (d, _) -> (d - meanDay).pow(2) }
    }
}

fun JsonObject.addWater(day: LocalDate, ml: Double): JsonObject {
    val water = obj("water") ?: EMPTY
    val total = roundTo((water.number(day.toString()) ?: 0.0) + ml).toLong()
    return with("water" to water.with(day.toString() to if (total > 0) JsonPrimitive(total) else null))
}

/** The built-in foods by id, exported from modules/meals/meals.js by tools/web-fixtures.mjs. */
val foodNames: Map<String, String> by lazy {
    val file = Meals::class.java.getResource("/foods.json") ?: return@lazy emptyMap()
    parseObject(file.readText())?.run { keys.associateWith { text(it).orEmpty() } }.orEmpty()
}
