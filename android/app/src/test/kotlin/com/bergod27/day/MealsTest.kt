package com.bergod27.day

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.bergod27.day.core.Dashboard
import com.bergod27.day.core.MEALS
import com.bergod27.day.core.Meals
import com.bergod27.day.core.Measure
import com.bergod27.day.core.PersonNumber
import com.bergod27.day.core.Pt
import com.bergod27.day.core.Slot
import com.bergod27.day.core.backup
import com.bergod27.day.core.latest
import com.bergod27.day.core.measured
import com.bergod27.day.core.measurements
import com.bergod27.day.core.personNumber
import com.bergod27.day.core.saved
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

class MealsTest : AppTest("2026-12-28T11:42") {
    private val today = now.toLocalDate()
    private fun Dashboard.meals() = Meals(state.value.meals)
    private fun Dashboard.eaten(slot: Slot) = meals().eaten(today, slot).map { "${it.name} ${it.grams}" }

    private fun openMeals(phone: Dashboard, tab: String? = null) {
        button("Refeições").performClick()
        waitFor("Planeia a semana e regista o que comes.")
        if (tab != null) button(tab).performClick()
        phone.until { loaded }
    }

    @Test
    fun `log what was eaten, drunk and weighed`() {
        val phone = signedIn(::nineDays)
        openMeals(phone)
        waitFor("Faltam 1297 kcal hoje")
        pictures("meals-day", 4)

        scrollTo("Adicionar rápido")
        val box = field("Alimento ou refeição guardada, Jantar")
        box.performTextInput("salm")
        waitFor("kcal/100 g")
        picture("meals-suggestions")
        screen.onNode(hasText("Salmão, cozinhado") and hasClickAction()).performClick()
        field("Gramas, Jantar").performTextReplacement("150")
        field("Gramas, Jantar").performImeAction()
        waitFor("· 150 g")
        assertEquals(listOf("Salmão, cozinhado 150 g"), phone.eaten(Slot.DINNER))
        box.performTextInput("frango")
        tap("Adicionar a Jantar")
        waitFor("Há 12 alimentos com \"frango\". Escolhe um da lista.")

        tap("Remover Salmão, cozinhado")
        waitFor("Salmão, cozinhado removido")
        button("Anular").performClick()
        waitFor("· 150 g")

        tap(button("Adicionar rápido (sem procurar alimento)"))
        scrollTo("O que comeste?")
        field("O que comeste?").performTextInput("Francesinha")
        tap(screen.onAllNodes(hasText("Adicionar") and hasClickAction())[0])
        waitFor("Indica um nome e as calorias")
        field("kcal").performTextInput("1100")
        named("Refeição: Pequeno-almoço").performClick()
        screen.onAllNodes(hasText("Lanche") and hasClickAction())[0].performClick()
        tap(screen.onAllNodes(hasText("Adicionar") and hasClickAction())[0])
        waitFor("Registado em Lanche")
        assertEquals(listOf("Francesinha null"), phone.eaten(Slot.SNACK))

        scrollTo("tendência")
        tap(button("+500 ml"))
        tap("Tirar 250 ml")
        waitFor("1500 / 2000 ml")
        field("Peso (kg)").performTextReplacement("7,4")
        field("Peso (kg)").performImeAction()
        waitFor("Indica o peso em kg, por exemplo 72,5")
        field("Peso (kg)").performTextReplacement("73,4")
        tap(button("Atualizar"))
        phone.until { Meals(meals).latest(Measure.WEIGHT, today) == 73.4 }
        tap(button("Medidas"))
        waitFor("Medições")
    }

    @Test
    fun `the keyboard leaves the whole field free`() {
        openMeals(signedIn())
        swipeUp(400)
        val box = field("Alimento ou refeição guardada, Pequeno-almoço")
        box.performClick()
        val before = box.getBoundsInRoot()
        assertTrue("$before", before.bottom > 480.dp)
        keyboard(300)   // of the screen's 780
        val after = box.getBoundsInRoot()
        assertTrue("$after", after.bottom < 472.dp && after.bottom - after.top == before.bottom - before.top)

        swipeUp(-490)   // away from the field, and the page stays there when the keyboard goes
        val top = screen.onNode(hasText("Planeia a semana", substring = true))
        val place = top.getBoundsInRoot()
        keyboard(0)
        assertEquals(place, top.getBoundsInRoot())
    }

    @Test
    fun `plan the week and go shopping`() {
        val phone = signedIn(::nineDays)
        fun shopping() = phone.meals().shopping(today).map { "${it.name} ${it.amount} ${it.done}" }
        fun planned() = (0L..6L).sumOf { day -> Slot.entries.sumOf { phone.meals().plan(today.plusDays(day), it).size } }
        openMeals(phone, "Plano")
        pictures("meals-plan", 3)
        swipeUp(-3000)
        tap("Dia: Seg 28")
        button("Qui 31").performClick()
        tap("Refeição: Pequeno-almoço")
        button("Almoço").performClick()
        field("Alimento, refeição guardada ou nota").performTextInput("arroz branco, coz")
        waitFor("130 kcal/100 g")
        screen.onNode(hasText("Arroz branco, cozido") and hasClickAction()).performClick()
        field("Gramas").performTextReplacement("180")
        button("Adicionar ao plano").performClick()
        phone.until { Meals(meals).shopping(today).isNotEmpty() }
        assertEquals(listOf("Arroz branco, cozido 180 g false"), shopping())
        scrollTo("Lista de compras da semana (1)")
        tap(screen.onNode(isToggleable()))
        assertEquals(listOf("Arroz branco, cozido 180 g true"), shopping())

        scrollTo("Semana de")
        tap(button("Limpar semana"))
        waitFor("Semana limpa")
        assertEquals(0, planned())
        button("Anular").performClick()
        phone.until { Meals(meals).shopping(today).isNotEmpty() }
        assertEquals(5, planned())
        named("Semana seguinte").performClick()
        waitFor("Semana de 4 de janeiro")
        button("Copiar semana passada").performClick()
        waitFor("Plano da semana passada copiado")
        assertEquals(1, phone.meals().shopping(today.plusWeeks(1)).size)
    }

    @Test
    fun `save a meal and a food of one's own`() {
        val phone = signedIn()
        openMeals(phone, "Alimentos")
        val ingredient = field("Ingrediente")
        for ((food, grams) in listOf("Flocos de aveia" to "60", "Banana" to "120")) {
            ingredient.performTextInput(food)
            screen.onAllNodes(hasText(food) and hasClickAction() and !hasSetTextAction())[0].performClick()
            field("Gramas").performTextReplacement(grams)
            tap(button("Adicionar ingrediente"))
        }
        tap(button("Guardar refeição"))
        waitFor("Dá um nome à refeição")
        field("Nome da refeição").performTextInput("Papas de aveia")
        picture("meals-builder")
        tap(button("Guardar refeição"))
        phone.until { Meals(meals).saved.isNotEmpty() }
        assertEquals("Papas de aveia: 334 kcal", phone.meals().run { "${saved.single().name}: ${Pt.whole(macros(saved.single()).kcal)} kcal" })
        scrollTo("Refeições guardadas")
        tap("Editar Papas de aveia")
        waitFor("Editar refeição guardada")
        tap("Remover Banana · 120 g")
        tap(button("Guardar refeição"))
        waitFor("Nova refeição guardada")
        assertEquals("227 kcal", phone.meals().run { "${Pt.whole(macros(saved.single()).kcal)} kcal" })

        scrollTo("Valores por 100 g")
        field("Nome do alimento").performTextInput("Barra da avó")
        field("kcal").performTextInput("410,5")
        field("Proteína").performTextInput("12")
        tap(screen.onNode(hasText("Adicionar alimento") and hasClickAction()))
        phone.until { Meals(meals).mine.isNotEmpty() }
        scrollTo("Lista de alimentos (389)")
        tap(field("Procurar alimentos"))
        field("Procurar alimentos").performTextInput("avó")
        waitFor("411")
        pictures("meals-foods", 1)
        tap("Apagar Barra da avó")
        button("Apagar?").performClick()
        waitFor("Nenhum alimento encontrado")
        assertEquals(emptyList<Any>(), phone.meals().mine)

        scrollTo("Planeia a semana")
        button("Hoje").performClick()
        scrollTo("Lanche")
        field("Alimento ou refeição guardada, Lanche").performTextInput("papas")
        button("Refeição: Papas de aveia").performClick()
        tap("Adicionar a Lanche")
        phone.until { Meals(meals).eaten(today, Slot.SNACK).isNotEmpty() }
        assertEquals(listOf("Flocos de aveia 60 g"), phone.eaten(Slot.SNACK))
    }

    @Test
    fun `measure the body and look back`() {
        val phone = signedIn(::nineDays)
        openMeals(phone, "Corpo")
        pictures("meals-body", 3)
        swipeUp(-3000)
        field("Pescoço (cm)").performTextInput("38")
        tap(button("Guardar medições"))
        waitFor("Medições de segunda, 28/12 guardadas")
        assertEquals("74.2 82.0 38.0 null", Measure.entries.joinToString(" ") { "${phone.meals().measured(today, it)}" })
        tap("Período: 90 dias")
        button("30 dias").performClick()
        waitFor("30/11")
        scrollTo("Histórico")
        tap("Apagar medições de segunda, 28/12")
        tap(button("Apagar?"))
        waitFor("28/12/2026", gone = true)
        tap(button("26/12/2026"))
        waitFor("sábado, 26 de dezembro")
        field("Peso (kg)").assertTextContains("73,9")
    }

    @Test
    fun `work out goals, and bring a backup back`() {
        val phone = signedIn(::nineDays)
        val before = phone.meals().backup()
        openMeals(phone, "Objetivos")
        pictures("meals-goals", 4)
        swipeUp(-3000)
        tap(field("Calorias"))
        field("Calorias").performTextReplacement("2500")
        field("Calorias").performImeAction()
        phone.until { Meals(meals).goals.kcal == 2500.0 }

        scrollTo("Calcular objetivos")
        tap("Sexo: Escolher")
        button("Masculino").performClick()
        tap(field("Ano de nascimento"))
        field("Ano de nascimento").performTextInput("1850")
        field("Ano de nascimento").performImeAction()
        field("Ano de nascimento").performTextReplacement("2003")
        tap(field("Altura"))
        field("Altura").performTextInput("180")
        field("Altura").performImeAction()
        scrollTo("Usar estes objetivos")
        picture("meals-calculator")
        tap(button("Usar estes objetivos"))
        waitFor("Objetivos atualizados")
        waitFor("Já estás a usar esta sugestão")

        scrollTo("Exportar como texto")
        tap(button("Apagar tudo"))
        button("Toca outra vez para apagar tudo").performClick()
        waitFor("Tudo apagado")
        assertEquals(emptyList<Any>(), phone.meals().measurements())
        button("Anular").performClick()
        phone.until { Meals(meals).measurements().isNotEmpty() }
        assertEquals(180.0, phone.meals().personNumber(PersonNumber.HEIGHT))
        tap(field("Texto da cópia de segurança"))
        field("Texto da cópia de segurança").performTextInput(before)
        tap(button("Restaurar a partir do texto"))
        waitFor("Cópia de segurança restaurada")
        assertEquals(before, phone.meals().backup())
    }

    @Test
    @Config(qualifiers = "+land")
    fun `turned, every page of it`() {
        openMeals(signedIn(::nineDays))
        for ((tab, name, screens) in listOf(Triple("Hoje", "day", 4), Triple("Plano", "plan", 4), Triple("Alimentos", "foods", 4), Triple("Corpo", "body", 4), Triple("Objetivos", "goals", 4))) {
            scrollTo("Planeia a semana")
            button(tab).performClick()
            pictures("meals-wide-$name", screens)
            swipeUp(-3000)
        }
    }

    /** Nine days of meals, forty of weights and a plan for the first half of the week. */
    private fun nineDays(phone: Dashboard) {
        fun food(id: String, name: String, grams: Int, kcal: Int, protein: Double, carbs: Double, fat: Double) =
            """{"id":"$id","name":"$name","grams":$grams,"kcal":$kcal,"protein":$protein,"carbs":$carbs,"fat":$fat}"""
        val log = (0..8).joinToString { i ->
            """"${today.minusDays(i.toLong())}":{"breakfast":[${food("a$i", "Flocos de aveia", 60, 228, 8.0, 40.0, 4.0)},${food("b$i", "Leite meio-gordo", 250, 118, 8.5, 12.0, 4.0)}],
                "lunch":[${food("c$i", "Peito de frango grelhado", 180, 297, 55.0, 0.0, 6.5)},${food("d$i", "Arroz branco cozido", 200, 260, 5.0, 57.0, 0.6)}]
                ${if (i > 0) ""","dinner":[${food("e$i", "Salmão", 200 - i * 20, 416 - i * 30, 40.0, 0.0, 26.0)},${food("f$i", "Batata cozida", 300, 258, 6.0, 60.0, 0.3)}]""" else ""}}"""
        }
        val body = (0..38 step 2).joinToString { i -> """"${today.minusDays(i.toLong())}":{"weight":${((74.2 + i * .04 + sin(-i.toDouble()) * .4) * 10).roundToInt() / 10.0},"waist":82}""" }
        val plan = (0..3).joinToString { """"${today.plusDays(it.toLong())}":{"lunch":[{"id":"n$it","kind":"note","text":"Jantar fora com o grupo"}]}""" }
        phone.edit(MEALS) { parse("""{"version":1,"log":{$log},"body":{$body},"plan":{$plan},"water":{"$today":1250}}""") }
    }
}
