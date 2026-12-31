package com.bergod27.day.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double

/** Refeições must say and save the same as the website's, word for word and tap by tap (tools/fixtures/meals.mjs). */
class MealsParityTest {
    private val web = parseObject(javaClass.getResource("/meals.json")!!.readText())!!
    private val docs = (web["docs"] as JsonArray).map { it as? JsonObject ?: EMPTY }
    private val today = LocalDate.parse("2026-10-07")
    private val monday = LocalDate.parse("2026-10-05")

    private fun MutableList<String>.say(vararg words: String?) = words.forEach { if (it != null) add(it) }
    private fun percent(part: Double) = BigDecimal(part * 100).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "%"
    private fun MutableList<String>.say(bar: Progress) = say(bar.label, Pt.whole(bar.value), "/ ${Pt.whole(bar.goal)} ${bar.unit}", percent(bar.part), if (bar.over) "over" else null)

    @Test
    fun `every screen has the same words in the same order`() {
        for (screen in web.objects("screens")) {
            val meals = Meals(docs[screen.int("doc")!!])
            val back = screen.int("back")?.toLong() ?: 0
            assertWords(screen, when (screen.text("tab")) {
                "today" -> day(meals, today.minusDays(back))
                "plan" -> plan(meals, monday.minusWeeks(back))
                "foods" -> foods(meals, null, screen.text("search").orEmpty(), screen.text("group"))
                "body" -> body(meals, today.minusDays(back), screen.int("range") ?: 90)
                else -> goals(meals)
            })
        }
    }

    private fun day(meals: Meals, day: LocalDate) = buildList<String> {
        say(Pt.longDay(day))
        meals.progress(day).forEach { say(it) }
        say(meals.left(day))
        say(meals.waterProgress(day))
        val measured = meals.measured(day, Measure.WEIGHT)
        say("Peso", meals.weight(day)?.let { "tendência ${it.text}" } ?: "sem registos", "${meals.latest(Measure.WEIGHT, day)?.let { Pt.number(it) } ?: "kg"}|${measured?.let { Pt.number(it) }.orEmpty()}", "kg")
        for (slot in Slot.entries) {
            val eaten = meals.eaten(day, slot)
            say(slot.label, "${Pt.whole(eaten.sumOf { it.macros.kcal })} kcal")
            meals.plan(day, slot).let { plan -> if (plan.isNotEmpty()) say("Planeado: " + plan.joinToString { meals.label(it) }) }
            for (food in eaten) say(food.name, food.grams?.let { "· $it" }, food.macros.line)
            say("Procurar alimento|", "|100", "g")
        }
        say("Adicionar rápido (sem procurar alimento)", "O que comeste?", "ex.: Francesinha|", "Refeição", "Pequeno-almoço", "kcal", "|", "Proteína", "g|", "Hidratos", "g|", "Gordura", "g|")
    }

    private fun plan(meals: Meals, monday: LocalDate) = buildList<String> {
        say("Semana de ${Pt.date(monday)}", "Dia", "Seg ${monday.dayOfMonth}", "Refeição", "Pequeno-almoço", "Alimento, refeição guardada ou nota", "ex.: arroz, ou jantar fora|", "Gramas", "|100")
        for (day in (0L..6L).map(monday::plusDays)) {
            val plan = Slot.entries.associateWith { meals.plan(day, it) }.filterValues { it.isNotEmpty() }
            say("${Pt.weekday(day)} ${day.dayOfMonth}", "${Pt.whole(meals.macros(plan.values.flatten()).kcal)} kcal")
            for ((slot, items) in plan) { say(slot.label); items.forEach { say(meals.label(it)) } }
            if (plan.isEmpty()) say("Nada planeado")
        }
        val shopping = meals.shopping(monday)
        say("Lista de compras da semana (${shopping.size})")
        for (item in shopping) say(if (item.done) "[x]" else "[ ]", item.name, item.amount)
        if (shopping.isEmpty()) say("Planeia alimentos ou refeições guardadas e os ingredientes aparecem aqui.")
    }

    private fun foods(meals: Meals, draft: SavedMeal?, search: String = "", group: String? = null) = buildList<String> {
        say(if (draft == null || draft.id.isEmpty()) "Nova refeição guardada" else "Editar refeição guardada", "Nome da refeição", "ex.: Papas de aveia|${draft?.name.orEmpty()}")
        draft?.items?.forEach { say(meals.label(it)) }
        say("Ingrediente", "Procurar alimento|", "Gramas", "|100")
        if (draft != null && draft.items.isNotEmpty()) say(meals.macros(draft).line)
        say("Refeições guardadas")
        for (meal in meals.saved) say(meal.name, meals.macros(meal).line)
        if (meals.saved.isEmpty()) say("Guarda as refeições que comes muitas vezes para as registar ou planear de uma vez.")
        say("Adicionar alimento", "Valores por 100 g, do rótulo.", "Nome do alimento", "|", "kcal", "|", "Proteína", "g|", "Hidratos", "g|", "Gordura", "g|")
        say("Lista de alimentos (${Foods.all.size + meals.mine.size})", "Procurar alimentos|$search", group ?: "Todas as categorias")
        val found = meals.foods(search, group)
        if (found.isEmpty()) say("Nenhum alimento encontrado. Podes juntá-lo acima.") else say("Alimento (por 100 g)", "kcal", "P", "HC", "G")
        for ((name, foods) in found.groupBy { it.group }) {
            say(name)
            for (food in foods) say(food.name, Pt.whole(food.per100.kcal), Pt.number(food.per100.protein), Pt.number(food.per100.carbs), Pt.number(food.per100.fat))
        }
    }

    private fun body(meals: Meals, day: LocalDate, days: Int) = buildList<String> {
        say(Pt.longDay(day), "Medições")
        for (what in Measure.entries) say(what.label, "|${meals.measured(day, what)?.let { Pt.number(it) }.orEmpty()}", what.unit)
        say("Mede a cintura à altura do umbigo e o pescoço logo abaixo da maçã de Adão, de manhã.", meals.bodyFacts(day), meals.bodyHint(day))
        say("Peso", mapOf(30 to "30 dias", 90 to "90 dias", 365 to "1 ano")[days])
        val stats = meals.weightStats(today)
        stats.forEach { say(it.label, it.value) }
        val chart = meals.weightChart(today, days)
        if (chart.points.size < 2) say(if (chart.points.isEmpty()) "Ainda não há pesagens neste período." else "Regista mais um dia para veres o gráfico.")
        else say(chart.about, "${Pt.number(chart.high)} kg", "${Pt.number(chart.low)} kg", Pt.shortDate(chart.points.first().day), "pesagem", "tendência", Pt.shortDate(chart.points.last().day))
        if (stats.isNotEmpty()) say("A tendência é uma média que suaviza as variações de água e sal de um dia para o outro. Pesa-te de manhã, depois da casa de banho.")
        say("Histórico")
        val history = meals.measurements()
        if (history.isEmpty()) say("Ainda não registaste medições.") else say("Data", "Peso", "Tendência", "Cintura", "Pescoço", "Anca")
        for (it in history) { say(Pt.fullDate(it.day)); addAll(it.values) }
    }

    private fun goals(meals: Meals) = buildList<String> {
        val days = meals.lastDays(today)
        val most = maxOf(meals.goals.kcal, days.maxOf { it.kcal }).takeIf { it > 0 } ?: 1.0
        say("Últimos 7 dias", BigDecimal(meals.goals.kcal / most).setScale(3, RoundingMode.HALF_UP).toPlainString())
        for (day in days) say(day.about, percent(day.kcal / most), day.label, if (day.over) "over" else null)
        say(meals.averageOf(days))
        say("Objetivos diários")
        for (it in Goal.entries) say(it.label, "|${Pt.number(meals.goal(it), 2)}", it.unit)
        val person = meals.person
        val sum = meals.calculate(today)
        say("Calcular objetivos", "Sexo", Person.SEXES.toMap()[person.sex])
        for (it in PersonNumber.entries) say(it.label, "|${meals.personNumber(it)?.let { n -> Pt.number(n, 2) }.orEmpty()}", it.unit)
        say("Atividade", Person.ACTIVITIES.toMap()[person.activity], "Objetivo", Person.GOALS.toMap()[person.goal])
        if (person.goal != "maintain") say("Ritmo", Person.RATES.toMap()[person.rate])
        sum.lines.forEach { addAll(it) }
        sum.targets?.let { say("Sugestão (${if (sum.fromLog) "pelos teus dados" else "pela fórmula"})", it.text, sum.warning) }
        say("Proteína de 1,6 a 2 g por kg de peso, gordura a 25 % das calorias e hidratos no resto. São estimativas: ajusta pelo que vês na balança ao fim de 2 a 3 semanas.")
        say("Os teus dados", "Guardados neste browser (e na tua conta, com sessão iniciada). Exporta uma cópia para teres um backup.")
    }

    @Test
    fun `every tap saves the same`() {
        for (play in web.objects("plays")) {
            val tab = play.text("tab")!!
            var doc = docs[play.int("doc")!!]
            var back = 0L
            var draft = SavedMeal("", "", emptyList())
            for ((at, step) in play.objects("steps").withIndex()) {
                val meals = Meals(doc)
                val day = today.minusDays(back)
                val week = monday.minusWeeks(back)
                val slot = Slot.entries.find { it.label == step.text("slot") || it.id == step.text("slot") }
                val name = step.text("name").orEmpty()
                val grams = step.number("grams") ?: 100.0
                val macros = TypedMacros(step.text("kcal").orEmpty(), step.text("protein").orEmpty(), step.text("carbs").orEmpty(), step.text("fat").orEmpty())
                val value = step.text("value").orEmpty()
                val outcome: Outcome? = when (val what = step.text("do")) {
                    "back" -> { back += step.int("times")!!; null }
                    "log" -> meals.eat(step.text("text")!!, grams, day, slot!!)
                    "unlog" -> meals.uneat(meals.eaten(day, slot!!).first { it.name == name }, day, slot)
                    "logPlan" -> meals.eatPlan(day, slot)
                    "quick" -> meals.eatQuickly(name, macros, day, slot ?: Slot.BREAKFAST)
                    "water" -> meals.drink(when (name) { "+500 ml" -> 500.0; "+300 ml" -> meals.glass; else -> -meals.glass }, day)
                    "weight" -> meals.weigh(value, day)
                    "plan" -> meals.plan(step.text("text")!!, grams, LocalDate.parse(step.text("day")), slot!!)
                    "unplan" -> (0L..6L).map(week::plusDays).flatMap { on -> Slot.entries.flatMap { its -> meals.plan(on, its).map { Triple(it, on, its) } } }.first { meals.label(it.first) == name }.let { (item, on, its) -> meals.unplan(item, on, its) }
                    "tick" -> meals.buy(meals.shopping(week).first { it.name == name }, step.flag("on"), week)
                    "copyWeek" -> meals.copyWeek(week)
                    "clearWeek" -> meals.clearWeek(week)
                    "nameMeal" -> { draft = draft.copy(name = name); null }
                    "ingredient" -> when (val pick = meals.find(step.text("text")!!, foods = true)) {
                        is Pick.OneFood -> { draft = draft.copy(items = draft.items + Ingredient(pick.food.id, grams)); null }
                        else -> Outcome((pick as Pick.Unknown).problem, null)
                    }
                    "notIngredient" -> { draft = draft.copy(items = draft.items.filterIndexed { i, _ -> i != step.int("i") }); null }
                    "editMeal" -> { draft = meals.saved[step.int("i")!!]; null }
                    "saveMeal" -> meals.save(draft).also { if (it.change != null) draft = SavedMeal("", "", emptyList()) }
                    "dropMeal" -> meals.delete(meals.saved.first { it.name == name })
                    "food" -> meals.addFood(name, macros)
                    "dropFood" -> meals.delete(meals.mine.first { it.name == name })
                    "measure" -> meals.measure(Measure.entries.associateWith { step.text(it.name.lowercase()) ?: meals.measured(day, it)?.let { n -> Pt.number(n) }.orEmpty() }, day)
                    "dropMeasures" -> meals.deleteMeasurements(meals.measurements().first { Pt.shortDay(it.day) == step.text("label") }.day)
                    "goal" -> Pt.parse(value)?.let { meals.aim(Goal.entries.first { goal -> goal.label == name }, it) }
                    "profile" -> when (name) {
                        "Objetivo" -> meals.setAim(value)
                        "Ritmo" -> meals.setRate(value.toDouble())
                        "Atividade" -> meals.setActivity(value.toDouble())
                        "Sexo" -> meals.setSex(value)
                        else -> meals.set(PersonNumber.entries.first { it.label == name }, Pt.parse(value), today)
                    }
                    "suggestion" -> meals.aim(meals.calculate(today).targets!!)
                    "wipe" -> meals.deleteAll()
                    else -> error("The test doesn't know $what")
                }
                outcome?.change?.let { doc = it(doc) }
                if (step.flag("undo")) doc = outcome!!.undo!!(doc)
                val where = "$tab, step $at: ${JsonObject(step - "doc")}"
                assertEquals(if (step.text("do") == "wipe") "Tudo apagado" else step.text("toast"), outcome?.said, where)   // the website can't undo that
                val expected = step.obj("doc") ?: Meals(meals.doc.complete()).doc
                assertEquals(plain(expected), plain(doc.complete()), where)
            }
            val meals = Meals(doc)
            assertWords(JsonObject(play - "steps"), when (tab) {
                "today" -> day(meals, today.minusDays(back))
                "plan" -> plan(meals, monday.minusWeeks(back)).toMutableList().also { it[2] = "Seg ${monday.minusWeeks(back).dayOfMonth}"; it[4] = "Lanche" }   // the form keeps the last choice
                "foods" -> foods(meals, draft)
                "body" -> body(meals, today.minusDays(back), 90)
                else -> goals(meals)
            })
        }
    }

    @Test
    fun `a backup has every field and can be read back`() {
        assertEquals(plain(web.obj("empty")!!), plain(noMeals()))
        assertEquals(plain(web.obj("empty")!!), plain(EMPTY.complete()))
        assertEquals(plain(web.obj("backup")!!), plain(docs[2].complete()))
        assertEquals(plain(docs[0].complete()), plain(readMealsBackup(" ${docs[0]}\n")!!))
        for (text in listOf("", "no", "[]", "{}", """{"version":1}""", """{"version":2,"log":{}}""")) assertNull(readMealsBackup(text), text)
    }

    @Test
    fun `the list under a food box starts with what was meant`() {
        val meals = Meals(docs[0])
        fun first(typed: String, foods: Boolean = false) = meals.suggest(typed, foods).take(3).map { it.text }
        assertEquals(listOf("Refeição: Arroz com frango", "Refeição: Papas de aveia", "Refeição: Banana"), first(""))
        assertEquals(emptyList<String>(), first("", foods = true))
        assertEquals(listOf("Refeição: Banana", "Banana"), first("banana").take(2))
        assertEquals(listOf("Refeição: Banana", "Banana"), first("Refeição: Ban").take(2))
        assertEquals("Leite meio-gordo", first("leite m", foods = true).first())
        assertEquals("143 kcal/100 g", meals.suggest("ovo", foods = true).first().about)
        assertEquals("481 kcal", meals.suggest("papas").first().about)
        for (typed in listOf("Refeição: Banana", "ovo estrelado")) assertEquals(true, meals.find(first(typed).first()) !is Pick.Unknown, typed)
    }

    private val known = docs.flatMap { doc -> Regex("\"(?:id|foodId|mealId)\":\"([^\"]*)\"").findAll("$doc").map { it.groupValues[1] } }.toSet() + Foods.all.map { it.id }

    /** Numbers as numbers, fields in one order, and new ids by the order they come in. */
    private fun plain(json: JsonElement, new: MutableList<String> = mutableListOf()): JsonElement = when (json) {
        is JsonObject -> JsonObject(json.keys.sorted().associateWith { key ->
            val id = json.text(key).takeIf { key in ID && it !in known }
            if (id == null) plain(json[key]!!, new) else JsonPrimitive("new ${new.indexOf(id).takeIf { it >= 0 } ?: new.size.also { new.add(id) }}")
        })
        is JsonArray -> JsonArray(json.map { plain(it, new) })
        is JsonPrimitive -> if (json.isString || json.content in WORDS) json else JsonPrimitive(json.double)
    }

    private companion object {
        val ID = setOf("id", "foodId", "mealId")
        val WORDS = setOf("true", "false", "null")
    }
}
