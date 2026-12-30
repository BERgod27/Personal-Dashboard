package com.bergod27.day

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.bergod27.day.core.DashboardState
import com.bergod27.day.core.Ingredient
import com.bergod27.day.core.MEALS
import com.bergod27.day.core.Meals
import com.bergod27.day.core.Measure
import com.bergod27.day.core.Outcome
import com.bergod27.day.core.Pt
import com.bergod27.day.core.SavedMeal
import com.bergod27.day.core.Slot
import com.bergod27.day.core.drink
import com.bergod27.day.core.eat
import com.bergod27.day.core.eatPlan
import com.bergod27.day.core.eatQuickly
import com.bergod27.day.core.edit
import com.bergod27.day.core.latest
import com.bergod27.day.core.longDay
import com.bergod27.day.core.measured
import com.bergod27.day.core.plan
import com.bergod27.day.core.progress
import com.bergod27.day.core.save
import com.bergod27.day.core.uneat
import com.bergod27.day.core.weekday
import com.bergod27.day.core.weigh
import com.bergod27.day.core.weight
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private enum class MealsTab(val label: String) { DAY("Hoje"), PLAN("Plano"), FOODS("Alimentos"), BODY("Corpo"), GOALS("Objetivos") }

/** Does what a tap is for, and says what there is to say about it. */
@Stable
class Act(private val toasts: Toasts, private val edit: Edit) {
    /** [done] runs when something changed. */
    operator fun invoke(outcome: Outcome?, done: () -> Unit = {}) {
        val change = outcome?.change
        if (change != null) {
            toasts.hide()   // the offer to undo the change before this one
            edit(MEALS, change)
            done()
        }
        outcome?.said?.let { said -> toasts.show(said, "Anular", outcome.undo?.let { undo -> { edit(MEALS, undo) } }) }
    }
}

@Composable
fun MealsPage(state: DashboardState, now: LocalDateTime, edit: Edit) {
    val today = now.toLocalDate()
    val meals = remember(state.meals) { Meals(state.meals) }
    val toasts = LocalToasts.current
    val act = remember(toasts, edit) { Act(toasts, edit) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(MealsTab.DAY) }
    // null follows today, so the page is on the right day when the app is opened tomorrow.
    var picked by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var pickedWeek by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var measured by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var period by rememberSaveable { mutableStateOf(BodyPeriod.QUARTER) }
    var draft by rememberSaveable(stateSaver = DRAFT) { mutableStateOf(NO_MEAL) }

    LazyPage(state = list) { width ->
        item { PageTitle("Refeições", "Planeia a semana e regista o que comes.") }
        item { PageTabs(MealsTab.entries, tab, { it.label }, { tab = it }, Modifier.padding(vertical = 4.dp), room = 9.dp) }
        when (tab) {
            MealsTab.DAY -> dayScreen(meals, picked ?: today, today, width, act, { day -> picked = day.takeIf { it != today } }) { day ->
                measured = day.takeIf { it != today }
                tab = MealsTab.BODY
            }
            MealsTab.PLAN -> {
                val monday = today.minusDays(today.weekday.toLong())
                planScreen(meals, pickedWeek ?: monday, monday, today, width, act) { week -> pickedWeek = week.takeIf { it != monday } }
            }
            MealsTab.FOODS -> foodsScreen(meals, draft, act, { draft = it }) { meal ->
                draft = meal
                scope.launch { list.animateScrollToItem(0) }
            }
            MealsTab.BODY -> bodyScreen(meals, measured ?: today, today, period, act, { period = it }) { day, far ->
                measured = day.takeIf { it != today }
                if (far) scope.launch { list.animateScrollToItem(0) }
            }
            MealsTab.GOALS -> goalsScreen(meals, today, act)
        }
    }
}

val NO_MEAL = SavedMeal("", "", emptyList())
private val DRAFT = listSaver<SavedMeal, Any>(
    save = { meal -> listOf(meal.id, meal.name) + meal.items.flatMap { listOf(it.food, it.grams) } },
    restore = { SavedMeal(it[0] as String, it[1] as String, it.drop(2).chunked(2) { (food, grams) -> Ingredient(food as String, grams as Double) }) },
)

// ---------------------------------------------------------------- the day

private fun LazyListScope.dayScreen(
    meals: Meals, day: LocalDate, today: LocalDate, width: PageWidth, act: Act, show: (LocalDate) -> Unit, onMeasure: (LocalDate) -> Unit,
) {
    item {
        DateLine(Pt.longDay(day), "Dia", { show(day.plusDays(it)) }) {
            if (day != today) PillButton("Hoje", { show(today) }, kind = ButtonKind.SOFT_ON_PAGE)
            if (Slot.entries.any { meals.plan(day, it).isNotEmpty() }) PillButton("Registar o plano todo", { act(meals.eatPlan(day)) }, kind = ButtonKind.PRIMARY)
        }
    }
    item { Totals(meals, day, width.wide) }
    item { key(day) { WaterAndWeight(meals, day, width.wide, act) { onMeasure(day) } } }
    val columns = width.columns(400.dp)
    rows(Slot.entries, columns) { slot, place -> key(day) { SlotCard(slot, meals, day, act, width.all / columns >= 460.dp * width.zoom, place) } }
    item { key(day) { QuickEntry(meals, day, act) } }
}

@Composable
private fun Totals(meals: Meals, day: LocalDate, wide: Boolean) = Column(Modifier.glass().padding(12.dp), Arrangement.spacedBy(8.dp)) {
    val progress = remember(meals, day) { meals.progress(day) }
    CaloriesTile(progress.first())
    if (wide) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (macro in progress.drop(1)) MacroTile(macro, Modifier.weight(1f)) }
    else for (macro in progress.drop(1)) MacroTile(macro)
    MutedText(meals.left(day), Modifier.padding(start = 12.dp, top = 4.dp, end = 12.dp))
}

@Composable
private fun WaterAndWeight(meals: Meals, day: LocalDate, wide: Boolean, act: Act, onMeasure: () -> Unit) {
    val water = @Composable { place: Modifier ->
        Column(place.tile(), Arrangement.spacedBy(8.dp)) {
            val glass = meals.glass
            WaterMeter(meals.waterProgress(day))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (ml in setOf(glass, 500.0)) PillButton("+${Pt.whole(ml)} ml", { act(meals.drink(ml, day)) })
                if (meals.water(day) > 0) IconButton(Icon.MINUS, "Tirar ${Pt.whole(glass)} ml", { act(meals.drink(-glass, day)) }, color = Tokens.text2)
            }
        }
    }
    val weight = @Composable { place: Modifier -> WeightTile(meals, day, act, onMeasure, place.tile()) }
    val card = Modifier.fillMaxWidth().glass().padding(12.dp)
    if (wide) Row(card.height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) { water(Modifier.weight(1f).fillMaxHeight()); weight(Modifier.weight(1f).fillMaxHeight()) }
    else Column(card, Arrangement.spacedBy(8.dp)) { water(Modifier); weight(Modifier) }
}

@Composable
private fun WeightTile(meals: Meals, day: LocalDate, act: Act, onMeasure: () -> Unit, modifier: Modifier) = Column(modifier, Arrangement.spacedBy(8.dp)) {
    val weighed = meals.measured(day, Measure.WEIGHT)
    val trend = remember(meals, day) { meals.weight(day) }
    FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text(Measure.WEIGHT.label, Modifier.alignByBaseline(), color = Tokens.text2, style = Type.s13)
        Text(trend?.let { "tendência ${it.text}" } ?: "sem registos", Modifier.alignByBaseline(), color = Tokens.text3, style = Type.s13.tabular())
    }
    key(weighed) {
        val focus = LocalFocusManager.current
        val field = rememberTextFieldState(weighed?.let { Pt.number(it) }.orEmpty())
        val save = { act(meals.weigh(field.text.toString(), day)) { focus.clearFocus() } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            NumberBox(field, "Peso (kg)", Modifier.width(NUMBER_WIDTH - 6.dp), meals.latest(Measure.WEIGHT, day)?.let { Pt.number(it) } ?: "kg", onAction = { save() })
            MutedText(Measure.WEIGHT.unit)
            PillButton(if (weighed == null) "Guardar" else "Atualizar", save)
            PillButton("Medidas", onMeasure, kind = ButtonKind.SOFT)
        }
    }
}

/** What was eaten at one of the day's meals, and the way to add to it. [oneLine]: there is room for all of its fields side by side. */
@Composable
private fun SlotCard(slot: Slot, meals: Meals, day: LocalDate, act: Act, oneLine: Boolean, modifier: Modifier) {
    val eaten = remember(meals, day) { meals.eaten(day, slot) }
    val planned = meals.plan(day, slot)
    MealCard(slot.label, modifier, { MetaText("${Pt.whole(eaten.sumOf { it.macros.kcal })} kcal") }) {
        if (planned.isNotEmpty()) Row(
            Modifier.fillMaxWidth().background(Tokens.well, Tokens.radiusSm).padding(start = 12.dp, top = 6.dp, end = 6.dp, bottom = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            MutedText("Planeado: ${planned.joinToString { meals.label(it) }}", Modifier.weight(1f))
            PillButton("Registar", { act(meals.eatPlan(day, slot)) }, small = true)
        }
        if (eaten.isNotEmpty()) Lines(eaten, { it.id }) { food ->
            ItemLine(withGrams(food.name, food.grams), food.macros.line) { RemoveButton("Remover ${food.name}") { act(meals.uneat(food, day, slot)) } }
        }

        val line = rememberFoodLine()
        val grams = remember { FocusRequester() }
        val focus = LocalFocusManager.current
        val add = {
            act(meals.eat(line.typed, line.amount, day, slot)) {
                line.clear()
                focus.clearFocus()
            }
        }
        val food = @Composable { place: Modifier -> FoodBox(line, meals, "Alimento ou refeição guardada, ${slot.label}", "Procurar alimento", grams, place) }
        val rest = @Composable {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                NumberBox(line.grams, "Gramas, ${slot.label}", Modifier.width(NUMBER_WIDTH).focusRequester(grams), onAction = { add() })
                MutedText("g")
                PillButton("Adicionar", add, label = "Adicionar a ${slot.label}")
            }
        }
        if (oneLine) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { food(Modifier.weight(1f)); rest() }
        else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { food(Modifier); rest() }
    }
}

private fun withGrams(name: String, grams: String?) = buildAnnotatedString {
    append(name)
    if (grams != null) withStyle(Type.s13.toSpanStyle().copy(color = Tokens.text3)) { append(" · $grams") }
}

/** For what is in no list of foods, such as a meal out. */
@Composable
private fun QuickEntry(meals: Meals, day: LocalDate, act: Act) {
    var open by rememberSaveable { mutableStateOf(false) }
    val toasts = LocalToasts.current
    FoldCard("Adicionar rápido (sem procurar alimento)", open, { open = !open }) {
        val name = rememberTextFieldState()
        val numbers = rememberMacroFields()
        var slot by rememberSaveable { mutableStateOf(Slot.BREAKFAST) }
        val add = {
            act(meals.eatQuickly(name.text.toString(), numbers.typed, day, slot)) {
                name.clearText()
                numbers.clear()
                open = false
                toasts.show("Registado em ${slot.label}")   // which can be far up the page
            }
        }
        TextInput(name, "O que comeste?", placeholder = "ex.: Francesinha", keyboard = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Next))
        Choice("Refeição", Slot.entries, slot, { it.label }) { slot = it }
        MacroInputs(numbers, add)
        PillButton("Adicionar", add, Modifier.fillMaxWidth(), ButtonKind.PRIMARY)
    }
}
