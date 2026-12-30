package com.bergod27.day.core

import java.time.LocalDate
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlinx.serialization.json.JsonObject

// Weight and measurements, kept in the meals document by day.

enum class Measure(internal val id: String, val label: String, val unit: String) {
    WEIGHT("weight", "Peso", "kg"), WAIST("waist", "Cintura", "cm"), NECK("neck", "Pescoço", "cm"), HIPS("hips", "Anca", "cm")
}

/** The smoothed weight, and its change per week when there are enough weigh-ins to tell. */
data class Weight(val trend: Double, val kgPerWeek: Double?) {
    /** "tendência 74,5 kg · −0,3 kg/sem", without the first word. */
    val text: String get() = "${Pt.number(trend)} kg" + (kgPerWeek?.let { " · ${Pt.signed(it)} kg/sem" } ?: "")
}

/** A day on the scales. [trend] is an average that smooths what water and salt do from one day to the next. */
data class WeighIn(val day: LocalDate, val kg: Double, val trend: Double)

private fun Meals.body(): Map<LocalDate, JsonObject> = doc.obj("body").orEmpty().mapNotNull { (key, value) -> parseDate(key)?.let { day -> (value as? JsonObject)?.let { day to it } } }.toMap().toSortedMap()
private fun JsonObject.measured(what: Measure): Double? = number(what.id)?.takeIf { it > 0 }

fun Meals.measured(day: LocalDate, what: Measure): Double? = doc.obj("body")?.obj("$day")?.measured(what)

/** The last value up to and including [day]. */
fun Meals.latest(what: Measure, day: LocalDate): Double? = body().entries.lastOrNull { (at, values) -> at <= day && values.measured(what) != null }?.value?.measured(what)

/** All of them, the oldest first. The trend moves by a tenth of the difference each day, also for the days in between. */
fun Meals.weighIns(): List<WeighIn> {
    var last: WeighIn? = null
    return body().mapNotNull { (day, values) ->
        val kg = values.measured(Measure.WEIGHT) ?: return@mapNotNull null
        val trend = last?.let { it.trend + (1 - 0.9.pow(max(1.0, (day.toEpochDay() - it.day.toEpochDay()).toDouble()))) * (kg - it.trend) } ?: kg
        WeighIn(day, kg, trend).also { last = it }
    }
}

fun Meals.weight(day: LocalDate): Weight? {
    val weighIns = weighIns().filter { it.day <= day }
    return Weight(roundTo((weighIns.lastOrNull() ?: return null).trend, 1), slope(weighIns.filter { it.day >= day.minusDays(27) })?.let { roundTo(it * 70) / 10 })
}

/** Least-squares change in kg per day; null with fewer than two weigh-ins or seven days. */
internal fun slope(points: List<WeighIn>): Double? {
    if (points.size < 2 || points.last().day.toEpochDay() - points.first().day.toEpochDay() < 7) return null
    val days = points.map { it.day.toEpochDay().toDouble() }
    val meanDay = days.average()
    val meanKg = points.map { it.kg }.average()
    return points.indices.sumOf { (days[it] - meanDay) * (points[it].kg - meanKg) } / days.sumOf { (it - meanDay).pow(2) }
}

/** The weight now and how it has moved, in words. Empty before the first weigh-in. */
fun Meals.weightStats(today: LocalDate): List<Stat> {
    val all = weighIns()
    val last = all.lastOrNull() ?: return emptyList()
    fun change(days: Long) = all.lastOrNull { it.day <= last.day.minusDays(days) }?.let { "${Pt.signed(last.trend - it.trend)} kg" } ?: "—"
    val pace = slope(all.filter { it.day in today.minusDays(27)..today })
    return listOf(
        Stat("Tendência", "${Pt.number(last.trend)} kg", ""), Stat("7 dias", change(7), ""), Stat("30 dias", change(30), ""),
        Stat("Ritmo (4 semanas)", pace?.let { "${Pt.signed(it * 7, 2)} kg/sem" } ?: "—", ""),
    )
}

/** The weigh-ins of a while, to draw: how high and low the drawing goes, and what it says in words. */
class WeightChart internal constructor(val points: List<WeighIn>) {
    private val all = points.flatMap { listOf(it.kg, it.trend) }
    private val middle = if (all.isEmpty()) 0.0 else (all.max() + all.min()) / 2

    /** At least 2 kg from bottom to top, so a quiet week looks quiet. */
    val high: Double = maxOf(all.maxOrNull() ?: 0.0, middle + 1)
    val low: Double = minOf(all.minOrNull() ?: 0.0, middle - 1)

    val about: String get() {
        val (first, last) = points.first() to points.last()
        return "Peso de ${Pt.shortDay(first.day)} a ${Pt.shortDay(last.day)}: de ${Pt.number(first.trend)} para ${Pt.number(last.trend)} kg (tendência)"
    }
}

fun Meals.weightChart(today: LocalDate, days: Int): WeightChart = WeightChart(weighIns().filter { it.day > today.minusDays(days.toLong()) })

/** What the measurements up to [day] say together: "IMC 23,3 · gordura corporal ≈ 14,5 % …"; empty when they say nothing yet. */
fun Meals.bodyFacts(day: LocalDate): String {
    val kg = latest(Measure.WEIGHT, day)
    val waist = latest(Measure.WAIST, day)
    val cm = person.height
    val fat = bodyFat(day)
    return listOfNotNull(
        if (kg != null && cm != null) "IMC ${Pt.number(kg / (cm / 100).pow(2))}" else null,
        fat?.let { "gordura corporal ≈ ${Pt.number(it)} % (método da Marinha dos EUA)" },
        if (fat != null && kg != null) "massa magra ≈ ${Pt.number(kg * (1 - fat / 100))} kg" else null,
        if (waist != null && cm != null) "cintura/altura ${Pt.number(waist / cm, 2)}" else null,
    ).joinToString(" · ")
}

/** What is still needed to say more. */
fun Meals.bodyHint(day: LocalDate): String? = when {
    person.height == null || person.sex.isEmpty() -> "Indica o sexo e a altura em Objetivos e histórico para veres o IMC e a gordura corporal estimada."
    bodyFat(day) == null -> "Com cintura e pescoço${if (person.sex == "f") " e anca" else ""} estimamos a gordura corporal."
    else -> null
}

/** Per cent of body fat, by the U.S. Navy's formula. For women it needs the hips too. */
private fun Meals.bodyFat(day: LocalDate): Double? {
    val cm = person.height ?: return null
    val waist = latest(Measure.WAIST, day) ?: return null
    val neck = latest(Measure.NECK, day) ?: return null
    val hips = latest(Measure.HIPS, day)
    val density = when {
        person.sex == "m" && waist > neck -> 1.0324 - 0.19077 * log10(waist - neck) + 0.15456 * log10(cm)
        person.sex == "f" && hips != null && waist + hips > neck -> 1.29579 - 0.35004 * log10(waist + hips - neck) + 0.221 * log10(cm)
        else -> return null
    }
    return (495 / density - 450).takeIf { it > 2 && it < 70 }
}

/** One day of the history: the weight, its trend, waist, neck and hips, with "—" for what wasn't measured. */
data class Measured(val day: LocalDate, val values: List<String>)

/** The newest first. */
fun Meals.measurements(): List<Measured> {
    val trend = weighIns().associate { it.day to it.trend }
    return body().map { (day, values) ->
        fun of(what: Measure) = values.measured(what)
        Measured(day, listOf(of(Measure.WEIGHT), trend[day], of(Measure.WAIST), of(Measure.NECK), of(Measure.HIPS)).map { if (it == null) "—" else Pt.number(it) })
    }.reversed()
}

/** Keeps a measurement of [day], to a tenth; null or 0 takes it away. */
internal fun JsonObject.measure(day: LocalDate, what: Measure, value: Double?): JsonObject {
    val body = obj("body") ?: EMPTY
    val values = (body.obj("$day") ?: EMPTY).with(what.id to value?.takeIf { it > 0 }?.let { jsonNumber(roundTo(it, 1)) })
    return with("body" to body.with("$day" to values.takeIf { it.isNotEmpty() }))
}
internal fun JsonObject.deleteMeasurements(day: LocalDate): JsonObject = with("body" to (obj("body") ?: EMPTY).with("$day" to null))
