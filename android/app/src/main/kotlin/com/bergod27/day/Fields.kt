package com.bergod27.day

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerLayoutType
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.bergod27.day.core.Category
import com.bergod27.day.core.clock
import com.bergod27.day.core.longDay
import com.bergod27.day.core.minutes
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

/** A labelled box that opens something when tapped, for values that are picked and not typed. */
@Composable
private fun PickField(label: String, value: String, onOpen: () -> Unit, showLabel: Boolean = true, end: @Composable () -> Unit = {}) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (showLabel) FieldLabel(label)
        Row(
            Modifier.fieldBox().clickable(role = Role.Button, onClick = onOpen).semantics { contentDescription = "$label: $value" }.heightIn(min = TOUCH).padding(start = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(value, Modifier.weight(1f).padding(vertical = 8.dp).clearAndSetSemantics {})
            end()
        }
    }
}

@Composable
fun <T> Choice(label: String, options: List<T>, chosen: T, name: (T) -> String, showLabel: Boolean = true, onChoose: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        PickField(label, name(chosen), { open = true }, showLabel) { Icon(Icon.DOWN, Modifier.padding(end = 10.dp), 14.dp, Tokens.iconMuted) }
        OptionsMenu(open, { open = false }, options, chosen, name, onChoose)
    }
}

/** A menu to choose one of [options] from. */
@Composable
fun <T> OptionsMenu(open: Boolean, onClose: () -> Unit, options: List<T>, chosen: T, name: (T) -> String, onChoose: (T) -> Unit) = Menu(open, onClose) {
    for (option in options) {
        Row(
            Modifier.widthIn(min = 160.dp).fillMaxWidth().clickable(role = Role.Button) { onClose(); onChoose(option) }.heightIn(min = TOUCH).padding(horizontal = 14.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            if (option is Category) Dot(option.color, 8.dp)
            Text(name(option), Modifier.weight(1f))
            if (option == chosen) Icon(Icon.CHECK)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(date: LocalDate?, clearable: Boolean, showLabel: Boolean = true, onPick: (LocalDate?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    PickField("Date", date?.let { "${longDay(it)} ${it.year}" } ?: "No date", { open = true }, showLabel) {
        if (clearable && date != null) IconButton(Icon.CLEAR, "Remove the date", { onPick(null) }, color = Tokens.text3)
    }
    if (open) {
        // The picker counts in UTC, whatever the phone's time zone is. With the UK's calendar, weeks start on Monday as in the app.
        val picker = remember { DatePickerState(Locale.UK, (date ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()) }
        PickerDialog("Date", { open = false }, { picker.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) } }) {
            // Material's calendar is 360dp wide, all of an S25's screen. A tenth smaller, it leaves a margin.
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density * 0.9f, density.fontScale)) {
                DatePicker(picker, title = null, headline = null, showModeToggle = false)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeField(label: String, time: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    PickField(label, time, { open = true })
    if (open) {
        val start = minutes(time) ?: 0
        val picker = rememberTimePickerState(start / 60, start % 60, is24Hour = true)
        PickerDialog(label, { open = false }, { onPick(clock(picker.hour * 60 + picker.minute)) }) {
            // Any larger and the clock's numbers run into each other.
            FontScaleAtMost(1.3f) { TimePicker(picker, layoutType = TimePickerLayoutType.Vertical) }
        }
    }
}

@Composable
private fun PickerDialog(title: String, onClose: () -> Unit, onPick: () -> Unit, content: @Composable () -> Unit) {
    CardDialog(onClose) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, Modifier.fillMaxWidth().padding(start = 22.dp, top = 22.dp, bottom = 16.dp).semantics { heading() }, style = Type.h16)
            content()
        }
        Box(Modifier.padding(16.dp)) {
            SharedRow {
                PillButton("Cancel", onClose)
                PillButton("Choose", { onPick(); onClose() }, kind = ButtonKind.PRIMARY)
            }
        }
    }
}
