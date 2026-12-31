package com.bergod27.day

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import com.bergod27.day.core.Meals
import com.bergod27.day.core.Progress
import com.bergod27.day.core.Pt
import com.bergod27.day.core.Suggestion
import com.bergod27.day.core.TypedMacros
import com.bergod27.day.core.about
import com.bergod27.day.core.edit
import com.bergod27.day.core.goal
import com.bergod27.day.core.measure
import com.bergod27.day.core.suggest
import com.bergod27.day.core.weight
import kotlinx.coroutines.delay

// What the pages have in common that are about food: Refeições, and the card on Today.

/** The dark inset parts of a card. */
fun Modifier.tile(high: Dp = 12.dp): Modifier = fillMaxWidth().background(Tokens.well, Tokens.radiusSm).padding(horizontal = 12.dp, vertical = high)

@Composable
fun CaloriesTile(of: Progress) = Meter(of, Modifier.tile(high = 16.dp), if (of.over) Tokens.warning else Tokens.accent, large = true)

/** [short]: for a third of the page's width. */
@Composable
fun MacroTile(of: Progress, modifier: Modifier = Modifier, short: Boolean = false) = Meter(of, modifier.tile(), if (of.over) Tokens.warning else Tokens.barFill, short = short)

/** More water than the goal is no reason to warn. */
@Composable
fun WaterMeter(of: Progress, modifier: Modifier = Modifier) = Meter(of, modifier, if (of.part == 1.0) Tokens.success else Tokens.barFill)

/** An amount with its goal dimmed, and a bar that fills on the way there. */
@Composable
private fun Meter(of: Progress, modifier: Modifier, color: Color, large: Boolean = false, short: Boolean = false) = Column(modifier, Arrangement.spacedBy(6.dp)) {
    val number = (if (large) Type.h28 else Type.h16).toSpanStyle().copy(color = Tokens.text1, fontWeight = Type.h16.fontWeight)
    val amount = @Composable { place: Modifier ->
        val goal = if (short) "/${Pt.whole(of.goal)}" else " / ${Pt.whole(of.goal)} ${of.unit}"
        Text(buildAnnotatedString { withStyle(number) { append(Pt.whole(of.value)) }; append(goal) }, place, color = Tokens.text3, style = Type.s13.tabular(), maxLines = 1)
    }
    if (short) Column {
        Text(of.label, color = Tokens.text2, style = Type.s12, maxLines = 1)
        amount(Modifier)
    } else FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text(of.label, Modifier.alignByBaseline(), color = Tokens.text2, style = Type.s13)
        amount(Modifier.alignByBaseline())
    }
    Spacer(
        Modifier.fillMaxWidth().height(if (large) 8.dp else 6.dp).drawBehind {
            val round = CornerRadius(size.height / 2)
            drawRoundRect(Tokens.fill2, cornerRadius = round)
            if (of.part > 0) drawRoundRect(color, size = Size((size.width * of.part.toFloat()).coerceAtLeast(size.height), size.height), cornerRadius = round)
        },
    )
}

/** The day or week that is shown, between the arrows to the ones around it, and what can be done with it. */
@Composable
fun DateLine(text: String, unit: String, step: (Long) -> Unit, buttons: @Composable () -> Unit = {}) = FlowRow(
    Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically,
) {
    // The arrows reach past the edge of the cards, which leaves a long date the room for one line.
    val past = Modifier.layout { row, constraints ->
        val out = 12.dp.roundToPx()
        val placed = row.measure(constraints.copy(maxWidth = constraints.maxWidth + 2 * out))
        layout(placed.width - 2 * out, placed.height) { placed.placeRelative(-out, 0) }
    }
    Row(Modifier.widthIn(max = 400.dp).then(past).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(Icon.BACK, "$unit anterior", { step(-1) }, color = Tokens.textOnPage)
        Text(text, Modifier.weight(1f).semantics { heading() }, style = Type.h16, textAlign = TextAlign.Center)
        IconButton(Icon.FORWARD, "$unit seguinte", { step(1) }, color = Tokens.textOnPage)
    }
    buttons()
}

/** A card of Refeições. */
@Composable
fun MealCard(title: String?, modifier: Modifier = Modifier, end: @Composable () -> Unit = {}, gap: Dp = 12.dp, content: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth().glass().padding(16.dp), Arrangement.spacedBy(gap)) {
    if (title != null) Ends({ Text(title, Modifier.semantics { heading() }, style = Type.h16) }, end, centered = true)
    content()
}

/** A card that opens to show more. */
@Composable
fun FoldCard(title: String, open: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth().glass().clip(Tokens.radius)) {
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "fechar" else "abrir", role = Role.Button, onClick = onToggle).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Icon(if (open) Icon.DOWN else Icon.FORWARD, size = 14.dp, color = Tokens.text3)
        Text(title, color = Tokens.text2, style = Type.s14.medium())
    }
    if (open) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), Arrangement.spacedBy(12.dp), content = content)
}

/** Lines with a rule between them. */
@Composable
fun <T> Lines(items: List<T>, id: (T) -> Any, room: Dp = 8.dp, line: @Composable (T) -> Unit) = Column {
    items.forEachIndexed { i, item ->
        key(id(item)) {
            if (i > 0) HorizontalDivider(color = Tokens.border)
            Box(Modifier.padding(top = if (i == 0) 0.dp else room, bottom = if (i == items.lastIndex) 0.dp else room)) { line(item) }
        }
    }
}

/** "P 9 · HC 68" with line breaks only at the points. */
fun unbroken(facts: String): String = facts.split(" · ").joinToString(" · ") { it.replace(' ', '\u00A0') }

/** Something in a list, a few words under it, and what can be done with it at the end. */
@Composable
fun ItemLine(name: AnnotatedString, about: String?, color: Color = Tokens.text1, end: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text(name, color = color)
        if (about != null) Text(unbroken(about), color = Tokens.text3, style = Type.s12.tabular())
    }
    end()
}

@Composable
fun MutedText(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = Tokens.text3, style = Type.s13)

@Composable
fun RemoveButton(label: String, onClick: () -> Unit) = IconButton(Icon.CLEAR, label, onClick, color = Tokens.text3, size = 14.dp)

/** Takes away what can't be brought back, so the first tap only asks. The question goes away after four seconds. */
@Composable
fun DeleteButton(label: String, onDelete: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    if (asking) LaunchedEffect(Unit) { delay(4_000); asking = false }
    if (asking) PillButton("Apagar?", onDelete, kind = ButtonKind.DANGER_SOLID, small = true) else RemoveButton(label) { asking = true }
}

// ---------------------------------------------------------------- typing

/** A box for a number. What is typed replaces what was in it. */
@Composable
fun NumberBox(state: TextFieldState, label: String, modifier: Modifier = Modifier, hint: String = "", action: ImeAction = ImeAction.Done, onAction: KeyboardActionHandler? = null) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) state.edit { selectAll() } }
    BareInput(
        state, label, modifier.fieldBox(focused), hint, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = action), onAction = onAction, touches = touches,
        inner = Modifier.heightIn(min = TOUCH).padding(10.dp), input = NUMBER,
    )
}
private val NUMBER = InputTransformation { if (length > 8 || asCharSequence().any { it !in "0123456789.," }) revertAllChanges() }

/** As wide as a number needs. */
val NUMBER_WIDTH: Dp @Composable get() = 72.dp * fontZoom.coerceAtLeast(1f)

/** A name over a field. */
@Composable
fun Labelled(label: String, modifier: Modifier = Modifier, field: @Composable () -> Unit) = Column(modifier, Arrangement.spacedBy(6.dp)) {
    FieldLabel(label)
    field()
}

/** What is being typed to add: a food and how much of it. */
@Stable
class FoodLine(val food: TextFieldState, val grams: TextFieldState) {
    val typed: String get() = food.text.toString()

    /** 100 g when nothing else was typed. */
    val amount: Double get() = Pt.parse(grams.text.toString()) ?: 100.0

    fun clear() {
        food.clearText()
        grams.setTextAndPlaceCursorAtEnd(USUAL)
    }
    companion object { const val USUAL = "100" }
}

@Composable
fun rememberFoodLine(): FoodLine {
    val food = rememberTextFieldState()
    val grams = rememberTextFieldState(FoodLine.USUAL)
    return remember(food, grams) { FoodLine(food, grams) }
}

/**
 * The field for a food, or also for a saved meal. What can be meant is listed next to it; a tap there fills it in and goes on
 * to [grams], which a saved meal doesn't need.
 */
@Composable
fun FoodBox(line: FoodLine, meals: Meals, label: String, hint: String, grams: FocusRequester, modifier: Modifier = Modifier, foodsOnly: Boolean = false) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val focus = LocalFocusManager.current
    val typed = line.typed
    var closedAt by remember { mutableStateOf<String?>(null) }   // the list stays away until something else is typed
    LaunchedEffect(focused) { if (!focused) closedAt = null }
    val found = remember(meals, typed, focused, closedAt) { if (focused && typed != closedAt) meals.suggest(typed, foodsOnly).take(MOST_SUGGESTIONS) else emptyList() }
    var place by remember { mutableStateOf(IntRect.Zero) }
    BackHandler(found.isNotEmpty()) { closedAt = typed }
    Box(modifier.onGloballyPositioned { place = it.boundsInWindow().roundToIntRect() }) {
        BareInput(
            line.food, label, Modifier.fieldBox(focused), hint, keyboard = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Next), onAction = { grams.requestFocus() },
            touches = touches, inner = Modifier.heightIn(min = TOUCH).padding(10.dp),
        )
        if (found.isNotEmpty()) Suggestions(found, place) { chosen ->
            line.food.setTextAndPlaceCursorAtEnd(chosen.text)
            closedAt = chosen.text
            if (chosen.isMeal) focus.clearFocus() else grams.requestFocus()
        }
    }
}
private const val MOST_SUGGESTIONS = 40

/** The list next to a food box at [field]: under it, or over it when the keyboard leaves more room there. The field keeps the keyboard. */
@Composable
private fun Suggestions(found: List<Suggestion>, field: IntRect, onChoose: (Suggestion) -> Unit) {
    val density = LocalDensity.current
    val gap = with(density) { 4.dp.roundToPx() }
    val below = LocalWindowInfo.current.containerSize.height - WindowInsets.ime.getBottom(density) - field.bottom - 2 * gap
    val above = field.top - freeArea.getTop(density) - 2 * gap
    val under = below >= above || below >= with(density) { 200.dp.roundToPx() }
    val position = remember(under, gap) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) =
                IntOffset(anchorBounds.left, if (under) anchorBounds.bottom + gap else anchorBounds.top - gap - popupContentSize.height)
        }
    }
    Popup(position) {
        val size = with(density) { Modifier.width(field.width.toDp()).heightIn(max = (if (under) below else above).toDp().coerceIn(TOUCH, 264.dp)) }
        LazyColumn(size.clip(Tokens.radiusSm).background(Tokens.surface2).border(1.dp, Tokens.borderStrong, Tokens.radiusSm)) {
            items(found) { suggestion ->
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { onChoose(suggestion) }.heightIn(min = TOUCH).padding(horizontal = 12.dp, vertical = 6.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(suggestion.text)
                        if (largeText) Text(suggestion.about, color = Tokens.text3, style = Type.s12.tabular())
                    }
                    if (!largeText) Text(suggestion.about, color = Tokens.text3, style = Type.s12.tabular())
                }
            }
        }
    }
}

/** The numbers of a food, as they are typed. */
@Stable
class MacroFields(val states: List<TextFieldState>) {
    val typed: TypedMacros get() = states.map { it.text.toString() }.let { (kcal, protein, carbs, fat) -> TypedMacros(kcal, protein, carbs, fat) }
    fun clear() = states.forEach { it.clearText() }
}

@Composable
fun rememberMacroFields(): MacroFields {
    val states = List(4) { rememberTextFieldState() }
    return remember { MacroFields(states) }
}

/** Side by side, or two and two when the letters are large. */
@Composable
fun MacroInputs(fields: MacroFields, onDone: () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val named = fields.states.zip(listOf("kcal", "Proteína", "Hidratos", "Gordura"))
    for (line in named.chunked(if (largeText) 2 else 4)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((state, label) in line) Labelled(label, Modifier.weight(1f)) {
            val last = state == fields.states.last()
            NumberBox(state, label, hint = if (label == "kcal") "" else "g", action = if (last) ImeAction.Done else ImeAction.Next, onAction = if (last) KeyboardActionHandler { onDone() } else null)
        }
    }
}

/** A food, or a saved meal, and its weight, with their names over them and the button that adds them. */
@Composable
fun FoodForm(line: FoodLine, meals: Meals, label: String, hint: String, button: String, kind: ButtonKind, foodsOnly: Boolean = false, onAdd: () -> Unit) {
    val grams = remember { FocusRequester() }
    Labelled(label) { FoodBox(line, meals, label, hint, grams, foodsOnly = foodsOnly) }
    val amount = @Composable { Labelled("Gramas") { NumberBox(line.grams, "Gramas", Modifier.width(NUMBER_WIDTH).focusRequester(grams), onAction = { onAdd() }) } }
    if (largeText) { amount(); PillButton(button, onAdd, Modifier.fillMaxWidth(), kind) }
    else Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) { amount(); PillButton(button, onAdd, Modifier.weight(1f), kind) }
}
