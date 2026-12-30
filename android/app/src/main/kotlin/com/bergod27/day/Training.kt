package com.bergod27.day

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.bergod27.day.core.Draft
import com.bergod27.day.core.stopwatch
import java.time.Duration
import java.time.Instant
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The workout in progress and the rest after a set, on every page of the app. [keep] saves the workout on this phone. */
@Stable
class Training(workout: Draft?, private val keep: (Draft?) -> Unit) {
    var draft by mutableStateOf(workout)
        private set
    var rest by mutableStateOf<Rest?>(null)

    fun start(new: Draft) = set(new)
    fun edit(change: (Draft) -> Draft) { draft?.let { set(change(it)) } }

    fun end() {
        set(null)
        rest = null
    }

    private fun set(new: Draft?) {
        draft = new
        keep(new)
    }
}

/** A rest of [seconds] in all, for as long as the bar is full. */
class Rest(val exercise: String, val end: Instant, val seconds: Int) {
    /** Seconds still to go. */
    fun left(now: Instant): Float = Duration.between(now, end).toMillis() / 1000f
    fun longer() = Rest(exercise, end.plusSeconds(15), seconds + 15)
    fun shorter() = Rest(exercise, end.minusSeconds(15), seconds)
}

/** What the rest bar adds to the room under a page. */
val REST_BAR_ROOM = 84.dp

/** Counts the rest down over the tab bar, and says when it is over. */
@Composable
fun RestBar(training: Training, clock: () -> Instant, page: GraphicsLayer) {
    val context = LocalContext.current
    val toasts = LocalToasts.current
    val scope = rememberCoroutineScope()   // the chime goes on after the bar is gone
    val rest = training.rest ?: return
    LaunchedEffect(rest) {
        while (rest.left(clock()) > 0) delay((rest.left(clock()) * 1000).toLong().coerceIn(1, 1000))
        training.rest = null
        if (rest.left(clock()) > -5) scope.launch { ring(context) }   // not when the phone was away for longer than that
        toasts.show("Rest over · next set")
    }
    val left by produceState(rest.left(clock()), rest) {
        while (true) {
            value = rest.left(clock()).coerceAtLeast(0f)
            delay(50)
        }
    }
    val shape = Tokens.radius
    Column(
        Modifier.windowInsetsPadding(freeArea.only(WindowInsetsSides.Horizontal)).padding(horizontal = 12.dp).widthIn(max = 520.dp).fillMaxWidth()
            .frosted(page, shape).border(1.dp, Tokens.glassBorder, shape).keepScreenOn(),
    ) {
        Box(Modifier.fillMaxWidth().height(4.dp).background(Tokens.fill2).drawBehind { drawRect(Tokens.barFill, size = size.copy(width = size.width * min(1f, left / rest.seconds))) })
        Row(Modifier.padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Icon(Icon.TIMER, color = Tokens.text2)
            Column(Modifier.weight(1f)) {
                OneLine("Rest · ${rest.exercise}", Tokens.text3, Type.s12.copy(lineHeight = Type.s12.fontSize * 1.25))
                RestClock { left.roundToInt() }
            }
            FontScaleAtMost(1.3f) {
                PillButton("−15", { training.rest = rest.shorter() }, label = "15 seconds less")
                PillButton("+15", { training.rest = rest.longer() }, label = "15 seconds more")
                PillButton("Skip", { training.rest = null }, kind = ButtonKind.PRIMARY)
            }
        }
    }
}

/** On its own, so that only this is drawn again every second. */
@Composable
private fun RestClock(seconds: () -> Int) = Text(stopwatch(seconds()), style = Type.h20.tabular())

/** Two buzzes and two notes, over any music that is playing. */
private suspend fun ring(context: Context) {
    val buzz = VibrationEffect.createWaveform(longArrayOf(0, 180, 80, 180), -1)
    val vibrator = context.getSystemService(Vibrator::class.java)
    // As an alarm, or Android takes it for the feedback of a tap, which can be off.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) vibrator.vibrate(buzz, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM)) else vibrator.vibrate(buzz)
    try {
        val player = AudioTrack.Builder().setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(CHIME.size * 2)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).build()
        try {
            player.write(CHIME, 0, CHIME.size)
            player.play()
            delay(CHIME.size * 1000L / RATE + 100)
        } finally {
            player.release()
        }
    } catch (_: RuntimeException) {
        // No sound to be had right now. The buzz and the message are there too.
    }
}

private const val RATE = 44_100

/** G, then the C above it. Each is there at once and fades out. */
private val CHIME by lazy {
    fun note(pitch: Int, time: Double) = if (time < 0) 0.0 else sin(2 * PI * pitch * time) * min(time / 0.02, exp((0.02 - time) * 27))
    ShortArray((0.54 * RATE).toInt()) { i -> (0.18 * Short.MAX_VALUE * (note(784, i / RATE.toDouble()) + note(1046, i / RATE.toDouble() - 0.22))).toInt().toShort() }
}
