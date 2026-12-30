package com.bergod27.day

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Short messages over the page, one at a time. What was just removed can be put back from there. */
@Stable
class Toasts {
    internal class Toast(val text: String, val button: String, val undo: (() -> Unit)?)

    internal var shown by mutableStateOf<Toast?>(null)
        private set

    fun show(text: String, button: String = "Undo", undo: (() -> Unit)? = null) { shown = Toast(text, button, undo) }
    fun hide() { shown = null }
}

val LocalToasts = staticCompositionLocalOf<Toasts> { error("Only inside DayScreen") }

@Composable
fun ToastBar(toasts: Toasts, page: GraphicsLayer, modifier: Modifier = Modifier) {
    val toast = toasts.shown ?: return
    val needs = LocalAccessibilityManager.current   // some people have asked Android for more time
    LaunchedEffect(toast) {
        val time = if (toast.undo != null) 7_000L else (toast.text.length * 75L).coerceIn(2_600, 10_000)
        delay(needs?.calculateRecommendedTimeoutMillis(time, containsIcons = false, containsText = true, containsControls = toast.undo != null) ?: time)
        if (toasts.shown == toast) toasts.hide()
    }
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier.frosted(page, shape).border(1.dp, Tokens.glassBorder, shape).heightIn(min = TOUCH).padding(start = 16.dp, end = if (toast.undo == null) 16.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(toast.text, Modifier.weight(1f, fill = false).padding(vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Type.s13)
        toast.undo?.let { undo ->
            Row(Modifier.clip(Tokens.pill).clickable(role = Role.Button) { toasts.hide(); undo() }.heightIn(min = TOUCH).padding(horizontal = 14.dp), Arrangement.Center, Alignment.CenterVertically) {
                Text(toast.button, color = Tokens.accent, style = Type.s13.semibold())
            }
        }
    }
}
