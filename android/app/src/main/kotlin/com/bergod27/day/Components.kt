package com.bergod27.day

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.relocation.BringIntoViewModifierNode
import androidx.compose.ui.relocation.bringIntoView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bergod27.day.core.Category
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** The smallest thing a finger should have to hit. */
val TOUCH = 44.dp

enum class ButtonKind(val fill: Color, val border: Color, val text: Color) {
    PLAIN(Tokens.fill2, Tokens.borderStrong, Tokens.text1),
    PRIMARY(Tokens.accent, Color.Transparent, Tokens.onAccent),
    QUIET(Color.Transparent, Color.Transparent, Tokens.text1),
    SOFT(Color.Transparent, Color.Transparent, Tokens.text2),
    SOFT_ON_PAGE(Color.Transparent, Color.Transparent, Tokens.textOnPage),
    DANGER(Color.Transparent, Color.Transparent, Tokens.danger),
    DANGER_ON_PAGE(Color.Transparent, Color.Transparent, Tokens.dangerOnPage),
    DANGER_SOLID(Tokens.dangerFill, Tokens.dangerFill, Color.White),
}

@Composable
fun PillButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, kind: ButtonKind = ButtonKind.PLAIN, icon: Icon? = null,
    enabled: Boolean = true, small: Boolean = false, label: String? = null,
) {
    Row(
        modifier.alpha(if (enabled) 1f else 0.5f).clip(Tokens.pill).background(kind.fill).border(1.dp, kind.border, Tokens.pill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            // Android stretches the touch area of a small one to 48dp by itself.
            .defaultMinSize(minHeight = if (small) 36.dp else TOUCH).padding(horizontal = if (small) 10.dp else 16.dp, vertical = 6.dp)
            .then(if (label == null) Modifier else Modifier.clearAndSetSemantics { contentDescription = label }),
        Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, color = if (kind == ButtonKind.PLAIN) Tokens.text2 else kind.text)
        Text(text, color = kind.text, style = (if (small) Type.s12 else Type.s13).run { if (kind == ButtonKind.PRIMARY) semibold() else medium() }, textAlign = TextAlign.Center)
    }
}

/** Shares the width equally, or puts one thing below the other when a large font makes one too wide for its part. */
@Composable
fun SharedRow(gap: Dp = 8.dp, lineGap: Dp = gap, content: @Composable () -> Unit) = Layout(content) { parts, constraints ->
    val width = constraints.maxWidth
    val share = (width - gap.roundToPx() * (parts.size - 1)) / parts.size
    val sideBySide = parts.all { it.maxIntrinsicWidth(Constraints.Infinity) <= share }
    val placed = parts.map { it.measure(Constraints.fixedWidth(if (sideBySide) share else width)) }
    val height = if (sideBySide) placed.maxOf { it.height } else placed.sumOf { it.height } + lineGap.roundToPx() * (parts.size - 1)
    layout(width, height) {
        var at = 0
        for (part in placed) if (sideBySide) { part.placeRelative(at, 0); at += share + gap.roundToPx() } else { part.placeRelative(0, at); at += part.height + lineGap.roundToPx() }
    }
}

/** Two things at the ends of a line, or the second below the first where there is no room for both. [wraps]: the first takes more lines before that. */
@Composable
fun Ends(
    start: @Composable () -> Unit, end: @Composable () -> Unit, modifier: Modifier = Modifier, centered: Boolean = false, wraps: Boolean = false, between: Dp = 12.dp, lineGap: Dp = 12.dp,
) = Layout({ Box { start() }; Box { end() } }, modifier.fillMaxWidth()) { (first, last), constraints ->
    val width = constraints.maxWidth
    val gap = between.roundToPx()
    val lastWidth = last.maxIntrinsicWidth(Constraints.Infinity)
    val firstWidth = if (wraps) first.minIntrinsicWidth(Constraints.Infinity) else first.maxIntrinsicWidth(Constraints.Infinity)
    val sideBySide = firstWidth + gap + lastWidth <= width
    val b = last.measure(Constraints(maxWidth = if (sideBySide) lastWidth else width))
    val a = first.measure(Constraints(maxWidth = if (sideBySide) width - gap - lastWidth else width))
    val below = a.height + lineGap.roundToPx()
    layout(width, if (b.height == 0) a.height else if (sideBySide) maxOf(a.height, b.height) else below + b.height) {
        val high = maxOf(a.height, b.height)
        a.placeRelative(0, if (sideBySide && centered) (high - a.height) / 2 else 0)
        if (sideBySide) b.placeRelative(width - b.width, if (centered) (high - b.height) / 2 else 0) else b.placeRelative(if (wraps) width - b.width else 0, below)
    }
}

/** A card over the page, clear of the screen's edges and of the keyboard. A tap beside it closes it, unless that could lose what was typed. */
@Composable
fun CardDialog(onClose: () -> Unit, maxWidth: Dp = 360.dp, closeOnTapOutside: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onClose, DialogProperties(dismissOnClickOutside = closeOnTapOutside, usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(16.dp).imePadding().widthIn(max = maxWidth).fillMaxWidth().clip(Tokens.radius).background(Tokens.surface1)
                .border(1.dp, Tokens.borderStrong, Tokens.radius),
            content = content,
        )
    }
}

/** A dialog with a title and tiles that scroll, over a line at its [end] that stays. */
@Composable
fun TileDialog(title: String, about: String, onClose: () -> Unit, end: @Composable ColumnScope.() -> Unit, tiles: @Composable ColumnScope.() -> Unit) = CardDialog(onClose, maxWidth = 560.dp, closeOnTapOutside = false) {
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 24.dp), Arrangement.spacedBy(12.dp)) {
        Column(Modifier.padding(horizontal = 8.dp), Arrangement.spacedBy(4.dp)) {
            Text(title, Modifier.semantics { heading() }, style = Type.h20)
            Text(about, color = Tokens.text2, style = Type.s13)
        }
        tiles()
    }
    HorizontalDivider(color = Tokens.border)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp), content = end)
}

@Composable
fun Tile(title: String, about: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Tokens.well, Tokens.radiusSm).padding(16.dp), Arrangement.spacedBy(10.dp)) {
        Text(title, Modifier.semantics { heading() }, style = Type.s14.semibold())
        Text(about, color = Tokens.text2, style = Type.s13)
        content()
    }
}

/** How something went, in words; TalkBack reads it when it changes. */
@Composable
fun StatusText(text: String) { if (text.isNotEmpty()) Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Tokens.text2, style = Type.s13) }

/** Asks before something that can't be taken back. */
@Composable
fun ConfirmDialog(text: String, button: String, onConfirm: () -> Unit, onCancel: () -> Unit, cancel: String = "Cancel") {
    CardDialog(onCancel) {
        Column(Modifier.padding(24.dp), Arrangement.spacedBy(20.dp)) {
            Text(text)
            SharedRow {
                PillButton(cancel, onCancel)
                PillButton(button, onConfirm, kind = ButtonKind.DANGER_SOLID)
            }
        }
    }
}

@Composable
fun IconButton(icon: Icon, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Tokens.text1, size: Dp = 16.dp, enabled: Boolean = true) {
    Box(
        modifier.alpha(if (enabled) 1f else 0.5f).size(TOUCH).clip(CircleShape).clickable(enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, size = size, color = color) }
}

/** A glass card with a title, and something small at the end of the title's line. */
@Composable
fun Panel(title: String, modifier: Modifier = Modifier, meta: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().glass()) {
        FlowRow(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp),
            Arrangement.SpaceBetween, Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, Modifier.semantics { heading() }, style = Type.h18)
            meta()
        }
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), content = content)
    }
}

/** Opens a link in the browser, or does nothing on a phone without one. */
fun UriHandler.open(link: String) = try { openUri(link) } catch (_: IllegalArgumentException) {}

/** Text that is cut off rather than wrapped, unless the letters are large. */
@Composable
fun OneLine(text: String, color: Color, style: TextStyle, modifier: Modifier = Modifier) =
    Text(text, modifier, color = color, style = style, maxLines = if (largeText) 4 else 1, overflow = TextOverflow.Ellipsis)

@Composable
fun MetaText(text: String) = Text(text, color = Tokens.text2, style = Type.s13.tabular())

/** Words that go somewhere, or do something small. */
@Composable
fun TextLink(text: String, color: Color = Tokens.text2, onClick: () -> Unit) {
    Box(Modifier.clip(Tokens.radiusXs).clickable(role = Role.Button, onClick = onClick).heightIn(min = TOUCH), contentAlignment = Alignment.Center) { Text(text, color = color, style = Type.s13) }
}

@Composable
fun Dot(color: Color, size: Dp = 6.dp) = Box(Modifier.size(size).background(color, CircleShape))

@Composable
fun CategoryChip(category: Category) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    Dot(category.color)
    Text(category.label, color = Tokens.text3, style = Type.s12)
}

@Composable
fun SampleTag(color: Color = Tokens.text3, border: Color = Tokens.borderStrong) =
    Text("Example", Modifier.border(1.dp, border, Tokens.radiusXs).padding(horizontal = 5.dp), color = color, style = Type.s12.copy(lineHeight = 16.sp))

@Composable
fun FieldLabel(text: String, color: Color = Tokens.text2) = Text(text, color = color, style = Type.s13.medium())

/** A menu's window, under whatever opened it. */
@Composable
fun Menu(open: Boolean, onClose: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = DropdownMenu(
    open, onClose, modifier, shape = RoundedCornerShape(16.dp), containerColor = Tokens.surface2, border = BorderStroke(1.dp, Tokens.borderStrong), content = content,
)

@Composable
fun MenuItem(icon: Icon, text: String, color: Color = Tokens.text1, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(Tokens.radiusSm).clickable(role = Role.Button, onClick = onClick).heightIn(min = TOUCH).padding(horizontal = 8.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        Icon(icon, color = if (color == Tokens.text1) Tokens.text3 else color)
        Text(text, color = color, style = Type.s13)
    }
}

/** One line that opens to show more. */
@Composable
fun Disclosure(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().clip(Tokens.radiusSm).background(Tokens.fill1)) {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "close" else "open", role = Role.Button) { open = !open }.heightIn(min = TOUCH).padding(horizontal = 12.dp, vertical = 8.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            Icon(if (open) Icon.DOWN else Icon.FORWARD, size = 14.dp, color = Tokens.iconMuted)
            Text(title, color = Tokens.text2, style = Type.s13)
        }
        if (open) Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), Arrangement.spacedBy(10.dp), content = content)
    }
}

/** A checkbox with its text, all of it to tap. */
@Composable
fun CheckRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(Tokens.radiusXs).toggleable(checked, role = Role.Checkbox, onValueChange = onChange).heightIn(min = TOUCH),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Checkbox(checked)
        Text(text)
    }
}

/** A box that looks like an input. [focused] lights its edge. */
fun Modifier.fieldBox(focused: Boolean = false): Modifier = fillMaxWidth().clip(Tokens.radiusSm).background(Tokens.inputBg)
    .border(1.dp, if (focused) Tokens.bright else Tokens.borderInput, Tokens.radiusSm)

/** The text of a field lives in its [state]; read it there. [secret] hides what is typed. */
@Composable
fun TextInput(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
    note: String = "",
    placeholder: String = "",
    lines: Int = 1,
    most: Int = Int.MAX_VALUE,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    onAction: KeyboardActionHandler? = null,
    secret: Boolean = false,
    enabled: Boolean = true,
) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (showLabel) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FieldLabel(label)
            if (note.isNotEmpty()) Text(note, color = Tokens.text3, style = Type.s13)
        }
        BareInput(
            state, label, modifier.fieldBox(focused), placeholder, lines, most, keyboard, onAction, secret, enabled, touches,
            Modifier.heightIn(min = TOUCH).padding(horizontal = 10.dp, vertical = 10.dp),
        )
    }
}

/**
 * A text field without a box, for a [value] that lives elsewhere and can change there too. [fits] says what can be typed.
 * [selectAll]: typing replaces what was in it.
 */
@Composable
fun ValueInput(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    style: TextStyle = Type.s14,
    placeholder: String = "",
    lines: Int = 1,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    fits: (CharSequence) -> Boolean = { true },
    selectAll: Boolean = false,
    centered: Boolean = false,
    touches: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val field = remember { SharedText(value) }
    val change by rememberUpdatedState(onChange)
    SideEffect { field.show(value) }
    LaunchedEffect(field) { snapshotFlow { field.state.text.toString() }.collect { text -> if (field.typed(text)) change(text) } }
    if (selectAll) {
        val focused by touches.collectIsFocusedAsState()
        LaunchedEffect(focused) { if (focused) field.state.edit { selectAll() } }
    }
    val focus = LocalFocusManager.current
    BasicTextField(
        field.state, modifier.semantics { contentDescription = label } then RoomToType(WindowInsets.ime), inputTransformation = { if (!fits(asCharSequence())) revertAllChanges() },
        textStyle = style.copy(color = Tokens.text1, textAlign = if (centered) TextAlign.Center else TextAlign.Start),
        keyboardOptions = keyboard, onKeyboardAction = if (keyboard.imeAction == ImeAction.Done) KeyboardActionHandler { focus.clearFocus() } else null,
        lineLimits = if (lines == 1) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(lines),
        interactionSource = touches, cursorBrush = SolidColor(Tokens.accent),
        decorator = { inner ->
            Box(contentAlignment = if (centered) Alignment.Center else if (lines == 1) Alignment.CenterStart else Alignment.TopStart) {
                if (field.state.text.isEmpty()) {
                    Text(placeholder, Modifier.clearAndSetSemantics {}, color = Tokens.text3, style = if (centered) style.copy(fontWeight = FontWeight.Normal) else style, maxLines = lines, overflow = TextOverflow.Ellipsis)
                }
                inner()
            }
        },
    )
}

/** The text of a field and of what it stands for, which can both change. */
private class SharedText(private var last: String) {
    val state = TextFieldState(last)

    /** The value changed elsewhere. */
    fun show(value: String) {
        if (value == last) return
        last = value
        state.setTextAndPlaceCursorAtEnd(value)
    }

    /** False for a text that came from [show]. */
    fun typed(text: String): Boolean = (text != last).also { last = text }
}

/** The text field itself, without a box. */
@Composable
fun BareInput(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    lines: Int = 1,
    most: Int = Int.MAX_VALUE,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    onAction: KeyboardActionHandler? = null,
    secret: Boolean = false,
    enabled: Boolean = true,
    touches: MutableInteractionSource = remember { MutableInteractionSource() },
    inner: Modifier = Modifier,
    input: InputTransformation? = null,
) {
    val style = Type.s14.copy(color = Tokens.text1)
    val cursor = SolidColor(Tokens.accent)
    val named = modifier.semantics { contentDescription = label } then RoomToType(WindowInsets.ime)
    val decorator = TextFieldDecorator { field ->
        Box(inner, contentAlignment = if (lines == 1) Alignment.CenterStart else Alignment.TopStart) {
            if (state.text.isEmpty()) {
                Text(placeholder, Modifier.clearAndSetSemantics {}, color = Tokens.text3, style = style, maxLines = lines, overflow = TextOverflow.Ellipsis)
            }
            field()
        }
    }
    if (secret) {
        BasicSecureTextField(
            state, named, enabled, textStyle = style, keyboardOptions = keyboard, onKeyboardAction = onAction,
            interactionSource = touches, cursorBrush = cursor, decorator = decorator,
        )
    } else {
        BasicTextField(
            state, named, enabled, inputTransformation = input, textStyle = style, keyboardOptions = keyboard, onKeyboardAction = onAction,
            lineLimits = if (lines == 1 && most == Int.MAX_VALUE) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(lines, most),
            interactionSource = touches, cursorBrush = cursor, decorator = decorator,
        )
    }
}

/** The page keeps the line that is typed in clear of the keyboard. This adds the box around it, and looks again while the keyboard comes up. */
private data class RoomToType(private val keyboard: WindowInsets) : ModifierNodeElement<RoomToTypeNode>() {
    override fun create() = RoomToTypeNode(keyboard)
    override fun update(node: RoomToTypeNode) { node.keyboard = keyboard }
    override fun InspectorInfo.inspectableProperties() { name = "roomToType" }
}

private class RoomToTypeNode(var keyboard: WindowInsets) : Modifier.Node(), BringIntoViewModifierNode, FocusEventModifierNode {
    private var focused = false
    private var look: Job? = null

    override fun onFocusEvent(focusState: FocusState) {
        focused = focusState.hasFocus
        if (!focused) look?.cancel()
    }

    override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) {
        val room = {
            boundsProvider()?.takeIf { isAttached && childCoordinates.isAttached }?.let { line ->
                val around = with(requireDensity()) { 24.dp.toPx() }
                Rect(requireLayoutCoordinates().localPositionOf(childCoordinates, line.topLeft - Offset(0f, around)), Size(line.width, line.height + 2 * around))
            }
        }
        look?.cancel()
        if (!focused) return bringIntoView(room)
        look = coroutineScope.launch {
            var height = -1
            snapshotFlow { keyboard.getBottom(requireDensity()) }.collectLatest {
                val rises = it > height   // on its way down the page stays where it was scrolled to
                height = it
                if (rises) bringIntoView(room)
            }
        }
    }
}
