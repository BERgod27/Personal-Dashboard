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
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bergod27.day.core.Entry
import com.bergod27.day.core.Line
import com.bergod27.day.core.LookUp
import com.bergod27.day.core.Message
import com.bergod27.day.core.ModelState
import com.bergod27.day.core.Tutor
import kotlinx.coroutines.flow.drop

// Ask tutor, after js/tutor.js and css/tutor.css.

/** Opens the chat, from over the page. While the model is downloading it says how far that is. */
@Composable
fun AskButton(tutor: Tutor, page: GraphicsLayer, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val model by tutor.model.state.collectAsStateWithLifecycle()
    val percent = (model as? ModelState.Downloading)?.percent?.let { "$it%" }
    Row(
        modifier.frosted(page, Tokens.pill).border(1.dp, Tokens.glassBorder, Tokens.pill).clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = TOUCH).padding(start = 16.dp, end = 20.dp)
            .clearAndSetSemantics { contentDescription = if (percent == null) "Ask the tutor" else "Ask the tutor, download at $percent" },
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Icon(Icon.ASK, color = Tokens.text2)
        Text(percent ?: "Ask", style = Type.s13.medium())
    }
}

private val ModelState.Downloading.percent get() = (have * 100 / size).toInt()

/** The chat, over everything. [typed] is kept by whoever shows it, so that closing the chat loses nothing. [onOpen]: a page, by the website's name for it. */
@Composable
fun TutorScreen(tutor: Tutor, chat: List<Message>, typed: TextFieldState, onClose: () -> Unit, onOpen: (String) -> Unit) {
    val model by tutor.model.state.collectAsStateWithLifecycle()
    val busy by tutor.isBusy.collectAsStateWithLifecycle()
    val back by tutor.back.collectAsStateWithLifecycle()
    val here = model as? ModelState.Here
    val list = rememberLazyListState()
    val box = remember { FocusRequester() }

    BackHandler(onBack = onClose)
    LifecycleStartEffect(tutor) {
        tutor.open()
        onStopOrDispose {}
    }
    LaunchedEffect(Unit) { if (here != null) box.requestFocus() }
    LaunchedEffect(back) {
        val text = back ?: return@LaunchedEffect
        if (typed.text.isBlank()) typed.setTextAndPlaceCursorAtEnd(text)
        tutor.backTaken()
    }
    LaunchedEffect(typed) { snapshotFlow { "${typed.text}" }.drop(1).collect { if (it.isNotEmpty()) tutor.warmUp() } }
    LaunchedEffect(chat.size, busy) { list.scrollToItem(0) }

    fun send() {
        if (busy || typed.text.isBlank()) return
        tutor.send("${typed.text}")
        typed.clearText()
    }

    // The empty pointerInput keeps touches from reaching the page below.
    Column(Modifier.fillMaxSize().background(Tokens.surface1).pointerInput(Unit) {}.windowInsetsPadding(freeArea).imePadding()) {
        Row(
            Modifier.fillMaxWidth().drawBehind { drawLine(Tokens.border, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
                .heightIn(min = 52.dp).padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
                Text("Tutor", Modifier.semantics { heading() }, style = Type.h16)
                OneLine("Your assistant, on this phone", Tokens.text3, Type.s12)
            }
            IconButton(Icon.NEW_CHAT, "New chat", { tutor.newChat(); if (here != null) box.requestFocus() })
            IconButton(Icon.CLEAR, "Close", onClose)
        }
        // From the bottom up, so that the newest message stays over the keyboard when that comes up.
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, PaddingValues(16.dp, 16.dp, 16.dp, 8.dp), reverseLayout = true, Arrangement.spacedBy(16.dp, Alignment.Top)) {
            if (chat.isEmpty()) item {
                Examples(tutor, here) { typed.setTextAndPlaceCursorAtEnd(it); box.requestFocus() }
            }
            if (busy) item("busy") { Text("Working on it…", color = Tokens.text3, style = Type.s13) }
            itemsIndexed(chat.asReversed(), { i, _ -> chat.size - i }) { i, message ->
                val words = message.typed
                if (words != null) Typed(words) else Answer(message, tutor, onOpen, if (i == 0) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier)
            }
        }
        if (here == null) Setup(model, tutor) else {
            if (here.starting) Text("Starting the model. The first time takes longest.", Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp), color = Tokens.text3, style = Type.s13)
            Composer(typed, busy, Modifier.focusRequester(box), onSend = ::send, onStop = tutor::stop)
        }
    }
}

@Composable
private fun Composer(typed: TextFieldState, busy: Boolean, modifier: Modifier, onSend: () -> Unit, onStop: () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    Row(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp).fillMaxWidth().clip(Tokens.radius).background(Tokens.inputBg)
            .border(1.dp, if (focused) Tokens.bright else Tokens.borderStrong, Tokens.radius).padding(start = 12.dp, top = 6.dp, end = 6.dp, bottom = 6.dp),
        Arrangement.spacedBy(8.dp), Alignment.Bottom,
    ) {
        BareInput(
            typed, "Your message", modifier.weight(1f), "Say or ask anything", most = 6,
            keyboard = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Send), onAction = { onSend() },
            touches = touches, inner = Modifier.heightIn(min = TOUCH).padding(vertical = 11.dp), input = InputTransformation.maxLengthTrim(Tutor.MAX_CHARS),
        )
        Box(
            Modifier.size(TOUCH).clip(CircleShape).background(Tokens.accent).clickable(role = Role.Button, onClick = if (busy) onStop else onSend)
                .semantics { contentDescription = if (busy) "Stop" else "Send" },
            Alignment.Center,
        ) {
            if (busy) Box(Modifier.size(10.dp).background(Tokens.onAccent, RoundedCornerShape(1.5.dp))) else Icon(Icon.SEND, color = Tokens.onAccent)
        }
    }
}

// ---------------------------------------------------------------- before the first message

@Composable
private fun Examples(tutor: Tutor, here: ModelState.Here?, onTry: (String) -> Unit) {
    var removing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
        Text("Tell me, or ask me", style = Type.s14.medium())
        Text("I fill in your meals, water, weight, workouts, tasks and events, and move, change or delete what is there. Everything has an Undo. I also answer questions about your day, in English or Portuguese. I am a small model, so check what matters.", color = Tokens.text2, style = Type.s13)
        Text("Examples", Modifier.padding(top = 16.dp), color = Tokens.text3, style = Type.s12)
        Rows(Tutor.EXAMPLES) { example ->
            // Into the box, not sent: these would be saved as real entries. Before the download they only show what it can do.
            Row(
                (if (here != null) Modifier.clickable(role = Role.Button) { onTry(example) } else Modifier).fillMaxWidth().heightIn(min = TOUCH).padding(horizontal = 12.dp, vertical = 8.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Text(example, Modifier.weight(1f), color = if (here != null) Tokens.text1 else Tokens.text2, style = Type.s13)
                if (here != null) Icon(Icon.PEN, color = Tokens.text3)
            }
        }
        if (here != null) FlowRow(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text("Gemma 4 E2B, ${gb(tutor.model.size)} on this phone${here.about?.let { ", $it" }.orEmpty()}.", color = Tokens.text3, style = Type.s12)
            TextLink("Remove it") { removing = true }
        }
    }
    if (removing) ConfirmDialog(
        "Remove the model from this phone? Your entries stay. To use the tutor here again, you would download ${gb(tutor.model.size)} again.", "Remove it",
        onConfirm = { removing = false; tutor.stop(); tutor.model.remove() }, onCancel = { removing = false },
    )
}

/** In place of the box for a message, until the model is on this phone. */
@Composable
private fun Setup(model: ModelState, tutor: Tutor) {
    val size = gb(tutor.model.size)
    if (model is ModelState.Unknown) return
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp).fillMaxWidth().background(Tokens.well, Tokens.radiusSm).padding(16.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        Arrangement.spacedBy(8.dp),
    ) {
        @Composable fun About(title: String, text: String) {
            Text(title, Modifier.semantics { heading() }, style = Type.h16)
            Text(text, color = Tokens.text2, style = Type.s13.tabular())
        }
        when (model) {
            is ModelState.Missing -> {
                val network = if (model.metered) "You are on mobile data now, so it can also wait until you are on Wi-Fi." else "It only uses Wi-Fi."
                About("Set up the tutor on this phone", model.trouble ?: "It runs on a small AI model that is kept on this phone, so what you type stays here. That takes one download of $size. $network")
                FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                    PillButton(if (model.metered) "Download on Wi-Fi" else "Download $size", { tutor.model.download(anyNetwork = false) }, kind = ButtonKind.PRIMARY)
                    if (model.metered) PillButton("Use mobile data", { tutor.model.download(anyNetwork = true) })
                }
            }
            is ModelState.Downloading -> {
                Text("Downloading the tutor", Modifier.semantics { heading() }, style = Type.h16)
                Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(8.dp).clip(Tokens.pill).background(Tokens.fill2)
                    .semantics { contentDescription = "Download"; progressBarRangeInfo = ProgressBarRangeInfo(model.percent.toFloat(), 0f..100f) }
                    .drawBehind { drawRect(Tokens.accent, size = this.size.copy(width = this.size.width * model.have / model.size)) })
                Text(listOf("${gb(model.have)} of $size", model.note).filter { it.isNotEmpty() }.joinToString(" · "), color = Tokens.text2, style = Type.s13.tabular())
                Text("You can use the app meanwhile, or close it: the download goes on.", color = Tokens.text2, style = Type.s13)
                PillButton("Cancel", tutor.model::cancelDownload, Modifier.padding(top = 8.dp))
            }
            else -> About("Checking the download", "A few seconds, to be sure that it arrived whole.")
        }
    }
}

// ---------------------------------------------------------------- messages

@Composable
private fun Typed(text: String) = Box(Modifier.fillMaxWidth().padding(start = 48.dp), Alignment.CenterEnd) {
    Text(text, Modifier.background(Tokens.surface3, RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)).padding(horizontal = 12.dp, vertical = 8.dp))
}

@Composable
private fun Answer(message: Message, tutor: Tutor, onOpen: (String) -> Unit, modifier: Modifier) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
    val (waiting, done) = message.entries.partition { it.hold != null }
    if (message.entries.isNotEmpty()) message.said?.let { Text(it) }
    if (done.isNotEmpty()) {
        Label(message.label)
        Rows(done) { entry ->
            val line = tutor.describe(entry)
            val button = if (!entry.takenBack) "Undo" else if (entry.isDone) "Tick off" else if (entry.isMove) "Move again" else if (entry.isChange) "Change again" else if (entry.isDelete) "Delete again" else "Add back"
            EntryRow(line.title, if (entry.takenBack) "Taken back" else line.detail, crossed = entry.takenBack) {
                PillButton(button, { tutor.toggle(entry) }, small = true, label = "$button ${line.title}")
            }
        }
    }
    for ((i, entry) in waiting.withIndex()) {
        Label(entry.hold.orEmpty(), Modifier.padding(top = if (i > 0 || done.isNotEmpty()) 8.dp else 0.dp))
        Waiting(entry, tutor.describe(entry), tutor, onOpen)
    }
    if (message.entries.isEmpty()) message.said?.let { Text(it) }
    message.detail?.let { Disclosure("Details") { SelectionContainer { Text(it, color = Tokens.text3, style = Type.s12) } } }
    message.found?.let { Found(it, onOpen) }
}

/** Not saved yet: one row to confirm, one for each food it could be, or one with the number that is missing. */
@Composable
private fun Waiting(entry: Entry, line: Line, tutor: Tutor, onOpen: (String) -> Unit) {
    val add = if (entry.isCopy) "Copy" else if (entry.isMove) "Move" else if (entry.isChange) "Change" else if (entry.isDelete) "Delete" else if (entry.isDone) "Tick off" else "Add"
    @Composable fun Add(name: String, onClick: () -> Unit) = PillButton(add, onClick, small = true, label = "$add $name")
    val options = entry.options
    val unit = entry.need
    when {
        options?.isEmpty() == true -> Rows(listOf(line)) {
            EntryRow(line.title, "Add it to your foods in Refeições, then tell me again") { PillButton("Open", { onOpen("meals") }, small = true, label = "Open Refeições") }
        }
        options != null -> Rows(options) { option -> EntryRow(option.name, option.detail) { Add(option.name) { tutor.add(entry, option) } } }
        unit != null -> Rows(listOf(line)) {
            val number = rememberTextFieldState()
            var wrong by rememberSaveable { mutableStateOf(false) }
            val touches = remember { MutableInteractionSource() }
            val focused by touches.collectIsFocusedAsState()
            fun fill() { wrong = !tutor.add(entry, "${number.text}") }
            EntryRow(line.title, line.detail) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BareInput(
                        number, unit, Modifier.width(64.dp).clip(Tokens.radiusSm).background(Tokens.inputBg).border(1.dp, if (wrong) Tokens.danger else if (focused) Tokens.bright else Tokens.borderInput, Tokens.radiusSm),
                        keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), onAction = { fill() }, touches = touches,
                        inner = Modifier.heightIn(min = TOUCH).padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                    Text(unit, color = Tokens.text2, style = Type.s13)
                    Add(line.title, ::fill)
                }
            }
        }
        else -> Rows(listOf(line)) { EntryRow(line.title, line.detail) { Add(line.title) { tutor.add(entry) } } }
    }
}

@Composable
private fun Found(found: LookUp, onOpen: (String) -> Unit) {
    val page = when (found.page) { "uni" -> "Uni"; "workouts" -> "Workouts"; "meals" -> "Refeições"; else -> "Today" }
    Label(found.title)
    if (found.rows.isEmpty()) Text(found.empty) else Rows(found.rows) { EntryRow(it.title, it.detail) }
    TextLink("Open $page", Tokens.accent) { onOpen(found.page) }
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = Tokens.text3, style = Type.s12)

/** A dark inset with a line between its rows. */
@Composable
private fun <T> Rows(items: List<T>, row: @Composable (T) -> Unit) = Column(Modifier.fillMaxWidth().clip(Tokens.radiusSm).background(Tokens.well)) {
    items.forEachIndexed { i, item ->
        if (i > 0) HorizontalDivider(color = Tokens.border)
        row(item)
    }
}

@Composable
private fun EntryRow(title: String, detail: String, crossed: Boolean = false, end: @Composable () -> Unit = {}) =
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 12.dp, top = 8.dp, end = 8.dp, bottom = 8.dp), Alignment.CenterStart) {
        Ends({
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(title, color = if (crossed) Tokens.text3 else Tokens.text1, style = Type.s14.copy(lineHeight = Type.s14.fontSize * 1.35, textDecoration = if (crossed) TextDecoration.LineThrough else null))
                if (detail.isNotEmpty()) Text(detail, color = Tokens.text2, style = Type.s12.tabular().copy(lineHeight = Type.s12.fontSize * 1.35))
            }
        }, end, centered = true, wraps = true, lineGap = 4.dp)
    }
