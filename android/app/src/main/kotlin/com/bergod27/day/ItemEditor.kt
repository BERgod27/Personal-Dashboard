package com.bergod27.day

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.bergod27.day.core.Category
import com.bergod27.day.core.Event
import com.bergod27.day.core.ItemDraft
import com.bergod27.day.core.Kind
import com.bergod27.day.core.PLANNER
import com.bergod27.day.core.Task
import com.bergod27.day.core.clock
import com.bergod27.day.core.delete
import com.bergod27.day.core.longDay
import com.bergod27.day.core.minutes
import com.bergod27.day.core.newId
import com.bergod27.day.core.save
import com.bergod27.day.core.skipDay
import java.time.Instant
import java.time.LocalDate

/** What the editor opens with; [id] is null for something new. */
class Editing(val id: String?, val draft: ItemDraft)

fun newEvent(day: LocalDate, start: Int) =
    Editing(null, ItemDraft(Kind.EVENT, "", Category.PERSONAL, day, clock(start), clock(start + 60), weekly = false, notes = ""))

fun edited(e: Event) = Editing(e.id, ItemDraft(Kind.EVENT, e.title, e.category, e.date, e.start ?: "09:00", e.end ?: "10:00", e.weekly, e.notes))
fun edited(t: Task) = Editing(t.id, ItemDraft(Kind.TASK, t.title, t.category, t.due, "09:00", "10:00", weekly = false, t.notes))

/** Something that can't be taken back, asked about in place of the buttons. */
private class Question(val text: String, val button: String, val action: () -> Unit)

/** Creates or edits an event or a task. [day] is the day on screen. */
@Composable
fun ItemEditor(item: Editing, day: LocalDate, edit: Edit, onClose: () -> Unit) {
    val was = item.draft.kind
    var draft by remember { mutableStateOf(item.draft) }   // all but the two texts, which live in their fields
    val title = rememberTextFieldState(item.draft.title)
    val notes = rememberTextFieldState(item.draft.notes)
    var asking by remember { mutableStateOf<Question?>(null) }
    var tried by remember { mutableStateOf(false) }

    fun save() {
        val saved = draft.copy(title = title.text.trim().toString(), notes = notes.text.toString())
        if (saved.title.isEmpty()) { tried = true; return }
        val id = newId()
        val time = Instant.now()
        edit(PLANNER) { it.save(saved, item.id, was, day, id, time) }
        onClose()
    }

    CardDialog(onClose, maxWidth = 480.dp, closeOnTapOutside = false) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(16.dp)) {
            Text("${if (item.id == null) "New" else "Edit"} ${was.label}", Modifier.semantics { heading() }, style = Type.h20)
            val focus = remember { FocusRequester() }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TextInput(title, "Title", Modifier.focusRequester(focus), keyboard = KeyboardOptions(KeyboardCapitalization.Sentences))
                if (tried && title.text.isBlank()) Text("Give it a title first.", color = Tokens.danger, style = Type.s13)
            }
            if (item.id == null) LaunchedEffect(Unit) { focus.requestFocus() }   // an edit may be about something else
            SharedRow(12.dp, 16.dp) {
                Choice("Type", Kind.entries, draft.kind, { it.label.replaceFirstChar(Char::uppercase) }) { draft = draft.copy(kind = it) }
                Choice("Area", Category.entries, draft.category, { it.label }) { draft = draft.copy(category = it) }
            }
            val event = draft.kind == Kind.EVENT
            DateField(draft.date ?: if (event) day else null, clearable = !event) { draft = draft.copy(date = it) }
            if (event) {
                SharedRow(12.dp, 16.dp) {
                    TimeField("Starts", draft.start) { start ->
                        // The end moves along, so the event keeps its length.
                        val length = ((minutes(draft.end) ?: 0) - (minutes(draft.start) ?: 0)).takeIf { it > 0 } ?: 60
                        draft = draft.copy(start = start, end = clock((minutes(start) ?: 0) + length))
                    }
                    TimeField("Ends", draft.end) { draft = draft.copy(end = it) }
                }
                CheckRow("Repeats every week", draft.weekly, { draft = draft.copy(weekly = it) })
            }
            TextInput(notes, "Notes", lines = 2, keyboard = KeyboardOptions(KeyboardCapitalization.Sentences))
        }
        HorizontalDivider(color = Tokens.border)
        val question = asking
        if (question != null) {
            Column(Modifier.fillMaxWidth().background(Tokens.dangerSoft).padding(16.dp), Arrangement.spacedBy(12.dp)) {
                Text(question.text)
                SharedRow {
                    PillButton("Cancel", { asking = null })
                    PillButton(question.button, { question.action(); onClose() }, kind = ButtonKind.DANGER_SOLID)
                }
            }
        } else {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
                if (item.id != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val weekly = item.draft.weekly
                    val name = "“${item.draft.title}”"
                    PillButton(if (weekly) "Delete all weeks" else "Delete", {
                        asking = Question(
                            if (weekly) "Delete $name from every week?" else "Delete the ${was.label} $name?",
                            if (weekly) "Delete all weeks" else "Delete ${was.label}",
                        ) { edit(PLANNER) { it.delete(was, item.id) } }
                    }, kind = ButtonKind.DANGER)
                    if (weekly) PillButton("Remove this day only", {
                        asking = Question("Remove $name on ${longDay(day)} only?", "Remove this day") { edit(PLANNER) { it.skipDay(item.id, day) } }
                    })
                }
                // On their own row, away from the deletes.
                SharedRow {
                    PillButton("Cancel", onClose)
                    PillButton("Save", { save() }, kind = ButtonKind.PRIMARY)
                }
            }
        }
    }
}
