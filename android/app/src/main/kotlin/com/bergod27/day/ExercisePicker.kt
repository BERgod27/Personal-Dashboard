package com.bergod27.day

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.bergod27.day.core.Exercises
import com.bergod27.day.core.FoundExercise
import com.bergod27.day.core.LibraryExercise
import com.bergod27.day.core.Muscle
import com.bergod27.day.core.Workouts
import com.bergod27.day.core.search
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The exercise library, from the bottom of the screen. [onPick] gets a name and the muscle that was chosen above the list, if any. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExercisePicker(title: String, log: Workouts, onClose: () -> Unit, onPick: (name: String, muscle: Muscle?) -> Unit) {
    val sheet = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    val text = rememberTextFieldState()
    var muscle by remember { mutableStateOf<Muscle?>(null) }
    var equipment by remember { mutableStateOf<String?>(null) }
    var explained by remember { mutableStateOf<String?>(null) }
    val typed = text.text.toString()
    val found = remember(log, typed, muscle, equipment) { log.search(typed, muscle, equipment) }
    if (found.only == null) LaunchedEffect(found) { equipment = null }   // what was chosen has no matches any more

    val close = { scope.launch { sheet.hide() }.invokeOnCompletion { onClose() }; Unit }
    val pick = { name: String -> onPick(name, muscle); close() }

    ModalBottomSheet(
        onClose, sheetState = sheet, shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), containerColor = Tokens.surface1, contentColor = Tokens.text1, dragHandle = null,
    ) {
        Column(Modifier.fillMaxHeight(0.92f), Arrangement.spacedBy(12.dp)) {
            Row(Modifier.padding(start = 16.dp, top = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = Type.h20)
                IconButton(Icon.CLEAR, "Close", close, color = Tokens.text3)
            }
            Row(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(Tokens.radiusSm).background(Tokens.inputBg).border(1.dp, Tokens.borderInput, Tokens.radiusSm).padding(start = 12.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
            ) {
                Icon(Icon.SEARCH, color = Tokens.text3)
                BareInput(
                    text, "Search exercises", Modifier.weight(1f), "Search ${"%,d".format(Locale.UK, Exercises.all.size)} exercises or type a new one",
                    keyboard = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), onAction = { found.first?.let(pick) }, inner = Modifier.heightIn(min = TOUCH),
                )
                if (typed.isNotEmpty()) IconButton(Icon.CLEAR, "Clear the search", { text.edit { replace(0, length, "") } }, color = Tokens.text3)
            }
            Chips(listOf(null) + Muscle.entries, muscle, { it?.label ?: "All" }) { muscle = it }
            if (found.equipment.isNotEmpty()) Chips(listOf(null) + found.equipment, found.only, { it ?: "Any equipment" }) { equipment = it }
            LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                found.new?.let { (name, guess) ->
                    item { NewRow(name, guess, muscle == null) { pick(name) } }
                }
                val section = { heading: String, exercises: List<FoundExercise> ->
                    if (exercises.isNotEmpty()) {
                        item { Text(heading, Modifier.padding(start = 8.dp, top = 12.dp, end = 8.dp, bottom = 4.dp).semantics { heading() }, color = Tokens.text3, style = Type.s12.medium()) }
                        items(exercises, { it.name }) { exercise ->
                            ExerciseRow(exercise, explained == exercise.name, { explained = if (explained == exercise.name) null else exercise.name }) { pick(exercise.name) }
                        }
                    }
                }
                section("Done before", found.doneBefore)
                section("Popular", found.popular)
                section(found.title, found.others)
                if (found.first == null) item { Text("No exercises match. Try another word or clear a filter.", Modifier.padding(8.dp), color = Tokens.text3, style = Type.s13) }
            }
        }
    }
}

/** A line of choices that scrolls sideways. */
@Composable
private fun <T> Chips(options: List<T>, chosen: T, name: (T) -> String, onChoose: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).selectableGroup(), Arrangement.spacedBy(6.dp)) {
        for (option in options) {
            val here = option == chosen
            Box(
                Modifier.clip(Tokens.pill).background(if (here) Tokens.fill3 else Color.Transparent).border(1.dp, if (here) Color.Transparent else Tokens.borderStrong, Tokens.pill)
                    .selectable(here, role = Role.RadioButton) { onChoose(option) }.heightIn(min = 36.dp).padding(horizontal = 12.dp),
                Alignment.Center,
            ) { Text(name(option), color = if (here) Tokens.text1 else Tokens.text2, style = Type.s12.medium()) }
        }
    }
}

@Composable
private fun NewRow(name: String, muscle: Muscle, canChange: Boolean, onPick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(Tokens.radiusSm).border(1.dp, Tokens.borderStrong, Tokens.radiusSm).clickable(role = Role.Button, onClick = onPick).padding(horizontal = 8.dp, vertical = 6.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    MuscleThumb(muscle)
    Column(Modifier.weight(1f)) {
        OneLine("Add “$name”", Tokens.text1, Type.s14.medium())
        Text("New exercise · ${muscle.label}" + if (canChange) " (pick a muscle above to change it)" else "", color = Tokens.text3, style = Type.s12)
    }
    Icon(Icon.PLUS, color = Tokens.text2)
}

@Composable
private fun ExerciseRow(exercise: FoundExercise, explained: Boolean, onExplain: () -> Unit, onPick: () -> Unit) = Column(
    Modifier.background(if (explained) Tokens.well else Color.Transparent, Tokens.radiusSm),
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clip(Tokens.radiusSm).clickable(role = Role.Button, onClick = onPick).padding(horizontal = 8.dp, vertical = 6.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            MuscleThumb(exercise.muscle)
            Column(Modifier.weight(1f)) {
                OneLine(exercise.name, Tokens.text1, Type.s14.medium())
                OneLine(exercise.about, Tokens.text3, Type.s12)
            }
            exercise.times?.let { Text(it, color = Tokens.text3, style = Type.s12) }
        }
        if (exercise.library != null) IconButton(Icon.INFO, "How to do ${exercise.name}", onExplain, color = Tokens.text3)
    }
    if (explained) exercise.library?.let { HowTo(it, Modifier.padding(start = 8.dp, top = 8.dp, end = 8.dp, bottom = 12.dp)) }
}

/** The muscles an exercise works, and how to do it. */
@Composable
fun HowTo(exercise: LibraryExercise, modifier: Modifier = Modifier) {
    val steps by produceState<List<String>?>(null, exercise) { value = withContext(Dispatchers.Default) { exercise.steps() } }
    val figures = @Composable { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (side in exercise.sides) BodyFigure(side, exercise.levels, Modifier.width(52.dp)) } }
    val text = @Composable {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val main = SpanStyle(color = Tokens.text1, fontWeight = FontWeight.Medium)
            Text(buildAnnotatedString { withStyle(main) { append(exercise.muscle.label) }; exercise.also?.let { append(" · $it") } }, color = Tokens.text2, style = Type.s13)
            val list = steps
            if (list == null) Text("Loading steps…", color = Tokens.text3, style = Type.s13)
            else if (list.isEmpty()) Text("No written steps for this one yet.", color = Tokens.text3, style = Type.s13)
            else list.forEachIndexed { i, step ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${i + 1}.", color = Tokens.text3, style = Type.s13.tabular())
                    Text(step, color = Tokens.text2, style = Type.s13)
                }
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        if (maxWidth >= 480.dp) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { figures(); text() }
        else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { figures(); text() }
    }
}
