package com.bergod27.day

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.bergod27.day.core.Dashboard
import com.bergod27.day.core.DashboardState
import com.bergod27.day.core.RealServer
import com.bergod27.day.core.Tutor
import java.io.File
import java.nio.file.Files
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Uses the app like a person would, with the real server behind it. */
@RunWith(RobolectricTestRunner::class)
abstract class AppTest(time: String) {
    @get:Rule val screen = createComposeRule()

    protected val dir: File = Files.createTempDirectory("day").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    protected val server = RealServer(dir)
    protected var now: LocalDateTime = LocalDateTime.parse(time)
    protected val opened = mutableListOf<String>()   // in the browser
    protected var picked: File? = null   // in the phone's file picker; without a file, the phone has no picker
    private lateinit var back: OnBackPressedDispatcher
    private lateinit var view: View
    protected open val images = Pictures { null }   // a test takes nothing from the internet
    protected val model = FakeModel()

    @Before
    fun startServer() {
        assumeTrue(RealServer.NEEDS, RealServer.available)
        server.start()
        runBlocking { server.signUp() }
    }

    @After
    fun cleanUp() {
        scope.cancel()
        server.stop()
        dir.deleteRecursively()
    }

    protected fun device(name: String) = Dashboard(File(dir, name), server.api(), scope, saveDelay = 20.milliseconds).also { runBlocking { it.open() } }

    protected fun open(dashboard: Dashboard) = Tutor(dashboard, model, scope, ::instant).let { tutor -> screen.setContent {
        back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
        view = LocalView.current
        val browser = object : UriHandler { override fun openUri(uri: String) { opened += uri } }
        CompositionLocalProvider(LocalUriHandler provides browser, LocalPictures provides images, LocalActivityResultRegistryOwner provides picker) { DayTheme { DayScreen(dashboard, tutor, ::instant) } }
    } }
    private val picker = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) { dispatchResult(requestCode, Uri.fromFile(picked ?: throw ActivityNotFoundException())) }
        }
    }
    private fun instant() = now.atZone(ZoneId.systemDefault()).toInstant()

    /** The app on a phone that is signed in and has the account's data. */
    protected fun signedIn(prepare: (Dashboard) -> Unit = {}) = device("phone").also { phone ->
        runBlocking { assertEquals(null, phone.signIn(RealServer.USER, RealServer.PASSWORD)) }
        prepare(phone)
        open(phone)
        waitFor("Schedule")
    }

    protected fun Dashboard.until(what: DashboardState.() -> Boolean) = runBlocking { withTimeout(10.seconds) { state.first { it.what() } } }

    /** The phone's own Back. */
    protected fun goBack() = screen.runOnUiThread { back.onBackPressed() }

    /** The phone's keyboard comes up, [dp] high. Only its room, because there are no keys in a test. */
    protected fun keyboard(dp: Int) {
        val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, (dp * view.resources.displayMetrics.density).toInt())).build()
        screen.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(view, insets) }
        screen.waitForIdle()
    }

    protected fun waitFor(text: String, gone: Boolean = false) =
        screen.waitUntil(10_000) { screen.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isEmpty() == gone }
    protected fun field(label: String) = screen.onNode(hasSetTextAction() and hasContentDescription(label))
    protected fun button(text: String) = screen.onNode(hasText(text) and hasClickAction())
    protected fun named(name: String) = screen.onNodeWithContentDescription(name)

    /** Something on the page. Not a touch, because scrolling there can leave it under the tab bar. */
    protected fun tap(node: SemanticsNodeInteraction) = node.performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    protected fun tap(name: String) = tap(named(name))

    /** Scrolls the page by [dp], or back when that is less than nothing, with a finger at its edge, where nothing else scrolls. */
    protected fun swipeUp(dp: Int) = screen.onAllNodes(isRoot())[0].performTouchInput {
        down(Offset(8.dp.toPx(), if (dp > 0) height - 180.dp.toPx() else 180.dp.toPx()))
        repeat(20) { moveBy(Offset(0f, -dp.dp.toPx() / 20), 40) }
        moveBy(Offset.Zero, 200)
        up()
    }

    /** Finds something on a long page, where only the part on screen is there. */
    protected fun scrollTo(text: String) = screen.onAllNodes(hasScrollToNodeAction())[0].performScrollToNode(hasText(text, substring = true))

    protected fun parse(json: String) = Json.parseToJsonElement(json) as JsonObject

    /** What is on the phone's screen now, as app/build/screens/[name].png. */
    protected fun picture(name: String) {
        screen.waitForIdle()
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        file.outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The whole page in pictures [name]-1, [name]-2 and so on, a screen at a time. */
    protected fun pictures(name: String, count: Int) = (1..count).forEach { picture("$name-$it"); if (it < count) swipeUp(560) }
}
