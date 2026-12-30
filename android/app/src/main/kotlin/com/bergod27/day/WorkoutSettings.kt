package com.bergod27.day

import android.content.ClipData
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bergod27.day.core.PLANNER
import com.bergod27.day.core.REST_CHOICES
import com.bergod27.day.core.Workouts
import com.bergod27.day.core.import
import com.bergod27.day.core.restLabel
import com.bergod27.day.core.setPounds
import com.bergod27.day.core.setRest
import com.bergod27.day.core.toCsv
import com.bergod27.day.core.workoutBackup
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

fun LazyListScope.settingsScreen(log: Workouts, planner: JsonObject, today: LocalDate, edit: Edit) {
    item {
        SettingCard("Units") {
            Choice("Units", listOf("kg", "lb"), log.unit, { if (it == "kg") "Kilograms (kg, km)" else "Pounds (lb, mi)" }, showLabel = false) { unit -> edit(PLANNER) { it.setPounds(unit == "lb") } }
            Note("Changes the label only; logged numbers are not converted.")
        }
    }
    item {
        SettingCard("Rest timer") {
            Choice("Default rest", REST_CHOICES, log.rest, { if (it < 60) restLabel(it) else "${restLabel(it)} min" }, showLabel = false) { rest -> edit(PLANNER) { it.setRest(rest) } }
            Note("Starts when you tick a set. Each exercise can have its own time.")
        }
    }
    item { FilesCards(log, planner, today, edit) }
}

@Composable
private fun SettingCard(title: String, content: @Composable () -> Unit) = Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().glass().padding(16.dp), Arrangement.spacedBy(12.dp)) {
    Text(title, Modifier.semantics { heading() }, style = Type.h16)
    content()
}

@Composable
private fun Note(text: String) = Text(text, color = Tokens.text3, style = Type.s13)

/** Workouts in and out of the app: as a spreadsheet, and as a backup. */
@Composable
private fun FilesCards(log: Workouts, planner: JsonObject, today: LocalDate, edit: Edit) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val toasts = LocalToasts.current
    val scope = rememberCoroutineScope()
    val pasted = rememberTextFieldState()

    fun import(text: String): Boolean {
        val found = log.import(text)
        if (!found.isEmpty) edit(PLANNER) { found.into(it) }
        toasts.show(found.message)
        return !found.isEmpty
    }
    val save = { uri: Uri?, text: () -> String ->
        if (uri != null) scope.launch { toasts.show(if (context.write(uri, text())) "File saved" else "That file could not be saved") }
        Unit
    }
    val saveCsv = rememberLauncherForActivityResult(CreateDocument("text/csv")) { save(it) { log.toCsv() } }
    val saveBackup = rememberLauncherForActivityResult(CreateDocument("application/json")) { save(it) { workoutBackup(planner) } }
    val open = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) scope.launch { context.read(uri)?.let(::import) ?: toasts.show("That file could not be read") }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingCard("Spreadsheet (CSV)") {
            Note(
                "One row per set, ready for Excel, Numbers or Google Sheets. Import reads this file and exports from Strong, Hevy and FitNotes. " +
                    "Workouts you already have are skipped, and weights in the other unit are converted.",
            )
            Buttons {
                PillButton("Download CSV", { if (log.all.isEmpty()) toasts.show("Nothing logged yet") else saveCsv.launch("workouts-$today.csv") })
                PillButton("Import CSV", { open.launch(ANY_FILE) })
            }
        }
        SettingCard("Backup") {
            Note("Your workouts are saved with the rest of the dashboard. Export a file to back them up or move them to another device.")
            Buttons {
                PillButton("Download file", { saveBackup.launch("workouts-$today.json") })
                PillButton("Import file", { open.launch(ANY_FILE) })
            }
            Note("Or copy and paste the backup as text:")
            TextInput(pasted, "Backup text", showLabel = false, placeholder = "Paste a backup or CSV here to import it", lines = 3, most = 6)
            Buttons {
                PillButton("Copy backup", {
                    scope.launch {
                        val copied = try {
                            clipboard.setClipEntry(ClipData.newPlainText("Workouts backup", workoutBackup(planner, pretty = false)).toClipEntry())
                            true
                        } catch (_: RuntimeException) {
                            false   // Android can't pass on more than about a megabyte
                        }
                        if (!copied) toasts.show("Too long to copy. Download the file instead")
                        else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) toasts.show("Backup copied")   // newer ones say so themselves
                    }
                })
                PillButton("Import pasted text", { if (import(pasted.text.toString())) pasted.clearText() })
            }
        }
    }
}

@Composable
private fun Buttons(content: @Composable () -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

/** File managers don't agree on what a CSV file is, so nothing is left out. */
private val ANY_FILE = arrayOf("*/*")
private const val MOST_BYTES = 30_000_000L

private suspend fun Context.write(uri: Uri, text: String): Boolean = withContext(Dispatchers.IO) {
    try {
        contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } != null
    } catch (_: IOException) {
        false
    }
}

/** null when it can't be read, or is far too large to be what was meant. */
private suspend fun Context.read(uri: Uri): String? = withContext(Dispatchers.IO) {
    try {
        if ((contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0) > MOST_BYTES) null
        else contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
    } catch (_: IOException) {
        null
    }
}
