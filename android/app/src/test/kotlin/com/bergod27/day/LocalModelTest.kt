package com.bergod27.day

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.DownloadManager
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.ConnectivityManager
import android.net.NetworkInfo
import android.os.storage.StorageManager
import androidx.test.core.app.ApplicationProvider
import com.bergod27.day.core.ModelAnswer
import com.bergod27.day.core.ModelSetup
import com.bergod27.day.core.ModelState
import com.bergod27.day.core.ModelStopped
import com.bergod27.day.core.ToolCall
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.zip.GZIPOutputStream
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowActivityManager
import org.robolectric.shadows.ShadowBuild
import org.robolectric.shadows.ShadowNetworkInfo
import org.robolectric.shadows.ShadowStorageManager

/** Android's download manager, as far as the app uses it. The test says how far it is. */
@Implements(DownloadManager::class)
class Downloads {
    @Implementation fun enqueue(request: DownloadManager.Request): Long { asked = shadowOf(request).run { "$uri ${if (allowedOverMetered) "on any network" else "on Wi-Fi"} to ${destination.path}" }; status = DownloadManager.STATUS_PENDING; have = -1; return 7 }
    @Implementation fun query(query: DownloadManager.Query): Cursor = MatrixCursor(arrayOf("_id", "status", "reason", "bytes_so_far")).apply { if (asked != null) addRow(arrayOf<Any>(7, status, reason, have)) }
    @Implementation fun remove(vararg ids: Long): Int { asked = null; return ids.size }

    companion object {
        @Volatile var asked: String? = null
        @Volatile var status = 0
        @Volatile var reason = 0
        @Volatile var have = 0L
    }
}

@Implements(StorageManager::class)
class Storage : ShadowStorageManager() {
    @Implementation fun getUuidForPath(path: File): UUID = StorageManager.UUID_DEFAULT
    @Implementation fun getAllocatableBytes(volume: UUID): Long = free

    companion object { var free = 0L }
}

/** The download of the model and where it runs, without the model: that is 2.5 GB. */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [Downloads::class, Storage::class])
class LocalModelTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val bytes = ByteArray(5_000) { it.toByte() }
    private val file = ModelFile("https://example.com/a-model", 5_000, MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) })
    private val folder = context.getExternalFilesDir("tutor")!!
    private val arriving = File(folder, "${file.sha256.take(8)}.litertlm.part")
    private val here = File(folder, "${file.sha256.take(8)}.litertlm")
    private val setup by lazy { ModelSetup("", emptyList()) }
    private val water = ModelAnswer(listOf(ToolCall("log_water", mapOf("ml" to 500.0))), "")

    /** What happened to the models in memory, in order. */
    private val log = CopyOnWriteArrayList<String>()
    private var onGraphics: (String) -> ModelAnswer = { water }

    private inner class Running(override val onGraphics: Boolean) : RunningModel {
        private val name = if (onGraphics) "graphics" else "processor"
        init { log += "$name starts" }
        override fun ask(setup: ModelSetup, text: String): ModelAnswer { log += "$name: $text"; return if (onGraphics) this@LocalModelTest.onGraphics(text) else water }
        override fun stop() { log += "$name stops" }
        override fun close() { log += "$name closes" }
    }
    private fun model(scope: CoroutineScope = this.scope, lesson: Lesson? = null) = LocalModel(context, scope, file, lesson) { _, _, onGraphics, _ -> Running(onGraphics) }

    @Before
    fun phone() {
        Downloads.asked = null
        Downloads.reason = 0
        Storage.free = 5_000_000_000
        onWiFi(true)
    }

    @After
    fun stop() = scope.cancel()

    @Suppress("DEPRECATION")
    private fun onWiFi(on: Boolean) = shadowOf(context.getSystemService(ConnectivityManager::class.java)).setActiveNetworkInfo(
        ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED, if (on) ConnectivityManager.TYPE_WIFI else ConnectivityManager.TYPE_MOBILE, 0, true, NetworkInfo.State.CONNECTED),
    )

    private inline fun <reified T : ModelState> LocalModel.until(crossinline what: (T) -> Boolean = { true }): T = runBlocking { withTimeout(10.seconds) { state.first { it is T && what(it) } as T } }
    private fun LocalModel.say(text: String) = runBlocking { ask(setup, text) }

    // ---------------------------------------------------------------- the file

    @Test
    fun `gets the model once, and keeps it when it is the right one`() {
        val open = CoroutineScope(Dispatchers.Default)
        val model = model(open)
        model.look()
        assertEquals(ModelState.Missing(), model.until<ModelState.Missing>())
        model.download(anyNetwork = false)
        assertEquals("", model.until<ModelState.Downloading>().note)
        assertEquals("https://example.com/a-model on Wi-Fi to $arriving", Downloads.asked)
        Downloads.status = DownloadManager.STATUS_RUNNING
        Downloads.have = 2_500
        model.until<ModelState.Downloading> { it.have == 2_500L }
        onWiFi(false)
        Downloads.status = DownloadManager.STATUS_PAUSED
        Downloads.reason = DownloadManager.PAUSED_QUEUED_FOR_WIFI
        model.until<ModelState.Downloading> { it.note == "waiting for Wi-Fi" }

        // The app is closed, and the download goes on.
        open.cancel()
        val later = model()
        arriving.writeBytes(bytes)
        later.look()
        later.until<ModelState.Downloading>()
        Downloads.status = DownloadManager.STATUS_SUCCESSFUL
        assertEquals(ModelState.Here(), later.until<ModelState.Here>())
        assertEquals(null, Downloads.asked)
        assertTrue(here.readBytes().contentEquals(bytes))
        model().run { look(); until<ModelState.Here>() }

        later.remove()
        later.until<ModelState.Missing>()
        assertFalse(folder.exists())
    }

    @Test
    fun `says why there is no model, and tries again`() {
        val model = model()
        fun tryIt(trouble: String, meanwhile: () -> Unit = {}) {
            model.download(anyNetwork = true)
            meanwhile()
            model.until<ModelState.Missing> { it.trouble == trouble }
        }
        fun fails(reason: Int) = { model.until<ModelState.Downloading>(); Downloads.reason = reason; Downloads.status = DownloadManager.STATUS_FAILED }
        model.look()
        model.until<ModelState.Missing>()
        Storage.free = 1_000_000_000
        tryIt("This phone doesn’t have enough free space: the model needs 3.7 GB.")
        Storage.free = 5_000_000_000
        tryIt("The download site limits how much one network can fetch. Try again in a few minutes, or on another network.", fails(429))
        tryIt("The model file can’t be reached right now.", fails(404))
        tryIt("The connection dropped.", fails(DownloadManager.ERROR_HTTP_DATA_ERROR))
        tryIt("The file arrived damaged.") {
            model.until<ModelState.Downloading>()
            assertEquals("https://example.com/a-model on any network to $arriving", Downloads.asked)
            arriving.writeBytes(bytes.reversedArray())
            Downloads.status = DownloadManager.STATUS_SUCCESSFUL
        }
        assertFalse(here.exists())
        model.download(anyNetwork = true)
        model.until<ModelState.Downloading>()
        assertFalse("what was left of the last try is gone", arriving.exists())
        onWiFi(false)
        model.cancelDownload()
        assertEquals(ModelState.Missing(metered = true), model.until<ModelState.Missing>())
        assertEquals(null, Downloads.asked)
    }

    /** As tools/train/graft.py writes one. */
    private fun lesson(id: String, header: String, graph: ByteArray, numbers: ByteArray): Lesson {
        val zipped = ByteArrayOutputStream()
        DataOutputStream(GZIPOutputStream(zipped)).use { out ->
            out.writeInt(header.length); out.writeBytes(header)
            out.writeLong(5_120); out.writeInt(graph.size); out.write(graph)
            out.writeInt(numbers.size)
            for (b in 0..3) for (i in numbers.indices step 4) out.write(numbers[i + b].toInt())
        }
        val all = ByteArrayOutputStream().also { DataOutputStream(it).apply { writeBytes(id); writeLong(5_120L + graph.size + numbers.size); write(zipped.toByteArray()) } }.toByteArray()
        return Lesson { all.inputStream() }
    }

    @Test
    fun `learns the lesson of this app, and the one of the next`() {
        val (graph, numbers) = ByteArray(70_001) { (it * 7).toByte() } to ByteArray(100_000) { (it * 3 / 2).toByte() }
        fun expect(header: String, graph: ByteArray, numbers: ByteArray) = header.toByteArray() + bytes.drop(header.length) + ByteArray(120) + graph + numbers
        folder.mkdirs()
        here.writeBytes(bytes)
        model(lesson = lesson("lesson-1", "one", graph, numbers)).run { look(); until<ModelState.Here>() }
        assertEquals(listOf("${file.sha256.take(8)}-lesson-1.litertlm"), folder.list()!!.toList())
        assertTrue(folder.listFiles()!!.single().readBytes().contentEquals(expect("one", graph, numbers)))

        val next = lesson("lesson-2", "two", numbers, graph.copyOf(4_000))
        model(lesson = next).run { look(); until<ModelState.Here>(); assertTrue(say("one").picked("log_water")) }
        assertEquals(listOf("${file.sha256.take(8)}-lesson-2.litertlm"), folder.list()!!.toList())
        assertTrue(folder.listFiles()!!.single().readBytes().contentEquals(expect("two", numbers, graph.copyOf(4_000))))

        // Without room for it, the model still works as it came.
        folder.listFiles()!!.single().delete()
        here.writeBytes(bytes)
        Storage.free = 1_000
        model(lesson = next).run { look(); until<ModelState.Here>(); assertTrue(say("two").picked("log_water")) }
        assertTrue(here.readBytes().contentEquals(bytes))
    }

    // ---------------------------------------------------------------- running it

    private fun ready() = model().also { folder.mkdirs(); here.writeBytes(bytes); it.look(); it.until<ModelState.Here>() }

    @Test
    fun `runs on the graphics chip once that got a message right`() {
        val model = ready()
        model.warmUp(setup)
        model.until<ModelState.Here> { it.ready }
        model.say("one")
        model.say("two")
        assertEquals(listOf("graphics starts", "graphics: bebi 2 copos de água", "graphics: one", "graphics: two"), log)
        assertTrue(model.until<ModelState.Here>().about!!.endsWith(" s on the graphics chip"))

        // Later there is nothing left to try out. Another version of Android can have another driver, so that starts over.
        log.clear()
        ready().say("three")
        assertEquals(listOf("graphics starts", "graphics: three"), log)
        log.clear()
        ShadowBuild.setFingerprint("a newer one")
        ready().say("four")
        assertEquals(listOf("graphics starts", "graphics: bebi 2 copos de água", "graphics: four"), log)
    }

    @Test
    fun `runs on the processor when the graphics chip gives nonsense`() {
        onGraphics = { ModelAnswer(emptyList(), "@@@@") }
        ready().say("one")
        assertEquals(listOf("graphics starts", "graphics: bebi 2 copos de água", "graphics closes", "processor starts", "processor: one"), log)
        log.clear()
        ready().say("two")
        assertEquals("not tried again", listOf("processor starts", "processor: two"), log)
    }

    @Test
    fun `asks the processor when the graphics chip stops halfway`() {
        val model = ready()
        model.say("one")
        log.clear()
        onGraphics = { error("lost the device") }
        assertTrue(model.say("two").picked("log_water"))
        model.say("three")
        assertEquals(listOf("graphics: two", "graphics closes", "processor starts", "processor: two", "processor: three"), log)
        log.clear()
        onGraphics = { water }
        ready().say("four")
        assertEquals("once is no reason to leave it for good", listOf("graphics starts", "graphics: four"), log)
    }

    @Test
    fun `leaves the graphics chip alone after it took the app down`() {
        fun crash(at: Long) = shadowOf(context.getSystemService(ActivityManager::class.java)).addApplicationExitInfo(
            ShadowActivityManager.ApplicationExitInfoBuilder.newBuilder().setReason(ApplicationExitInfo.REASON_CRASH_NATIVE).setTimestamp(at).build(),
        )
        crash(System.currentTimeMillis() - 1_000)
        ready().say("one")
        assertEquals("a crash before it was ever tried", "graphics starts", log.first())
        log.clear()
        crash(System.currentTimeMillis())
        ready().say("two")
        assertEquals(listOf("processor starts", "processor: two"), log)
    }

    @Test
    fun `a message can be stopped, and says why it fails`() {
        val model = ready()
        model.say("one")
        val (asked, stopped) = CountDownLatch(1) to CountDownLatch(1)
        onGraphics = { asked.countDown(); stopped.await(); error("cancelled") }
        runBlocking {
            val answer = scope.async { model.ask(setup, "two") }
            asked.await()
            val cancelling = scope.async { answer.cancelAndJoin() }
            withTimeout(10.seconds) { while (log.last() != "graphics stops") delay(10) }
            stopped.countDown()
            cancelling.await()
        }
        onGraphics = { water }
        model.say("three")
        assertEquals("still the same one in memory", listOf("graphics: two", "graphics stops", "graphics: three"), log.takeLast(3))

        model.remove()
        model.until<ModelState.Missing>()
        assertEquals("graphics closes", log.last())
        assertThrows(ModelStopped::class.java) { model.say("four") }
    }
}
