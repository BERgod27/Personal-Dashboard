package com.bergod27.day

import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.app.ApplicationExitInfo
import android.app.DownloadManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.storage.StorageManager
import androidx.core.content.edit
import androidx.core.net.toUri
import com.bergod27.day.core.ModelAnswer
import com.bergod27.day.core.ModelSetup
import com.bergod27.day.core.ModelState
import com.bergod27.day.core.ModelStopped
import com.bergod27.day.core.TutorModel
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One exact version of the model's file, so what was tested is what runs. After an app with another one, the phone downloads that. */
class ModelFile(val url: String, val size: Long, val sha256: String)

private val GEMMA_4_E2B = ModelFile(
    "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/c6a1202a829ddd234650c1adaebfa7215c935c8b/gemma-4-E2B-it.litertlm",
    2_481_831_936, "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415",
)

/** Bytes in words. */
fun gb(bytes: Long): String = if (bytes >= 1e9) "%.1f GB".format(Locale.ROOT, bytes / 1e9) else "${(bytes / 1e6).roundToInt()} MB"

/**
 * Ask tutor's language model on this phone. Android's own download manager gets the file, so that goes on when the app is
 * closed, and waits by itself for Wi-Fi. It is in memory only while the chat is used.
 */
class LocalModel(
    private val context: Context,
    private val scope: CoroutineScope,
    private val file: ModelFile = GEMMA_4_E2B,
    private val lesson: Lesson? = Lesson.of(context),
    private val start: (file: File, cache: File, onGraphics: Boolean, setup: ModelSetup) -> RunningModel = ::Gemma,
) : TutorModel {
    private val shown = MutableStateFlow<ModelState>(ModelState.Unknown)
    override val state: StateFlow<ModelState> = shown
    override val size get() = file.size

    /** All that is done with the model happens here, one thing after the other. */
    private val thread = Executors.newSingleThreadExecutor { Thread(it, "tutor") }.asCoroutineDispatcher()

    // ---------------------------------------------------------------- the file

    private val downloads = context.getSystemService(DownloadManager::class.java)
    private val network = context.getSystemService(ConnectivityManager::class.java)
    private val folder: File? get() = context.getExternalFilesDir(FOLDER)   // the download manager can only write here
    private val cache = File(context.cacheDir, FOLDER)
    private val name = file.sha256.take(8)
    private val part = "$name.litertlm.part"
    private val taught = lesson?.let { "$name-${it.id}.litertlm" }

    /** The model's file, once it is here. */
    @Volatile private var here: File? = null
    private var following: Job? = null

    override fun look() {
        scope.launch(thread) {
            val now = shown.value
            if (now is ModelState.Here || following?.isActive == true) return@launch
            when {
                arrived() != null -> teach()
                download() != null -> follow()
                else -> missing((now as? ModelState.Missing)?.trouble)
            }
        }
    }

    override fun download(anyNetwork: Boolean) {
        scope.launch(thread) {
            if (shown.value !is ModelState.Missing) return@launch
            val folder = folder ?: return@launch missing("The phone’s storage can’t be used right now.")
            folder.listFiles()?.forEach(File::delete)   // an older version, or what an earlier try left behind
            if (freeIn(folder) < file.size + ROOM_TO_RUN) return@launch missing(NO_SPACE)
            val request = DownloadManager.Request(file.url.toUri())
                .setTitle("Ask tutor")
                .setDescription("The model that runs on this phone")
                .setDestinationInExternalFilesDir(context, FOLDER, part)
                .setAllowedOverMetered(anyNetwork)
                .setAllowedOverRoaming(false)
            try {
                downloads.enqueue(request)
            } catch (_: RuntimeException) {
                return@launch missing("Android’s Download Manager is turned off. Turn it on in Settings, Apps.")
            }
            follow()
        }
    }

    override fun cancelDownload() {
        scope.launch(thread) {
            following?.cancelAndJoin()
            download()?.let { downloads.remove(it.id) }   // and the file with it
            missing()
        }
    }

    override fun remove() {
        scope.launch(thread) {
            letGo()
            folder?.deleteRecursively()
            cache.deleteRecursively()
            missing()
        }
    }

    /** What came from the network, whatever it has been taught since. */
    private fun arrived() = folder?.listFiles()?.firstOrNull { it.name.startsWith(name) && it.name.endsWith(".litertlm") && it.length() >= file.size }

    /** Lets the model learn what this app has for it. When that fails, it goes on as it was. */
    private fun teach() {
        val now = arrived() ?: return missing()
        here = now
        if (lesson != null && !(now.name == taught && now.length() == lesson.size) && freeIn(now.parentFile!!) > lesson.size - now.length()) {
            shown.value = ModelState.Checking
            val to = File(now.parentFile, taught!!)
            cache.deleteRecursively()   // that was worked out from the file as it was
            try {
                lesson.teach(now, file.size)
                if (now.renameTo(to)) here = to
            } catch (_: IOException) { }   // no space: the header still is the old one
        }
        shown.value = ModelState.Here()
    }

    private class Download(val id: Long, val status: Int, val reason: Int, val have: Long)

    /** The only one this app ever asks for; Android remembers it. */
    private fun download(): Download? = downloads.query(DownloadManager.Query())?.use { row ->
        fun column(name: String) = row.getLong(row.getColumnIndexOrThrow(name))
        if (!row.moveToFirst()) null
        else Download(column(DownloadManager.COLUMN_ID), column(DownloadManager.COLUMN_STATUS).toInt(), column(DownloadManager.COLUMN_REASON).toInt(), column(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR).coerceAtLeast(0))
    }

    private fun follow() {
        shown.value = ModelState.Downloading(0, file.size, "")
        following = scope.launch(Dispatchers.IO) {
            val speed = ArrayDeque<Pair<TimeSource.Monotonic.ValueTimeMark, Long>>()
            while (true) {
                val download = download() ?: return@launch missing()   // taken off Android's list
                when (download.status) {
                    DownloadManager.STATUS_SUCCESSFUL -> return@launch check(download.id)
                    DownloadManager.STATUS_FAILED -> { downloads.remove(download.id); return@launch missing(trouble(download.reason)) }
                }
                speed += TimeSource.Monotonic.markNow() to download.have
                while (speed.first().first.elapsedNow() > 20.seconds) speed.removeFirst()
                shown.value = ModelState.Downloading(download.have, file.size, waitsFor(download) ?: timeLeft(speed.first(), speed.last()))
                delay(1.seconds)
            }
        }
    }

    private fun waitsFor(download: Download): String? = when (download.status) {
        DownloadManager.STATUS_RUNNING -> null
        DownloadManager.STATUS_PAUSED if download.reason == DownloadManager.PAUSED_WAITING_TO_RETRY -> "the connection dropped, it goes on by itself"
        else -> if (network.activeNetwork == null) "waiting for a connection" else if (network.isActiveNetworkMetered) "waiting for Wi-Fi" else ""
    }

    private fun timeLeft(from: Pair<TimeSource.Monotonic.ValueTimeMark, Long>, to: Pair<TimeSource.Monotonic.ValueTimeMark, Long>): String {
        val time = to.first - from.first
        if (time < 3.seconds || to.second <= from.second) return ""
        val left = time * ((file.size - to.second).toDouble() / (to.second - from.second))
        return when {
            left < 1.minutes -> "less than a minute left"
            left < 60.minutes -> "about ${(left / 1.minutes).roundToInt()} min left"
            else -> "about ${"%.1f".format(Locale.ROOT, left / 60.minutes)} h left"
        }
    }

    private fun trouble(reason: Int) = when (reason) {
        429 -> "The download site limits how much one network can fetch. Try again in a few minutes, or on another network."
        in 400..599 -> "The model file can’t be reached right now."
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> NO_SPACE
        else -> "The connection dropped."
    }

    /** Only the very file that was tested gets its name. */
    private suspend fun check(download: Long) {
        shown.value = ModelState.Checking
        val arrived = File(folder, part)
        val whole = try { arrived.length() == file.size && sha256(arrived) == file.sha256 && arrived.renameTo(File(folder, "$name.litertlm")) } catch (_: IOException) { false }
        downloads.remove(download)   // deletes the file as well, if it still has the name that Android gave it
        if (whole) teach() else missing("The file arrived damaged.")
    }

    private suspend fun sha256(file: File): String {
        val sum = MessageDigest.getInstance("SHA-256")
        val bytes = ByteArray(1 shl 20)
        file.inputStream().use { input ->
            while (true) {
                val count = input.read(bytes)
                if (count < 0) break
                sum.update(bytes, 0, count)
                currentCoroutineContext().ensureActive()
            }
        }
        return sum.digest().joinToString("") { "%02x".format(it) }
    }

    private fun missing(trouble: String? = null) { shown.value = ModelState.Missing(trouble, network.isActiveNetworkMetered) }

    /** With what Android would clear away for it. */
    private fun freeIn(folder: File): Long =
        try { context.getSystemService(StorageManager::class.java).run { getAllocatableBytes(getUuidForPath(folder)) } } catch (_: IOException) { folder.usableSpace }

    // ---------------------------------------------------------------- running it

    @Volatile private var running: RunningModel? = null
    private var idle: Job? = null

    override fun warmUp(setup: ModelSetup) {
        scope.launch(thread) {
            // When it can't, that is told to whoever sends a message.
            try { running(setup).prepare(setup) } catch (_: Exception) { }
        }
    }

    override suspend fun ask(setup: ModelSetup, text: String): ModelAnswer {
        val answer = scope.async(thread) {
            val model = running(setup)
            try {
                timed(model, setup, text)
            } catch (e: Exception) {
                ensureActive()   // it was stopped
                letGo()
                if (!model.onGraphics) throw ModelStopped(e.message ?: "$e")
                graphicsFailed = true
                // Once can be bad luck. Twice, and the processor does the work from now on.
                notes.edit { if (notes.getBoolean(STUMBLED, false)) putBoolean(FAILED, true) else putBoolean(STUMBLED, true) }
                timed(running(setup), setup, text)
            }
        }
        try {
            return answer.await()
        } catch (e: CancellationException) {
            answer.cancel()
            running?.stop()
            throw e
        }
    }

    private var took = 0.seconds
    private var ended: TimeSource.Monotonic.ValueTimeMark? = null

    /** An answer takes a few steps, one right after the other: they count as one. */
    private fun timed(model: RunningModel, setup: ModelSetup, text: String): ModelAnswer {
        val from = TimeSource.Monotonic.markNow()
        val answer = model.ask(setup, text)
        took = from.elapsedNow() + if (ended?.let { from - it < 1.seconds } == true) took else 0.seconds
        ended = TimeSource.Monotonic.markNow()
        val seconds = "%.1f".format(Locale.ROOT, took / 1.seconds)
        change { copy(about = "last answer in $seconds s on the ${if (model.onGraphics) "graphics chip" else "processor"}") }
        return answer
    }

    private fun running(setup: ModelSetup): RunningModel {
        idle?.cancel()
        idle = scope.launch { delay(5.minutes); withContext(thread) { letGo() } }
        running?.let { return it }
        if (shown.value !is ModelState.Here) throw ModelStopped("The model is not on this phone.")
        change { copy(starting = true) }
        try {
            return begin(here!!, setup).also { running = it; change { copy(starting = false, ready = true) } }
        } catch (e: Throwable) {   // a library that can't be loaded is an Error
            letGo()
            throw ModelStopped(e.message ?: "$e")
        }
    }

    /** Call when the app leaves the screen. It is frozen there after a while, so the memory goes back before that. */
    fun hidden() {
        scope.launch {
            delay(5.seconds)
            val me = RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
            if (me.importance > RunningAppProcessInfo.IMPORTANCE_VISIBLE) withContext(thread) { letGo() }
        }
    }

    private fun letGo() {
        idle?.cancel()
        running?.close()
        running = null
        change { copy(starting = false, ready = false) }
    }

    private fun change(how: ModelState.Here.() -> ModelState.Here) = shown.update { if (it is ModelState.Here) it.how() else it }

    // ---------------------------------------------------------------- the graphics chip, or the processor

    /** How this version of the app did on the graphics chip, with this version of Android. */
    private val notes = context.getSharedPreferences(FOLDER, Context.MODE_PRIVATE)
    private val version = "${BuildConfig.VERSION_CODE} ${Build.FINGERPRINT}"
    private var graphicsFailed = false   // since the app was opened

    /**
     * The graphics chip is faster and takes less memory, but it depends on the phone's driver. So the first time it has to
     * get one message right, and when it can't, or takes the app down with it, the processor does the work.
     */
    private fun begin(file: File, setup: ModelSetup): RunningModel {
        if (notes.getString(VERSION, null) != version) notes.edit(commit = true) { clear().putString(VERSION, version) }
        val tried = notes.contains(SINCE)
        val works = notes.getBoolean(WORKS, false)
        if (!graphicsFailed && !notes.getBoolean(FAILED, false) && !(tried && crashedSince(notes.getLong(SINCE, 0), works))) {
            if (!tried) notes.edit(commit = true) { putLong(SINCE, System.currentTimeMillis()) }   // written before the driver can do harm
            val model = try { start(file, cache, true, setup) } catch (_: Exception) { null }
            if (model != null) {
                if (works || try { model.ask(setup, TRIAL).picked(TRIAL_ACTION) } catch (_: Exception) { false }) {
                    if (!works) notes.edit { putBoolean(WORKS, true) }
                    return model
                }
                model.close()
            }
            graphicsFailed = true
            if (!works) notes.edit { putBoolean(FAILED, true) }
        }
        return start(file, cache, false, setup)
    }

    /** Nothing else in the app can crash like this. Before Android 11 there is no telling, except that the first try never ended. */
    private fun crashedSince(time: Long, works: Boolean): Boolean = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) !works else
        context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 0).any { it.timestamp >= time && it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE }

    private companion object {
        const val FOLDER = "tutor"
        const val ROOM_TO_RUN = 1_200_000_000L   // the processor's cache of the model alone takes 0.8 GB
        const val NO_SPACE = "This phone doesn’t have enough free space: the model needs 3.7 GB."
        const val VERSION = "version"
        const val SINCE = "since"
        const val WORKS = "works"
        const val FAILED = "failed"
        const val STUMBLED = "stumbled"
        const val TRIAL = "bebi 2 copos de água"
        const val TRIAL_ACTION = "log_water"
    }
}
