package com.bergod27.day

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import com.bergod27.day.core.PLANNER
import com.bergod27.day.core.blankPlanner
import com.bergod27.day.core.contents
import com.bergod27.day.core.plannerBackup
import com.bergod27.day.core.readPlannerBackup
import java.time.LocalDate
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/** The whole planner as a text or a file to keep, and back again. */
@Composable
fun BackupDialog(planner: JsonObject, today: LocalDate, edit: Edit, onClose: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val pasted = rememberTextFieldState()
    val now by rememberUpdatedState(planner)   // the file picker answers much later
    var message by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<JsonObject?>(null) }
    var erasing by remember { mutableStateOf(false) }

    /** Restoring replaces everything, so it asks first. */
    fun ask(text: String, trouble: String) {
        found = readPlannerBackup(text)
        message = if (found == null) trouble else ""
    }
    val save = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { message = if (context.write(uri, plannerBackup(now))) "Saved." else "That file could not be saved." }
    }
    val open = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) scope.launch { ask(context.read(uri).orEmpty(), "That file is not a dashboard backup.") }
    }

    TileDialog(
        "Data and backup", "Your data is saved to your account. A backup copy is still a good idea before big changes.", onClose,
        end = { StatusText(message); PillButton("Close", onClose, Modifier.align(Alignment.End)) },
    ) {
        Tile("Back up", "Every event, task, note and workout. Meals have their own backup, in Refeições under Objetivos.") {
            SharedRow {
                PillButton("Copy backup", {
                    scope.launch {
                        message = if (clipboard.copy("Dashboard backup", plannerBackup(now, pretty = false))) "Copied. Paste it somewhere safe, like a note or an email to yourself."
                        else "It is too long to copy. Save the backup file instead."
                    }
                }, kind = ButtonKind.PRIMARY)
                PillButton("Save backup file", { save.open("dashboard-backup-$today.json", { message = it }) })
            }
        }
        Tile("Restore", "Paste a backup or choose a backup file. This replaces what is here now.") {
            TextInput(pasted, "Backup to restore", placeholder = "Paste the backup text here", lines = 3, most = 3)
            SharedRow {
                PillButton("Choose file", { open.open(ANY_FILE, { message = it }) })
                PillButton("Restore", {
                    if (pasted.text.isBlank()) message = "Paste a backup or choose a file first."
                    else ask("${pasted.text}", "Could not read that backup. Check that you pasted all of it.")
                })
            }
        }
        Tile("Start over", "Deletes every event, task, note and workout from your account, on all your devices. Meals keep their own data.") {
            PillButton("Erase everything", { erasing = true }, kind = ButtonKind.DANGER)
        }
    }
    found?.let { backup ->
        ConfirmDialog("Replace everything here with this backup? It has ${contents(backup)}.", "Replace my data", onConfirm = {
            edit(PLANNER) { backup }
            found = null
            pasted.clearText()
            message = "Restored."
        }, onCancel = { found = null })
    }
    if (erasing) ConfirmDialog(
        "Erase every event, task, note and workout from your account, on all your devices? Copy a backup first if you might want them back.", "Erase all data",
        onConfirm = { edit(PLANNER) { blankPlanner() }; onClose() }, onCancel = { erasing = false },
    )
}
