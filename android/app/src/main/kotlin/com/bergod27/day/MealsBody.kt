package com.bergod27.day

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bergod27.day.core.Meals
import com.bergod27.day.core.Measure
import com.bergod27.day.core.Pt
import com.bergod27.day.core.bodyFacts
import com.bergod27.day.core.bodyHint
import com.bergod27.day.core.deleteMeasurements
import com.bergod27.day.core.fullDate
import com.bergod27.day.core.longDay
import com.bergod27.day.core.measure
import com.bergod27.day.core.measured
import com.bergod27.day.core.measurements
import com.bergod27.day.core.save
import com.bergod27.day.core.shortDay
import com.bergod27.day.core.weightChart
import com.bergod27.day.core.weightStats
import java.time.LocalDate
import kotlinx.coroutines.flow.first

enum class BodyPeriod(val label: String, val days: Int) { MONTH("30 dias", 30), QUARTER("90 dias", 90), YEAR("1 ano", 365) }

/** [show] a day; its second value says whether that was asked for far from the form at the top. */
fun LazyListScope.bodyScreen(meals: Meals, day: LocalDate, today: LocalDate, period: BodyPeriod, act: Act, onPeriod: (BodyPeriod) -> Unit, show: (LocalDate, Boolean) -> Unit) {
    item {
        DateLine(Pt.longDay(day), "Dia", { show(day.plusDays(it), false) }) {
            if (day != today) PillButton("Hoje", { show(today, false) }, kind = ButtonKind.SOFT_ON_PAGE)
        }
    }
    item { MeasureForm(meals, day, act) }
    item { WeightCard(meals, today, period, onPeriod) }
    item { MeasureHistory(meals, act) { show(it, true) } }
}

@Composable
private fun MeasureForm(meals: Meals, day: LocalDate, act: Act) = MealCard("Medições") {
    val saved = Measure.entries.map { what -> meals.measured(day, what)?.let { Pt.number(it) }.orEmpty() }
    val focus = LocalFocusManager.current
    key(day, saved) {
        val fields = Measure.entries.zip(saved.map { rememberTextFieldState(it) })
        val save = { act(meals.measure(fields.associate { (what, field) -> what to field.text.toString() }, day)) { focus.clearFocus() } }
        Grid(fields, 128.dp) { (what, field), place ->
            val last = what == Measure.entries.last()
            Labelled(what.label, place) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    NumberBox(
                        field, "${what.label} (${what.unit})", Modifier.width(NUMBER_WIDTH), action = if (last) ImeAction.Done else ImeAction.Next,
                        onAction = if (last) KeyboardActionHandler { save() } else null,
                    )
                    MutedText(what.unit)
                }
            }
        }
        PillButton("Guardar medições", save, kind = ButtonKind.PRIMARY)
    }
    MutedText("Mede a cintura à altura do umbigo e o pescoço logo abaixo da maçã de Adão, de manhã.")
    val facts = remember(meals, day) { meals.bodyFacts(day) }
    if (facts.isNotEmpty()) Text(facts, style = Type.s13.tabular())
    meals.bodyHint(day)?.let { MutedText(it) }
}

@Composable
private fun WeightCard(meals: Meals, today: LocalDate, period: BodyPeriod, onPeriod: (BodyPeriod) -> Unit) = MealCard("Peso", end = {
    Box(Modifier.width(112.dp * fontZoom)) { Choice("Período", BodyPeriod.entries, period, { it.label }, showLabel = false, onChoose = onPeriod) }
}) {
    val stats = remember(meals, today) { meals.weightStats(today) }
    val chart = remember(meals, today, period) { meals.weightChart(today, period.days) }
    if (stats.isNotEmpty()) Grid(stats, 110.dp, gap = 8.dp) { stat, place ->
        Column(place.tile().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(2.dp)) {
            Text(stat.label, color = Tokens.text3, style = Type.s12.medium())
            Text(stat.value.replace("/", "\u2060/\u2060"), style = Type.h18.tabular())   // "kg/sem" stays whole
        }
    }
    when (chart.points.size) {
        0 -> MutedText("Ainda não há pesagens neste período.")
        1 -> MutedText("Regista mais um dia para veres o gráfico.")
        else -> WeightGraph(chart)
    }
    if (stats.isNotEmpty()) MutedText("A tendência é uma média que suaviza as variações de água e sal de um dia para o outro. Pesa-te de manhã, depois da casa de banho.")
}

private val COLUMNS = listOf("Data" to 84.dp, "Peso" to 48.dp, "Tendência" to 72.dp, "Cintura" to 60.dp, "Pescoço" to 64.dp, "Anca" to 48.dp)

/** Every day with measurements. The table scrolls sideways too; a date opens that day in the form. */
@Composable
private fun MeasureHistory(meals: Meals, act: Act, onOpen: (LocalDate) -> Unit) = Column(Modifier.fillMaxWidth().glass().clip(Tokens.radius)) {
    val history = remember(meals) { meals.measurements() }
    Text("Histórico", Modifier.padding(16.dp).semantics { heading() }, style = Type.h16)
    if (history.isEmpty()) return@Column MutedText("Ainda não registaste medições.", Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
    val zoom = fontZoom
    val total = COLUMNS.fold(16.dp) { sum, (_, width) -> sum + width * zoom } + 84.dp
    BoxWithConstraints {
        val spare = (maxWidth - total).coerceAtLeast(0.dp) / COLUMNS.size   // on a turned phone
        Column(Modifier.horizontalScroll(rememberScrollState()).width(maxOf(total, maxWidth))) {
            val cells = @Composable { cell: @Composable (Int, Modifier) -> Unit -> COLUMNS.forEachIndexed { i, (_, width) -> cell(i, Modifier.width(width * zoom + spare)) } }
            Row(Modifier.fillMaxWidth().background(Tokens.page).padding(start = 16.dp, top = 8.dp, bottom = 8.dp)) {
                cells { i, place -> Text(COLUMNS[i].first, place, color = Tokens.text3, style = Type.s12.medium(), textAlign = if (i == 0) TextAlign.Start else TextAlign.End, maxLines = 1, softWrap = false) }
            }
            LazyColumn(Modifier.heightIn(max = TABLE_HEIGHT)) {
                items(history, { "${it.day}" }) { (day, values) ->
                    HorizontalDivider(color = Tokens.border)
                    Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        cells { i, place ->
                            if (i == 0) Box(place.clickable(onClickLabel = "abrir", role = Role.Button) { onOpen(day) }.heightIn(min = 52.dp), Alignment.CenterStart) { Text(Pt.fullDate(day), style = Type.s13.tabular()) }
                            else Text(values[i - 1], place, style = Type.s13.tabular(), textAlign = TextAlign.End)
                        }
                        Box(Modifier.width(84.dp), Alignment.Center) { DeleteButton("Apagar medições de ${Pt.shortDay(day)}") { act(meals.deleteMeasurements(day)) } }
                    }
                }
            }
        }
    }
}
