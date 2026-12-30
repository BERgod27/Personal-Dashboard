package com.bergod27.day

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.bergod27.day.core.Meals
import com.bergod27.day.core.Pt
import com.bergod27.day.core.Slot
import com.bergod27.day.core.buy
import com.bergod27.day.core.clearWeek
import com.bergod27.day.core.copyWeek
import com.bergod27.day.core.plan
import com.bergod27.day.core.unplan
import com.bergod27.day.core.weekday
import com.bergod27.day.core.weight
import java.time.LocalDate

fun LazyListScope.planScreen(meals: Meals, week: LocalDate, thisWeek: LocalDate, today: LocalDate, width: PageWidth, act: Act, show: (LocalDate) -> Unit) {
    val days = (0L..6L).map(week::plusDays)
    item {
        DateLine("Semana de ${Pt.date(week)}", "Semana", { show(week.plusWeeks(it)) }) {
            if (week != thisWeek) PillButton("Esta semana", { show(thisWeek) }, kind = ButtonKind.SOFT_ON_PAGE)
            PillButton("Copiar semana passada", { act(meals.copyWeek(week)) }, kind = ButtonKind.SOFT_ON_PAGE)
            PillButton("Limpar semana", { act(meals.clearWeek(week)) }, kind = ButtonKind.SOFT_ON_PAGE)
        }
    }
    item { PlanForm(meals, days, act) }
    rows(days, width.columns(180.dp)) { day, place -> DayCard(meals, day, day == today, act, place) }
    item { Shopping(meals, week, act) }
}

private fun name(day: LocalDate) = "${Pt.weekday(day)} ${day.dayOfMonth}"

@Composable
private fun PlanForm(meals: Meals, days: List<LocalDate>, act: Act) = MealCard(null) {
    var at by rememberSaveable { mutableIntStateOf(0) }
    var slot by rememberSaveable { mutableStateOf(Slot.BREAKFAST) }
    val line = rememberFoodLine()
    val focus = LocalFocusManager.current
    val day = @Composable { Choice("Dia", days, days[at], ::name) { at = days.indexOf(it) } }
    val meal = @Composable { Choice("Refeição", Slot.entries, slot, { it.label }) { slot = it } }
    if (largeText) { day(); meal() }
    else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Box(Modifier.weight(0.6f)) { day() }; Box(Modifier.weight(1f)) { meal() } }
    FoodForm(line, meals, "Alimento, refeição guardada ou nota", "ex.: arroz, ou jantar fora", "Adicionar ao plano", ButtonKind.PRIMARY) {
        act(meals.plan(line.typed, line.amount, days[at], slot)) {
            line.clear()
            focus.clearFocus()
        }
    }
}

@Composable
private fun DayCard(meals: Meals, day: LocalDate, isToday: Boolean, act: Act, modifier: Modifier) = Column(modifier.glass().padding(16.dp), Arrangement.spacedBy(8.dp)) {
    val plan = remember(meals, day) { Slot.entries.map { it to meals.plan(day, it) }.filter { it.second.isNotEmpty() } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(name(day), Modifier.weight(1f).semantics { heading() }, color = if (isToday) Tokens.accent else Tokens.text1, style = Type.h16)
        Text("${Pt.whole(meals.macros(plan.flatMap { it.second }).kcal)} kcal", color = Tokens.text3, style = Type.s13.tabular())
    }
    for ((slot, items) in plan) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(slot.label, color = Tokens.text3, style = Type.s12.medium())
        Lines(items, { it.id }, room = 6.dp) { item ->
            val label = meals.label(item)
            ItemLine(AnnotatedString(label), null, if (item.isNote) Tokens.text3 else Tokens.text1) { RemoveButton("Remover $label") { act(meals.unplan(item, day, slot)) } }
        }
    }
    if (plan.isEmpty()) MutedText("Nada planeado")
}

/** What the week's plan needs, to tick off in the shop. */
@Composable
private fun Shopping(meals: Meals, week: LocalDate, act: Act) {
    val list = remember(meals, week) { meals.shopping(week) }
    var chosen by rememberSaveable { mutableStateOf<Boolean?>(null) }   // until then it is open when there is something in it
    val open = chosen ?: list.isNotEmpty()
    FoldCard("Lista de compras da semana (${list.size})", open, { chosen = !open }) {
        if (list.isEmpty()) MutedText("Planeia alimentos ou refeições guardadas e os ingredientes aparecem aqui.")
        else Column {
            list.forEachIndexed { i, item ->
                if (i > 0) HorizontalDivider(color = Tokens.border)
                Row(
                    Modifier.fillMaxWidth().toggleable(item.done, role = Role.Checkbox) { act(meals.buy(item, it, week)) }.heightIn(min = TOUCH).padding(vertical = 6.dp),
                    Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
                ) {
                    Checkbox(item.done)
                    val style = Type.s14.copy(textDecoration = if (item.done) TextDecoration.LineThrough else null)
                    Text(item.name, Modifier.weight(1f), color = if (item.done) Tokens.text3 else Tokens.text1, style = style)
                    Text(item.amount, color = Tokens.text3, style = Type.s13.tabular())
                }
            }
        }
    }
}
