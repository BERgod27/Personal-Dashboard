package com.bergod27.day

import android.os.Build
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bergod27.day.core.Category

/** The "smoked glass" look. Names and values are those of css/tokens.css. */
object Tokens {
    val page = Color(0xFF0B0B0B)
    val surface1 = Color(0xFF1B1C20)
    val surface2 = Color(0xFF2A2B30)
    val surface3 = Color(0xFF36373D)
    val surface4 = Color(0xFF47484F)
    val event = Color(88, 85, 82, 209)
    val eventMeta = Color(0xFFDCDCE0)
    val well = Color(6, 7, 9, 117)
    val inputBg = Color(8, 9, 12, 92)
    val fill1 = Color.White.copy(alpha = 0.05f)
    val fill2 = Color.White.copy(alpha = 0.10f)
    val fill3 = Color.White.copy(alpha = 0.18f)
    val glass = Color(31, 32, 35, 168)

    /** Bars that content scrolls under, see [frosted]. */
    val glassBar = Color(24, 25, 28, 219)
    val glassBarSolid = Color(0xFF1B1C20)
    val glassBorder = Color.White.copy(alpha = 0.10f)
    val borderSubtle = Color.White.copy(alpha = 0.05f)
    val border = Color.White.copy(alpha = 0.08f)
    val borderStrong = Color.White.copy(alpha = 0.12f)
    val borderInput = Color.White.copy(alpha = 0.36f)

    val text1 = Color(0xFFF5F5F7)
    val text2 = Color(0xFFC4C4CA)
    val text3 = Color(0xFFA8A8AE)
    val textOnPage = Color(0xFFDEDEE2)
    val iconMuted = Color(0xFF9A9AA0)

    /** Lime: only for what is current (today, now, the day's calories) and for primary buttons. */
    val accent = Color(0xFFCDF24B)
    val onAccent = Color(0xFF171B06)
    val bright = Color(0xFFE5E5EA)
    val barFill = Color(0xFFC9C9CE)

    val success = Color(0xFF6CB88F)
    val successSoft = Color(108, 184, 143, 36)
    val onSuccess = Color(0xFF10130F)
    val warning = Color(0xFFD6B36A)
    val warningSoft = Color(214, 179, 106, 36)
    val warningBorder = Color(214, 179, 106, 77)
    val danger = Color(0xFFF08C84)
    val dangerBorder = Color(240, 140, 132, 77)
    val dangerSoft = Color(240, 140, 132, 31)
    val dangerFill = Color(0xFFB5524B)

    /** For small text that sits straight on the backdrop. */
    val dangerOnPage = Color(0xFFFFC4BE)
    val warningOnPage = Color(0xFFF3DCA6)

    /** One for each course on the Uni page, for dots and thin bars. */
    val courses = listOf(0xFF7F95BD, 0xFF74A28A, 0xFFC09D63, 0xFFC38772, 0xFFA78CBB, 0xFF6FA5A8, 0xFF8E91C8, 0xFFBB8197).map(::Color)

    /** From little to much, on the training calendar and the drawings of a body. */
    val heat = listOf(0xFF6A6B71, 0xFF898A90, 0xFFACACB2, 0xFFCFCFD4).map(::Color)

    val radiusXs = RoundedCornerShape(6.dp)
    val radiusSm = RoundedCornerShape(12.dp)
    val radius = RoundedCornerShape(20.dp)
    val pill = RoundedCornerShape(percent = 50)
}

val Category.color: Color
    get() = when (this) {
        Category.UNI -> Color(0xFF8F9BC9)
        Category.WORKOUT -> Color(0xFF7FB497)
        Category.MEAL -> Color(0xFFD9B58A)
        Category.PERSONAL -> Color(0xFFB79AC4)
    }

/** How things come to rest, --ease-out of css/tokens.css. */
val EASE_OUT = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/** Text styles, by their size on the web. Large sizes are set tighter, as in css/app.css. */
object Type {
    /** Inter's letters change a little with size; a browser does that by itself, Android has to be told. */
    @OptIn(ExperimentalTextApi::class)
    private fun inter(size: Int) = FontFamily(listOf(400, 500, 600, 700).map { weight ->
        Font(
            R.font.inter, FontWeight(weight),
            variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.Setting("opsz", size.coerceIn(14, 32).toFloat())),
        )
    })

    private fun style(size: Int, weight: FontWeight, lineHeight: Double, tracking: Double = 0.0) = TextStyle(
        fontFamily = inter(size), fontSize = size.sp, fontWeight = weight, letterSpacing = tracking.em, lineHeight = (size * lineHeight).sp,
        // The full line height for single lines too, like a browser. Android would cut it to the letters.
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )

    val s12 = style(12, FontWeight.Normal, 1.5)
    val s13 = style(13, FontWeight.Normal, 1.5)
    val s14 = style(14, FontWeight.Normal, 1.5)
    val s16 = style(16, FontWeight.Normal, 1.25)
    val h16 = style(16, FontWeight.SemiBold, 1.25, -0.01)
    val h18 = style(18, FontWeight.SemiBold, 1.25, -0.01)
    val h20 = style(20, FontWeight.SemiBold, 1.25, -0.02)
    val h24 = style(24, FontWeight.SemiBold, 1.25, -0.02)
    val h28 = style(28, FontWeight.Bold, 1.1, -0.02)
    val h48 = style(48, FontWeight.Bold, 1.0, -0.035)
}

fun TextStyle.medium() = copy(fontWeight = FontWeight.Medium)
fun TextStyle.semibold() = copy(fontWeight = FontWeight.SemiBold)

/** Digits of one width, so times line up and counts don't jump. */
fun TextStyle.tabular() = copy(fontFeatureSettings = "tnum")

fun Modifier.glass(shape: Shape = Tokens.radius, fill: Color = Tokens.glass, border: Color = Tokens.glassBorder): Modifier =
    background(fill, shape).border(1.dp, border, shape)

/** One row of a glass card that is cut into rows, so that only those on screen have to be there. */
fun Modifier.glassPart(first: Boolean = false, last: Boolean = false): Modifier {
    val top = if (first) 20.dp else 0.dp
    val bottom = if (last) 20.dp else 0.dp
    return clip(RoundedCornerShape(top, top, bottom, bottom)).background(Tokens.glass).drawWithContent {
        drawContent()
        // The edge of a card that goes on above and below, where nothing of it shows.
        val line = 1.dp.toPx()
        val round = 20.dp.toPx()
        val above = if (first) 0f else 2 * round
        val below = if (last) 0f else 2 * round
        drawRoundRect(
            Tokens.glassBorder, Offset(line / 2, line / 2 - above), Size(size.width - line, size.height + above + below - line),
            CornerRadius(round - line / 2), Stroke(line),
        )
    }
}

/** Keeps a live picture of the page in [layer], for the bars over it. */
fun Modifier.recordedIn(layer: GraphicsLayer): Modifier = drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    drawLayer(layer)
}

/** The bars' glass: the [page] behind it, blurred. Android can blur since version 12; before that the bar is solid. */
@Composable
fun Modifier.frosted(page: GraphicsLayer, shape: Shape = RectangleShape): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return background(Tokens.glassBarSolid, shape)
    val blurred = rememberGraphicsLayer()
    var corner by remember { mutableStateOf(Offset.Zero) }
    return onPlaced { corner = it.positionInRoot() }.clip(shape).drawBehind {
        val radius = 50.dp.toPx()   // what a browser calls blur(30px)
        blurred.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
        blurred.record {
            drawRect(Tokens.page)
            translate(-corner.x, -corner.y) { drawLayer(page) }
        }
        drawLayer(blurred)
        drawRect(Tokens.glassBar)
    }
}

/** How much larger the font size setting makes small text. Not the same as fontScale: Android makes large text grow less. */
val fontZoom: Float @Composable get() = with(LocalDensity.current) { 12.sp.toPx() / 12.dp.toPx() }

/** Large letters: texts take more lines then, instead of being cut off. */
val largeText: Boolean @Composable get() = fontZoom > 1.1f

/** For places without the room to grow all the way with the phone's font size setting, such as the tab bar. */
@Composable
fun FontScaleAtMost(max: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides if (density.fontScale > max) Density(density.density, max) else density, content)
}

/** Makes everything in [content] larger with the font size setting, the spaces as much as the text. */
@Composable
fun ZoomWithFont(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density * fontZoom, fontScale = 1f), content)
}

/** Material's own calendar and clock, in the app's letters. */
private val MATERIAL_TYPE = Typography().run {
    fun TextStyle.ours() = copy(fontFamily = Type.s14.fontFamily)
    copy(displayLarge = displayLarge.ours(), headlineLarge = headlineLarge.ours(), bodyLarge = bodyLarge.ours(), labelLarge = labelLarge.ours())
}

@Composable
fun DayTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = Tokens.accent, onPrimary = Tokens.onAccent, primaryContainer = Tokens.fill3, onPrimaryContainer = Tokens.text1,
        secondary = Tokens.bright, onSecondary = Tokens.surface1, secondaryContainer = Tokens.fill3, onSecondaryContainer = Tokens.text1,
        tertiaryContainer = Tokens.fill3, onTertiaryContainer = Tokens.text1,
        background = Tokens.page, onBackground = Tokens.text1, surface = Tokens.surface1, onSurface = Tokens.text1,
        surfaceVariant = Tokens.surface2, onSurfaceVariant = Tokens.text2, surfaceTint = Color.Transparent,
        surfaceContainerLow = Tokens.surface1, surfaceContainer = Tokens.surface2, surfaceContainerHigh = Tokens.surface1,
        surfaceContainerHighest = Tokens.surface2, outline = Tokens.borderInput, outlineVariant = Tokens.border, error = Tokens.danger,
    )
    MaterialTheme(colorScheme = colors, typography = MATERIAL_TYPE) {
        CompositionLocalProvider(
            LocalContentColor provides Tokens.text1,
            LocalTextStyle provides Type.s14,
            LocalTextSelectionColors provides TextSelectionColors(handleColor = Tokens.bright, backgroundColor = Tokens.fill3),
        ) {
            Box(Modifier.fillMaxSize().background(Tokens.page)) {
                // The picture is a blur itself, so stretching it to the screen shows nothing odd.
                Image(painterResource(R.drawable.backdrop), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                content()
            }
        }
    }
}
