package com.bergod27.day.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive

data class Macros(val kcal: Double = 0.0, val protein: Double = 0.0, val carbs: Double = 0.0, val fat: Double = 0.0) {
    operator fun plus(o: Macros) = Macros(kcal + o.kcal, protein + o.protein, carbs + o.carbs, fat + o.fat)
    operator fun times(n: Double) = Macros(kcal * n, protein * n, carbs * n, fat * n)

    /** "233 kcal · P 10 · HC 40 · G 4" */
    val line: String get() = "${Pt.whole(kcal)} kcal · P ${Pt.whole(protein)} · HC ${Pt.whole(carbs)} · G ${Pt.whole(fat)}"
}

/** A food, with what 100 g of it have (100 ml of a drink). */
data class Food(val id: String, val name: String, val per100: Macros, val group: String) {
    internal val key = foodKey(name)
    val mine: Boolean get() = group == Foods.MINE
    fun macros(grams: Double): Macros = per100 * (grams / 100)
}

/** Lower case without accents or punctuation, so "feijao frade" finds "Feijão-frade". */
internal fun foodKey(text: String): String = fold(text).replace(BETWEEN_WORDS, " ").trim()
private val BETWEEN_WORDS = Regex("[^a-z0-9%]+")

/** Every word of [query] is somewhere in [text]; both are keys. */
internal fun hasWords(text: String, query: String): Boolean = query.split(' ').all { it in text }

/** The foods that come with the app: the website's own, exported from modules/meals/meals.js by tools/web-fixtures.mjs. */
object Foods {
    /** The group of the foods that were added by hand. */
    const val MINE = "Os meus alimentos"

    private val file = parseObject(resource("/foods.json"))!!
    val all: List<Food> = (file["groups"] as JsonArray).flatMap { group ->
        val (name, foods) = group as JsonArray
        (foods as JsonArray).map { food ->
            val (id, label) = (food as JsonArray).take(2).map { it.jsonPrimitive.content }
            val (kcal, protein, carbs, fat) = food.drop(2).map { it.jsonPrimitive.double }
            Food(id, label, Macros(kcal, protein, carbs, fat), name.jsonPrimitive.content)
        }
    }
    val groups: List<String> = listOf(MINE) + all.map { it.group }.distinct()
    private val byId = all.associateBy { it.id }
    private val renamed = file.obj("renamed")!!

    operator fun get(id: String): Food? = byId[id]

    /** What a food is called now. The log keeps names as they were, and the first ones were in English. */
    internal fun name(logged: String): String = renamed.text(logged)?.let(byId::get)?.name ?: logged
}

/** What was typed in a food box: something to eat, or nothing that is known. */
sealed interface Pick {
    data class OneFood(val food: Food) : Pick
    data class OneMeal(val meal: SavedMeal) : Pick
    data class Unknown(val text: String, val matches: Int) : Pick {
        val problem: String get() =
            if (matches > 1) "Há $matches alimentos com \"$text\". Escolhe um da lista."
            else "Não há nenhum alimento \"$text\". Junta-o em Alimentos e refeições, ou usa Adicionar rápido."
    }
}

/** One line of the list under a food box; [text] is what a tap puts in the box. A saved meal needs no weight. */
data class Suggestion(val text: String, val about: String, val isMeal: Boolean)

private const val MEAL_PREFIX = "Refeição: "
private val MEAL_PREFIXES = listOf(MEAL_PREFIX, "Meal: ")

internal fun <T> List<T>.named(name: String, nameOf: (T) -> String): T? {
    val typed = name.trim().lowercase()
    val key = foodKey(name)
    return find { nameOf(it).lowercase() == typed } ?: find { foodKey(nameOf(it)) == key }
}

/** Finds what was typed: a saved meal unless only [foods] will do, a food by its name, or the only one that has these words. Null when nothing was typed. */
fun Meals.find(typed: String, foods: Boolean = false): Pick? {
    val text = typed.trim().ifEmpty { return null }
    if (!foods) {
        val names = MEAL_PREFIXES.filter(text::startsWith).map(text::removePrefix) + text
        names.firstNotNullOfOrNull { name -> saved.named(name) { it.name } }?.let { return Pick.OneMeal(it) }
    }
    allFoods.named(text) { it.name }?.let { return Pick.OneFood(it) }
    val key = foodKey(text)
    val matches = allFoods.filter { key in it.key }.ifEmpty { allFoods.filter { hasWords(it.key, key) } }
    return matches.singleOrNull()?.let(Pick::OneFood) ?: Pick.Unknown(text, matches.size)
}

/** What can be meant by the text so far, the likeliest first. Before anything is typed that is the saved meals. */
fun Meals.suggest(typed: String, foods: Boolean = false): List<Suggestion> {
    val key = foodKey(MEAL_PREFIXES.fold(typed.trimStart()) { text, prefix -> text.removePrefix(prefix) })
    fun <T> List<T>.matches(keyOf: (T) -> String) = filter { hasWords(keyOf(it), key) }.sortedBy { keyOf(it).let { name -> if (name.startsWith(key)) 0 else if (" $key" in name) 1 else 2 } }
    val meals = if (foods) emptyList() else saved.matches { foodKey(it.name) }.map { Suggestion(MEAL_PREFIX + it.name, "${Pt.whole(macros(it).kcal)} kcal", true) }
    return meals + if (key.isEmpty()) emptyList() else allFoods.matches { it.key }.map { Suggestion(it.name, "${Pt.whole(it.per100.kcal)} kcal/100 g", false) }
}

/** The list of all foods: those with every word of [search] in the name or the group, in one [group] or in all. */
fun Meals.foods(search: String, group: String?): List<Food> {
    val key = foodKey(search)
    return (mine + Foods.all).filter { (group == null || it.group == group) && (key.isEmpty() || hasWords(foodKey("${it.name} ${it.group}"), key)) }
}
