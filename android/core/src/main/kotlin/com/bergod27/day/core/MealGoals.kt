package com.bergod27.day.core

import java.time.LocalDate
import kotlinx.serialization.json.JsonObject

// The daily goals, and working them out: from the profile, or better, from what was eaten and how the weight moved.

enum class Goal(internal val id: String, val label: String, val unit: String) {
    KCAL("kcal", "Calorias", "kcal"), PROTEIN("protein", "Proteína", "g"), CARBS("carbs", "Hidratos de carbono", "g"), FAT("fat", "Gordura", "g"), WATER("water", "Água", "ml")
}

fun Meals.goal(which: Goal): Double = when (which) {
    Goal.KCAL -> goals.kcal
    Goal.PROTEIN -> goals.protein
    Goal.CARBS -> goals.carbs
    Goal.FAT -> goals.fat
    Goal.WATER -> waterGoal
}
internal fun JsonObject.setGoal(which: Goal, value: Double): JsonObject = with("goals" to (obj("goals") ?: EMPTY).with(which.id to jsonNumber(value.coerceAtLeast(0.0))))

/** What the calculator knows about the person. A choice is what the document stores and what the screen calls it. */
class Person internal constructor(profile: JsonObject) {
    val sex: String = profile.text("sex").orEmpty()
    val birthYear: Int? = profile.number("birthYear")?.toInt()?.takeIf { it > 0 }
    val height: Double? = profile.number("height")?.takeIf { it > 0 }
    val activity: Double = profile.number("activity") ?: 1.375
    val goal: String = profile.text("goal") ?: "maintain"
    val rate: Double = profile.number("rate") ?: 0.5

    companion object {
        val SEXES = listOf("" to "Escolher", "m" to "Masculino", "f" to "Feminino")
        val ACTIVITIES = listOf(
            1.2 to "Sedentário (trabalho sentado, pouco exercício)", 1.375 to "Pouco ativo (exercício 1 a 3 dias por semana)", 1.55 to "Ativo (exercício 3 a 5 dias por semana)",
            1.725 to "Muito ativo (exercício 6 a 7 dias por semana)", 1.9 to "Extremamente ativo (treino duro e trabalho físico)",
        )
        val GOALS = listOf("lose" to "Perder peso", "maintain" to "Manter o peso", "gain" to "Ganhar peso")
        val RATES = listOf(0.25, 0.5, 0.75, 1.0).map { it to "${Pt.number(it, 2)} kg por semana" }
    }
}

/** The fields of the profile that are typed. A number outside [range] is not kept. */
enum class PersonNumber(internal val id: String, val label: String, val unit: String, private val least: Int, private val most: Int?) {
    BIRTH_YEAR("birthYear", "Ano de nascimento", "", 1920, null), HEIGHT("height", "Altura", "cm", 100, 250), GLASS("glass", "Copo de água", "ml", 50, 1000);

    fun range(today: LocalDate): ClosedFloatingPointRange<Double> = least.toDouble()..(most ?: (today.year - 10)).toDouble()
}

val Meals.person: Person get() = Person(doc.obj("profile") ?: EMPTY)

fun Meals.personNumber(which: PersonNumber): Double? {
    val profile = doc.obj("profile") ?: EMPTY
    return (if (which == PersonNumber.GLASS && which.id !in profile) glass else profile.number(which.id))?.takeIf { it > 0 }
}

/** Goals to aim for. [floored]: the pace that was asked for would have needed less than anyone should eat. */
data class Targets(val goals: Macros, val floored: Boolean) {
    val text: String get() = goals.run { "${Pt.whole(kcal)} kcal · P ${Pt.whole(protein)} g · HC ${Pt.whole(carbs)} g · G ${Pt.whole(fat)} g" }
}

/** What the calculator says. */
class Calculation internal constructor(
    /** Sentences; in one with several parts, every second part is a number that stands out. One with a single part is a hint. */
    val lines: List<List<String>>,
    val targets: Targets?,
    /** From the log and the weights, and not only by the formula. */
    val fromLog: Boolean,
    /** The goals are already these. */
    val inUse: Boolean,
    /** Why the calories are not lower. */
    val warning: String?,
)

private const val KCAL_PER_KG = 7700   // the energy in 1 kg of body weight, by the usual rule of thumb
private const val DAYS = 28L
private const val DAYS_NEEDED = 14

fun Meals.calculate(today: LocalDate): Calculation {
    val kg = latest(Measure.WEIGHT, today)
    val resting = kg?.let { restingBurn(it, today) }
    val formula = resting?.let { it * person.activity }

    // What was eaten on average, less what the body stored or plus what it used up.
    val from = today.minusDays(DAYS)
    val until = today.minusDays(1)
    val logged = (0 until DAYS).map { eaten(from.plusDays(it)).kcal }.filter { it > 0 }
    val slope = slope(weighIns().filter { it.day in from..until })
    val average = logged.average()
    val real = slope?.takeIf { logged.size >= DAYS_NEEDED }?.let { average - it * KCAL_PER_KG }?.takeIf { it > 800 && it < 6000 }

    val burn = real ?: formula
    val targets = if (burn != null && kg != null) targets(burn, kg) else null
    return Calculation(
        listOf(
            when {
                resting != null -> listOf("Metabolismo basal ", "${Pt.whole(resting)} kcal", " · gasto diário pela fórmula ", "${Pt.whole(formula!!)} kcal")
                kg == null -> listOf("Regista o teu peso (em Hoje ou Corpo) e preenche o perfil para calcular o gasto diário.")
                else -> listOf("Preenche o sexo, o ano de nascimento e a altura para calcular o gasto diário.")
            },
            if (real != null) listOf(
                "Pelos teus registos das últimas 4 semanas comeste em média ", "${Pt.whole(average)} kcal", " e o peso variou ", "${Pt.signed(slope * 7, 2)} kg/sem",
                ", por isso gastas cerca de ", "${Pt.whole(real)} kcal", " por dia.",
            ) else listOf(
                "Com $DAYS_NEEDED dias de refeições registados nas últimas 4 semanas e pesagens com pelo menos uma semana de intervalo, " +
                    "o gasto passa a ser calculado pelos teus dados reais (tens ${plural(logged.size, "dia")}).",
            ),
        ),
        targets, real != null, targets?.goals == goals,
        if (targets?.floored == true) "Não sugerimos menos de $leastKcal kcal por dia; um ritmo mais lento chega lá com segurança." else null,
    )
}

/** Mifflin-St Jeor, in kcal a day. */
private fun Meals.restingBurn(kg: Double, today: LocalDate): Double? {
    val cm = person.height ?: return null
    val age = person.birthYear?.takeIf { it > 1900 }?.let { today.year - it }?.takeIf { it > 0 } ?: return null
    val rest = when (person.sex) { "m" -> 5; "f" -> -161; else -> return null }
    return 10 * kg + 6.25 * cm - 5 * age + rest
}

/** Commonly the least without a doctor looking on. */
private val Meals.leastKcal get() = if (person.sex == "f") 1200 else 1500

/** Protein by body weight, fat at a quarter of the calories, and carbs for the rest. */
private fun Meals.targets(burn: Double, kg: Double): Targets {
    val direction = when (person.goal) { "lose" -> -1; "gain" -> 1; else -> 0 }
    val wanted = burn + direction * person.rate * KCAL_PER_KG / 7
    val kcal = wanted.coerceAtLeast(leastKcal.toDouble())
    val protein = kg * when (person.goal) { "lose" -> 2.0; "gain" -> 1.8; else -> 1.6 }
    val fat = kcal * 0.25 / 9
    val carbs = ((kcal - protein * 4 - fat * 9) / 4).coerceAtLeast(0.0)
    fun fives(value: Double) = roundTo(value / 5) * 5
    return Targets(Macros(roundTo(kcal / 10) * 10, fives(protein), fives(carbs), fives(fat)), wanted < leastKcal)
}

/** One of the last seven days. [about]: "segunda, 28/12: 903 kcal" */
data class DayBar(val label: String, val about: String, val kcal: Double, val over: Boolean)

fun Meals.lastDays(today: LocalDate): List<DayBar> = (6L downTo 0).map { back ->
    val day = today.minusDays(back)
    val kcal = eaten(day).kcal
    DayBar(Pt.weekday(day), "${Pt.shortDay(day)}: ${Pt.whole(kcal)} kcal", kcal, kcal > goals.kcal * 1.05)
}

fun Meals.averageOf(days: List<DayBar>): String {
    val logged = days.filter { it.kcal > 0 }
    if (logged.isEmpty()) return "Ainda não há dias registados"
    return "Média de ${Pt.whole(logged.map { it.kcal }.average())} kcal em ${plural(logged.size, "dia registado", "dias registados")} · objetivo ${Pt.whole(goals.kcal)}"
}
