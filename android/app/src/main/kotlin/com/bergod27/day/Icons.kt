package com.bergod27.day

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Lucide icons (lucide.dev, ISC licence), the same drawings as in index.html, on a 24 by 24 grid. */
enum class Icon(data: String) {
    CALENDAR("M8 2v3M16 2v3$PAGE"),
    TODAY("M8 2v3M16 2v3${PAGE}M8 13h.01M12 13h.01M16 13h.01M8 17h.01M12 17h.01"),
    UNI("M21.42 10.922a1 1 0 0 0-.019-1.838L12.83 5.18a2 2 0 0 0-1.66 0L2.6 9.08a1 1 0 0 0 0 1.832l8.57 3.908a2 2 0 0 0 1.66 0zM22 10v6M6 12.5V16a6 3 0 0 0 12 0v-3.5"),
    WORKOUTS("M17.596 12.768a2 2 0 1 0 2.829-2.829l-1.768-1.767a2 2 0 0 0 2.828-2.829l-2.828-2.828a2 2 0 0 0-2.829 2.828l-1.767-1.768a2 2 0 1 0-2.829 2.829zM2.5 21.5l1.4-1.4M20.1 3.9l1.4-1.4M5.343 21.485a2 2 0 1 0 2.829-2.828l1.767 1.768a2 2 0 1 0 2.829-2.829l-6.364-6.364a2 2 0 1 0-2.829 2.829l1.768 1.767a2 2 0 0 0-2.828 2.829zM9.6 14.4l4.8-4.8"),
    MEALS("M3 2v7c0 1.1.9 2 2 2h4a2 2 0 0 0 2-2V2M7 2v20M21 15V2a5 5 0 0 0-5 5v6c0 1.1.9 2 2 2h3ZM21 15v7"),
    NEWS("M15 18h-5M18 14h-8M4 22h16a2 2 0 0 0 2-2V4a2 2 0 0 0-2-2H8a2 2 0 0 0-2 2v16a2 2 0 0 1-4 0v-9a2 2 0 0 1 2-2h2M11 6h6a1 1 0 0 1 1 1v2a1 1 0 0 1-1 1h-6a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1z"),
    USER("${CIRCLE}M12 7a3 3 0 1 0 0 6 3 3 0 1 0 0-6M7 20.662V19a2 2 0 0 1 2-2h6a2 2 0 0 1 2 2v1.662"),
    SIGN_OUT("M16 17l5-5-5-5M21 12H9M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"),
    DEVICES("M18 8V6a2 2 0 0 0-2-2H4a2 2 0 0 0-2 2v7a2 2 0 0 0 2 2h8M10 19v-3.96 3.15M7 19h5M18 12h2a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2h-2a2 2 0 0 1-2-2v-6a2 2 0 0 1 2-2z"),
    WEBSITE("M7 7h10v10M7 17L17 7"),
    BACK("M15 18l-6-6 6-6"),
    FORWARD("M9 18l6-6-6-6"),
    DOWN("M6 9l6 6 6-6"),
    PLUS("M5 12h14M12 5v14"),
    CHECK("M20 6L9 17l-5-5"),
    CLEAR("M18 6L6 18M6 6l12 12"),
    INFO("${CIRCLE}M12 16v-4M12 8h.01"),
    ALERT("${CIRCLE}M12 8v4M12 16h.01"),
    WARNING("M21.73 18l-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3M12 9v4M12 17h.01"),
    TASKS("M13 5h8M13 12h8M13 19h8M3 17l2 2 4-4M3 7l2 2 4-4");

    internal val path: Path by lazy { PathParser().parsePathString(data).toPath() }
}

private const val PAGE = "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2zM3 9h18"
private const val CIRCLE = "M12 2a10 10 0 1 0 0 20 10 10 0 1 0 0-20"

/** Drawn with a 1.5dp line at every size, like the web app. Whatever holds it names it for TalkBack. */
@Composable
fun Icon(icon: Icon, modifier: Modifier = Modifier, size: Dp = 16.dp, color: Color = LocalContentColor.current, stroke: Dp = 1.5.dp) {
    Canvas(modifier.size(size)) {
        val factor = this.size.width / 24f
        scale(factor, Offset.Zero) {
            drawPath(icon.path, color, style = Stroke(stroke.toPx() / factor, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
