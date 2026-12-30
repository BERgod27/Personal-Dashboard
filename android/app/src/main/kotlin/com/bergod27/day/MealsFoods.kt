package com.bergod27.day

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bergod27.day.core.Foods
import com.bergod27.day.core.Ingredient
import com.bergod27.day.core.Meals
import com.bergod27.day.core.Pick
import com.bergod27.day.core.Pt
import com.bergod27.day.core.SavedMeal
import com.bergod27.day.core.addFood
import com.bergod27.day.core.delete
import com.bergod27.day.core.find
import com.bergod27.day.core.foods
import com.bergod27.day.core.save
import com.bergod27.day.core.saved
import com.bergod27.day.core.weight

/** [onDraft]: the saved meal that is being put together changed. [onEdit]: another one should be. */
fun LazyListScope.foodsScreen(meals: Meals, draft: SavedMeal, act: Act, onDraft: (SavedMeal) -> Unit, onEdit: (SavedMeal) -> Unit) {
    item { MealBuilder(meals, draft, act, onDraft) }
    item { SavedMeals(meals, act, onEdit) }
    item { NewFood(meals, act) }
    item { FoodList(meals, act) }
}

@Composable
private fun MealBuilder(meals: Meals, draft: SavedMeal, act: Act, onDraft: (SavedMeal) -> Unit) = MealCard(if (draft.id.isEmpty()) "Nova refeição guardada" else "Editar refeição guardada") {
    val line = rememberFoodLine()
    val focus = LocalFocusManager.current
    val toasts = LocalToasts.current
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    Labelled("Nome da refeição") {
        ValueInput(
            draft.name, { onDraft(draft.copy(name = it)) }, "Nome da refeição", Modifier.fieldBox(focused).heightIn(min = TOUCH).padding(10.dp), placeholder = "ex.: Papas de aveia",
            keyboard = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Next), touches = touches,
        )
    }
    if (draft.items.isNotEmpty()) Lines(draft.items.withIndex().toList(), { it.index }, room = 6.dp) { (i, item) ->
        ItemLine(AnnotatedString(meals.label(item)), null) { RemoveButton("Remover ${meals.label(item)}") { onDraft(draft.copy(items = draft.items.filterIndexed { at, _ -> at != i })) } }
    }
    FoodForm(line, meals, "Ingrediente", "Procurar alimento", "Adicionar ingrediente", ButtonKind.PLAIN, foodsOnly = true) {
        when (val pick = meals.find(line.typed, foods = true)) {
            is Pick.OneFood -> {
                onDraft(draft.copy(items = draft.items + Ingredient(pick.food.id, line.amount)))
                line.clear()
                focus.clearFocus()
            }
            is Pick.Unknown -> toasts.show(pick.problem)
            else -> {}
        }
    }
    Ends({ if (draft.items.isNotEmpty()) Text(unbroken(meals.macros(draft).line), color = Tokens.text3, style = Type.s12.tabular()) }, {
        Row {
            if (draft.id.isNotEmpty()) PillButton("Cancelar", { onDraft(NO_MEAL) }, kind = ButtonKind.SOFT)
            PillButton("Guardar refeição", {
                act(meals.save(draft)) {
                    onDraft(NO_MEAL)
                    focus.clearFocus()
                }
            }, kind = ButtonKind.PRIMARY)
        }
    }, centered = true)
}

@Composable
private fun SavedMeals(meals: Meals, act: Act, onEdit: (SavedMeal) -> Unit) = MealCard("Refeições guardadas") {
    if (meals.saved.isEmpty()) MutedText("Guarda as refeições que comes muitas vezes para as registar ou planear de uma vez.")
    else Lines(meals.saved, { it.id }) { meal ->
        ItemLine(AnnotatedString(meal.name), meals.macros(meal).line) {
            PillButton("Editar", { onEdit(meal) }, kind = ButtonKind.SOFT, small = true, label = "Editar ${meal.name}")
            DeleteButton("Apagar ${meal.name}") { act(meals.delete(meal)) }
        }
    }
}

@Composable
private fun NewFood(meals: Meals, act: Act) = MealCard("Adicionar alimento") {
    val name = rememberTextFieldState()
    val numbers = rememberMacroFields()
    val focus = LocalFocusManager.current
    val add = {
        act(meals.addFood(name.text.toString(), numbers.typed)) {
            name.clearText()
            numbers.clear()
            focus.clearFocus()
        }
    }
    MutedText("Valores por 100 g, do rótulo.")
    TextInput(name, "Nome do alimento", keyboard = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Next))
    MacroInputs(numbers, add)
    PillButton("Adicionar alimento", add, Modifier.fillMaxWidth(), ButtonKind.PRIMARY)
}

/** Every food with its numbers. The list scrolls in its card, under its headings. */
@Composable
private fun FoodList(meals: Meals, act: Act) = Column(Modifier.fillMaxWidth().glass().clip(Tokens.radius)) {
    val search = rememberTextFieldState()
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    val typed = search.text.toString()
    val found = remember(meals, typed, group) { meals.foods(typed, group) }
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Text("Lista de alimentos (${Foods.all.size + meals.mine.size})", Modifier.semantics { heading() }, style = Type.h16)
        TextInput(search, "Procurar alimentos", showLabel = false, placeholder = "Procurar alimentos", keyboard = KeyboardOptions(imeAction = ImeAction.Search))
        Choice("Categoria", listOf(null) + Foods.groups, group, { it ?: "Todas as categorias" }, showLabel = false) { group = it }
        if (found.isEmpty()) MutedText("Nenhum alimento encontrado. Podes juntá-lo acima.")
    }
    if (found.isNotEmpty()) FontScaleAtMost(1.3f) {
        val mine = found.any { it.mine }
        FoodRow("Alimento (por 100\u00A0g)", listOf("kcal", "P", "HC", "G"), mine, Modifier.background(Tokens.page), head = true)
        val state = rememberLazyListState()
        LaunchedEffect(typed, group) { state.scrollToItem(0) }
        LazyColumn(Modifier.heightIn(max = TABLE_HEIGHT), state) {
            for ((name, foods) in found.groupBy { it.group }) {
                item(name) { Text(name, Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 6.dp).semantics { heading() }, color = Tokens.text2, style = Type.s12.medium()) }
                items(foods, { it.id }) { food ->
                    HorizontalDivider(color = Tokens.border)
                    val numbers = food.per100.run { listOf(Pt.whole(kcal), Pt.number(protein), Pt.number(carbs), Pt.number(fat)) }
                    FoodRow(food.name, numbers, mine) { if (food.mine) DeleteButton("Apagar ${food.name}") { act(meals.delete(food)) } }
                }
            }
        }
    }
}

/** A table in a card shows this much at a time, or less when the phone is turned. */
val TABLE_HEIGHT: Dp @Composable get() = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height * 0.6f).toDp() }.coerceAtMost(480.dp)

/** [room]: for a button at the end of some rows. */
@Composable
private fun FoodRow(name: String, numbers: List<String>, room: Boolean, modifier: Modifier = Modifier, head: Boolean = false, end: @Composable () -> Unit = {}) = Row(
    modifier.fillMaxWidth().padding(start = 16.dp, end = if (room) 0.dp else 16.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val color = if (head) Tokens.text3 else Tokens.text1
    val style = if (head) Type.s12.medium() else Type.s13.tabular()
    Text(name, Modifier.weight(1f).padding(vertical = 8.dp), color = color, style = style)
    for (number in numbers) Text(number, Modifier.width(40.dp * fontZoom), color = color, style = style, textAlign = TextAlign.End, maxLines = 1, softWrap = false)
    if (room) Box(Modifier.width(TOUCH), Alignment.Center) { end() }
}
