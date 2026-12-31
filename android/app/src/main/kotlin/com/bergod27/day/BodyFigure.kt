package com.bergod27.day

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bergod27.day.core.Muscle
import com.bergod27.day.core.Side

// The body from modules/workouts/workouts.js, 60 wide and 124 high. The parts at the side are the
// left ones; the right ones mirror them.

private class Part(val muscle: Muscle?, val path: Path)

private fun shape(data: String) = PathParser().parsePathString(data).toPath()
private fun oval(x: Float, y: Float, rx: Float, ry: Float, turned: Float = 0f) = Path().apply {
    addOval(Rect(-rx, -ry, rx, ry))
    transform(Matrix().apply { translate(x, y); rotateZ(turned) })
}

private val ARMS = listOf(oval(14.6f, 38.6f, 3.4f, 7f, 9f), oval(11.6f, 53.6f, 2.9f, 7.2f, 11f), oval(10.2f, 63.6f, 2.5f, 2.5f))
private val SHOULDER = Part(Muscle.SHOULDERS, oval(17.4f, 27.2f, 4.8f, 5.4f))
private val HEAD = Part(null, oval(30f, 9f, 6.2f, 7.2f))

private val SIDES = mapOf(
    Side.FRONT to listOf(
        SHOULDER,
        Part(Muscle.CHEST, shape("M29.3 23.4c-4.8-.3-8.1 1.3-8.7 5.7l.4 6.5c2.4 2.6 6.2 2.8 8.3 1.2z")),
        Part(Muscle.BICEPS, ARMS[0]), Part(Muscle.FOREARMS, ARMS[1]), Part(null, ARMS[2]),
        Part(Muscle.CORE, shape("M21.3 40.2l1.8.6.6 18-1.1-.4c-1.2-5.8-1.6-12.4-1.3-18.2z")),
        Part(Muscle.QUADS, shape("M22.2 67.2h7.2L29 91.5c-1.6 2.1-4.4 2.1-5.8.1-1.8-7.6-2-16.6-1-24.4z")),
        Part(null, oval(26.2f, 96f, 2.4f, 2.4f)),
        Part(Muscle.CALVES, shape("M23.6 99.5c-1 5.5-.2 11.5 1.2 16h2.6c1.2-4.5 1.6-10.5 1.2-16z")),
        Part(null, oval(25.8f, 119.2f, 3.2f, 1.9f)),
    ),
    Side.BACK to listOf(
        SHOULDER,
        Part(Muscle.BACK, shape("M20.8 28.6l8.5 3v19.8c-3.5-1-6.3-4.8-7.3-9.8z")),
        Part(Muscle.TRICEPS, ARMS[0]), Part(Muscle.FOREARMS, ARMS[1]), Part(null, ARMS[2]),
        Part(Muscle.GLUTES, shape("M22.6 60.4h6.8v9.8c-2.6 2-6 1.2-7-2z")),
        Part(Muscle.HAMSTRINGS, shape("M22.6 71.4c1.6 1.8 5.2 2 6.7.6L29 91.5c-1.6 2.1-4.4 2.1-5.8.1-1.6-7-1.6-13.8-.6-20.2z")),
        Part(null, oval(26.2f, 95.8f, 2.3f, 2.3f)),
        Part(Muscle.CALVES, shape("M23.2 98.4c-1.6 5.2-.2 11.2 1.6 15.2h2.8c1.6-4.2 2-10.2 1-15.2z")),
        Part(null, oval(26f, 118.6f, 3f, 2.4f)),
    ),
)

private val MIDDLE = mapOf(
    Side.FRONT to listOf(
        HEAD, Part(null, shape("M29.2 15h1.6a2 2 0 0 1 2 2v2.4a2 2 0 0 1-2 2h-1.6a2 2 0 0 1-2-2V17a2 2 0 0 1 2-2z")),
        Part(Muscle.CORE, shape("M23.6 40.4c2.4-1.2 10.4-1.2 12.8 0l-.6 19.2c-2 2.8-9.6 2.8-11.6 0z")),
        Part(null, shape("M24 61.6c2.6 2.2 9.4 2.2 12 0l1.6 4.8H22.4z")),
    ),
    Side.BACK to listOf(
        HEAD, Part(null, shape("M29.2 15h1.6a2 2 0 0 1 2 2v1a2 2 0 0 1-2 2h-1.6a2 2 0 0 1-2-2v-1a2 2 0 0 1 2-2z")),
        Part(Muscle.BACK, shape("M24.4 19.6h11.2l4.6 6.2-10.2 4.8-10.2-4.8z")),
        Part(Muscle.BACK, shape("M23.4 50.8c2.6 2.6 10.6 2.6 13.2 0v8.6H23.4z")),
    ),
)

private fun DrawScope.body(side: Side, color: (Muscle?) -> Color) {
    val parts = SIDES.getValue(side)
    for (part in parts) drawPath(part.path, color(part.muscle))
    scale(-1f, 1f, Offset(30f, 0f)) { for (part in parts) drawPath(part.path, color(part.muscle)) }
    for (part in MIDDLE.getValue(side)) drawPath(part.path, color(part.muscle))
}

/** A body from one side. [levels] says how strongly each muscle is coloured, from 1 to 4. */
@Composable
fun BodyFigure(side: Side, levels: Map<Muscle, Int>, modifier: Modifier = Modifier) {
    Canvas(modifier.aspectRatio(60f / 124)) {
        scale(size.width / 60, Offset.Zero) { body(side) { muscle -> levels[muscle]?.let { Tokens.heat[it - 1] } ?: Tokens.surface4 } }
    }
}

private val UPPER_BODY = Rect(3f, 15f, 57f, 69f)
private val LEGS = Rect(7f, 58f, 53f, 124f)
private val LEG_MUSCLES = setOf(Muscle.QUADS, Muscle.HAMSTRINGS, Muscle.GLUTES, Muscle.CALVES)

/** A small picture of where a muscle is. Its name is always written next to it. */
@Composable
fun MuscleThumb(muscle: Muscle, size: Dp = 40.dp) {
    val small = size < 40.dp
    Box(Modifier.size(size).background(Tokens.well, if (small) Tokens.radiusXs else Tokens.radiusSm), Alignment.Center) {
        val side = muscle.side
        if (side == null) Icon(if (muscle == Muscle.CARDIO) Icon.HEART else Icon.WORKOUTS, size = if (small) 14.dp else 16.dp, color = Tokens.text2)
        else Canvas(Modifier.fillMaxSize().padding(if (small) 2.dp else 3.dp)) {
            val part = if (muscle in LEG_MUSCLES) LEGS else UPPER_BODY
            val factor = minOf(this.size.width / part.width, this.size.height / part.height)
            clipRect {
                withTransform({
                    translate((this@Canvas.size.width - part.width * factor) / 2, (this@Canvas.size.height - part.height * factor) / 2)
                    scale(factor, factor, Offset.Zero)
                    translate(-part.left, -part.top)
                }) { body(side) { if (it == muscle) Tokens.bright else Tokens.surface4 } }
            }
        }
    }
}
