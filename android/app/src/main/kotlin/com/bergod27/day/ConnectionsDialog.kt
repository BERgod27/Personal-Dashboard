package com.bergod27.day

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.bergod27.day.core.Failure
import com.bergod27.day.core.UniConnections
import com.bergod27.day.core.UniSettings
import kotlinx.coroutines.launch

private val AS_TYPED = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false)

/** Where the Uni page's data comes from: Moodle, SIGARRA, or a timetable typed by hand. */
@Composable
fun ConnectionsDialog(connections: UniConnections, onClose: () -> Unit) {
    var settings by remember { mutableStateOf<UniSettings?>(null) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(true) }   // until the settings are here, saving would empty them
    var remembered by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf<String?>(null) }
    val moodle = remember { TextFieldState() }
    val username = remember { TextFieldState() }
    val faculty = remember { TextFieldState() }
    val password = remember { TextFieldState() }
    val timetable = remember { TextFieldState() }
    val scope = rememberCoroutineScope()

    /** Puts what the server has in the form. */
    suspend fun fill() {
        val saved = connections.settings().also { settings = it }
        remembered = saved.passwordRemembered
        username.setTextAndPlaceCursorAtEnd(saved.username)
        faculty.setTextAndPlaceCursorAtEnd(saved.faculty)
        timetable.setTextAndPlaceCursorAtEnd(saved.timetable)
    }

    fun run(doing: String, action: suspend () -> String) {
        busy = true
        message = doing
        scope.launch {
            message = try { action() } catch (e: Failure) { e.message.orEmpty() }
            busy = false
        }
    }
    LaunchedEffect(Unit) { run("Loading your settings…") { fill(); "" } }

    CardDialog(onClose, maxWidth = 560.dp, closeOnTapOutside = false) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 24.dp), Arrangement.spacedBy(12.dp)) {
            Column(Modifier.padding(horizontal = 8.dp), Arrangement.spacedBy(4.dp)) {
                Text("Uni connections", Modifier.semantics { heading() }, style = Type.h20)
                Text("The server fetches these for you, so they work on every device. Saved links and passwords are encrypted.", color = Tokens.text2, style = Type.s13)
            }
            Tile("Moodle deadlines", "In Moodle: Calendar, Import or export calendars, Export calendar. Choose All courses and Recent and next 60 days, then Get calendar URL.") {
                val state = settings?.let { if (it.moodle == null) "(not set)" else "(saved for ${it.moodle})" }.orEmpty()
                TextInput(moodle, "Calendar URL", note = state, placeholder = "Paste to set or replace", secret = true, keyboard = AS_TYPED.copy(keyboardType = KeyboardType.Password))
            }
            Tile("SIGARRA", "Timetable, exams, course units, fees and print balance. The server signs in the same way as the U.Porto app.") {
                SharedRow(12.dp, 10.dp) {
                    TextInput(username, "Username", placeholder = "up202301234", keyboard = AS_TYPED)
                    TextInput(faculty, "Faculty (optional)", placeholder = "Automatic", keyboard = AS_TYPED)
                }
                TextInput(password, "Password", note = if (settings?.passwordRemembered == true) "(remembered)" else "", secret = true, keyboard = AS_TYPED.copy(keyboardType = KeyboardType.Password))
                CheckRow("Remember it on the server (encrypted) so SIGARRA syncs on its own", remembered, { remembered = it })
                Disclosure("Sync from your own computer if SIGARRA blocks the server") {
                    val on = settings?.localSync == true
                    Note("SIGARRA can turn the server away. A small script on your computer signs in from your own network instead, and your SIGARRA password stays with you. " + if (on) "A sync key is set." else "No sync key yet.")
                    SharedRow {
                        PillButton(if (on) "Create a new key" else "Create a sync key", {
                            run("Creating a key…") { key = connections.newKey(); settings = connections.settings(); "Key created. Copy it now into local-sync.config.json; it will not be shown again." }
                        }, enabled = !busy)
                        if (on) PillButton("Turn off local sync", {
                            run("Turning it off…") { connections.removeKey(); key = null; settings = connections.settings(); "Local sync turned off. The old key no longer works." }
                        }, kind = ButtonKind.DANGER, enabled = !busy)
                    }
                    key?.let { SelectionContainer { Text(it, Modifier.fillMaxWidth().background(Tokens.well, Tokens.radiusSm).padding(12.dp), style = Type.s13) } }
                    Note("Then follow server/tools/README to run it.")
                }
                Disclosure("Type the timetable by hand instead") {
                    TextInput(timetable, "One class per line: day, start, end, course, type, room, teacher", lines = 4, placeholder = "Mon,08:30,10:30,ES,TP,B208,ABC", keyboard = AS_TYPED)
                }
            }
        }
        HorizontalDivider(color = Tokens.border)
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
            if (message.isNotEmpty()) Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Tokens.text2, style = Type.s13)
            SharedRow {
                PillButton("Close", onClose)
                PillButton("Save and sync", {
                    run("Saving and syncing. SIGARRA can take a minute…") {
                        val done = connections.save("${moodle.text}", "${username.text}", "${faculty.text}", "${password.text}", remembered, "${timetable.text}")
                        moodle.clearText()
                        password.clearText()
                        fill()
                        done
                    }
                }, kind = ButtonKind.PRIMARY, enabled = !busy && settings != null)
            }
        }
    }
}

@Composable
private fun Tile(title: String, about: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Tokens.well, Tokens.radiusSm).padding(16.dp), Arrangement.spacedBy(10.dp)) {
        Text(title, Modifier.semantics { heading() }, style = Type.s14.semibold())
        Note(about)
        content()
    }
}

@Composable
private fun Note(text: String) = Text(text, color = Tokens.text2, style = Type.s13)
