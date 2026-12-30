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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bergod27.day.core.Category

/** The smallest thing a finger should have to hit. */
val TOUCH = 44.dp

enum class ButtonKind(val fill: Color, val border: Color, val text: Color) {
    PLAIN(Tokens.fill2, Tokens.borderStrong, Tokens.text1),
    PRIMARY(Tokens.accent, Color.Transparent, Tokens.onAccent),
    QUIET(Color.Transparent, Color.Transparent, Tokens.text1),
    DANGER(Color.Transparent, Color.Transparent, Tokens.danger),
    DANGER_SOLID(Tokens.dangerFill, Tokens.dangerFill, Color.White),
}

@Composable
fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, kind: ButtonKind = ButtonKind.PLAIN, enabled: Boolean = true, small: Boolean = false, label: String? = null) {
    Box(
        modifier.alpha(if (enabled) 1f else 0.5f).clip(Tokens.pill).background(kind.fill).border(1.dp, kind.border, Tokens.pill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            // Android stretches the touch area of a small one to 48dp by itself.
            .defaultMinSize(minHeight = if (small) 36.dp else TOUCH).padding(horizontal = if (small) 10.dp else 16.dp, vertical = 6.dp)
            .then(if (label == null) Modifier else Modifier.clearAndSetSemantics { contentDescription = label }),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = kind.text, style = (if (small) Type.s12 else Type.s13).run { if (kind == ButtonKind.PRIMARY) semibold() else medium() }, maxLines = 1, softWrap = false)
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

@Composable
fun IconButton(icon: Icon, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Tokens.text1) {
    Box(
        modifier.size(TOUCH).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, color = color) }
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

@Composable
fun MetaText(text: String) = Text(text, color = Tokens.text2, style = Type.s13.tabular())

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
            state, label, modifier.fieldBox(focused), placeholder, lines, keyboard, onAction, secret, enabled, touches,
            Modifier.heightIn(min = TOUCH).padding(horizontal = 10.dp, vertical = 10.dp),
        )
    }
}

/** The text field itself, without a box. */
@Composable
fun BareInput(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    lines: Int = 1,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    onAction: KeyboardActionHandler? = null,
    secret: Boolean = false,
    enabled: Boolean = true,
    touches: MutableInteractionSource = remember { MutableInteractionSource() },
    inner: Modifier = Modifier,
) {
    val style = Type.s14.copy(color = Tokens.text1)
    val cursor = SolidColor(Tokens.accent)
    val named = modifier.semantics { contentDescription = label }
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
            state, named, enabled, textStyle = style, keyboardOptions = keyboard, onKeyboardAction = onAction,
            lineLimits = if (lines == 1) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(minHeightInLines = lines),
            interactionSource = touches, cursorBrush = cursor, decorator = decorator,
        )
    }
}
