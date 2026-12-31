package com.bergod27.day

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.bergod27.day.core.Goal
import com.bergod27.day.core.Meals
import com.bergod27.day.core.Person
import com.bergod27.day.core.PersonNumber
import com.bergod27.day.core.Pt
import com.bergod27.day.core.aim
import com.bergod27.day.core.averageOf
import com.bergod27.day.core.backup
import com.bergod27.day.core.calculate
import com.bergod27.day.core.deleteAll
import com.bergod27.day.core.goal
import com.bergod27.day.core.lastDays
import com.bergod27.day.core.person
import com.bergod27.day.core.personNumber
import com.bergod27.day.core.restore
import com.bergod27.day.core.save
import com.bergod27.day.core.set
import com.bergod27.day.core.setActivity
import com.bergod27.day.core.setAim
import com.bergod27.day.core.setRate
import com.bergod27.day.core.setSex
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

fun LazyListScope.goalsScreen(meals: Meals, today: LocalDate, act: Act) {
    item { LastDays(meals, today) }
    item {
        MealCard("Objetivos diários") {
            Grid(Goal.entries, 128.dp) { goal, place ->
                val value = meals.goal(goal)
                SavedNumber(value, goal.label, goal.unit, { it ?: value }, place) { if (it != null) act(meals.aim(goal, it)) }
            }
        }
    }
    item { Calculator(meals, today, act) }
    item { MealsData(meals, today, act) }
}

@Composable
private fun LastDays(meals: Meals, today: LocalDate) = MealCard("Últimos 7 dias") {
    val days = remember(meals, today) { meals.lastDays(today) }
    FontScaleAtMost(1.3f) { DayBars(days, meals.goals.kcal) }
    MutedText(meals.averageOf(days))
}

/** A number that is saved when its field is left, with what [keep] makes of what was typed. */
@Composable
private fun SavedNumber(value: Double?, label: String, unit: String, keep: (Double?) -> Double?, modifier: Modifier, onSave: (Double?) -> Unit) {
    fun written(number: Double?) = number?.let { Pt.number(it, 2) }.orEmpty()
    val field = rememberTextFieldState(written(value))
    var known by remember { mutableStateOf(written(value)) }
    val save by rememberUpdatedState {
        val typed = field.text.toString()
        if (typed != known) {
            val kept = keep(Pt.parse(typed))
            known = written(kept)
            field.setTextAndPlaceCursorAtEnd(known)
            if (kept != value) onSave(kept)
        }
    }
    LaunchedEffect(value) {   // it can also change without this field, on another device or by the calculator
        known = written(value)
        field.setTextAndPlaceCursorAtEnd(known)
    }
    LifecycleStartEffect(Unit) { onStopOrDispose { save() } }
    val focus = LocalFocusManager.current
    Labelled(label, modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            NumberBox(field, label, Modifier.width(NUMBER_WIDTH).onFocusChanged { if (!it.isFocused) save() }, onAction = { focus.clearFocus() })
            if (unit.isNotEmpty()) MutedText(unit)
        }
    }
}

@Composable
private fun <T> PersonChoice(label: String, options: List<Pair<T, String>>, chosen: T, onChoose: (T) -> Unit) =
    Choice(label, options, options.find { it.first == chosen } ?: options.first(), { it.second }) { onChoose(it.first) }

/** Works out goals from the profile, or from what was eaten and how the weight moved. */
@Composable
private fun Calculator(meals: Meals, today: LocalDate, act: Act) = MealCard("Calcular objetivos") {
    val person = meals.person
    val result = remember(meals, today) { meals.calculate(today) }
    Grid(listOf(null) + PersonNumber.entries, 128.dp) { number, place ->
        if (number == null) Box(place) { PersonChoice("Sexo", Person.SEXES, person.sex) { act(meals.setSex(it)) } }
        else SavedNumber(meals.personNumber(number), number.label, number.unit, { typed -> typed?.takeIf { it in number.range(today) } }, place) { act(meals.set(number, it, today)) }
    }
    PersonChoice("Atividade", Person.ACTIVITIES, person.activity) { act(meals.setActivity(it)) }
    PersonChoice("Objetivo", Person.GOALS, person.goal) { act(meals.setAim(it)) }
    if (person.goal != "maintain") PersonChoice("Ritmo", Person.RATES, person.rate) { act(meals.setRate(it)) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val strong = SpanStyle(color = Tokens.text1, fontWeight = FontWeight.SemiBold)
        for (line in result.lines) {
            if (line.size == 1) MutedText(line.single())
            else Text(buildAnnotatedString { line.forEachIndexed { i, part -> if (i % 2 == 0) append(part) else withStyle(strong) { append(part) } } }, color = Tokens.text2, style = Type.s13.tabular())
        }
    }
    result.targets?.let { targets ->
        Column(Modifier.tile(), Arrangement.spacedBy(8.dp)) {
            Column {
                Text("Sugestão (${if (result.fromLog) "pelos teus dados" else "pela fórmula"})", color = Tokens.text3, style = Type.s12.medium())
                Text(unbroken(targets.text), style = Type.h16.tabular())
                result.warning?.let { MutedText(it) }
            }
            PillButton(if (result.inUse) "Já estás a usar esta sugestão" else "Usar estes objetivos", { act(meals.aim(targets)) }, kind = ButtonKind.PRIMARY, enabled = !result.inUse)
        }
    }
    MutedText("Proteína de 1,6 a 2 g por kg de peso, gordura a 25 % das calorias e hidratos no resto. São estimativas: ajusta pelo que vês na balança ao fim de 2 a 3 semanas.")
}

private const val FILES_OFF = "A app Ficheiros do telemóvel está desligada. Liga-a em Definições, Aplicações."

/** All of it in and out of the app, as a file or as text. */
@Composable
private fun MealsData(meals: Meals, today: LocalDate, act: Act) = MealCard("Os teus dados") {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val toasts = LocalToasts.current
    val scope = rememberCoroutineScope()
    val pasted = rememberTextFieldState()
    val now by rememberUpdatedState(meals)   // the file picker answers much later
    val saveFile = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { toasts.show(if (context.write(uri, now.backup())) "Ficheiro guardado" else "Não foi possível guardar o ficheiro") }
    }
    val openFile = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) scope.launch { context.read(uri)?.let { act(now.restore(it)) } ?: toasts.show("Não foi possível ler o ficheiro") }
    }
    var asking by remember { mutableStateOf(false) }
    if (asking) LaunchedEffect(Unit) { delay(4_000); asking = false }

    MutedText("Guardados neste telemóvel e na tua conta. Exporta uma cópia para teres um backup.")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PillButton("Exportar como texto", {
            scope.launch {
                if (!clipboard.copy("Cópia das refeições", now.backup(pretty = false))) toasts.show("É demasiado grande para copiar. Transfere o ficheiro.")
                else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) toasts.show("Copiado. Cola num sítio seguro, como uma nota.")   // newer ones say so themselves
            }
        })
        PillButton("Transferir ficheiro", { saveFile.open("refeicoes-backup-$today.json", toasts::show, FILES_OFF) })
        PillButton("Importar ficheiro", { openFile.open(ANY_FILE, toasts::show, FILES_OFF) })
        PillButton(
            if (asking) "Toca outra vez para apagar tudo" else "Apagar tudo", { if (asking) act(meals.deleteAll()); asking = !asking },
            kind = if (asking) ButtonKind.DANGER_SOLID else ButtonKind.DANGER,
        )
    }
    TextInput(
        pasted, "Texto da cópia de segurança", showLabel = false, placeholder = "Para restaurar, cola aqui uma cópia e toca em Restaurar a partir do texto.", lines = 4, most = 8,
    )
    PillButton("Restaurar a partir do texto", { act(meals.restore(pasted.text.toString())) { pasted.clearText() } })
}
