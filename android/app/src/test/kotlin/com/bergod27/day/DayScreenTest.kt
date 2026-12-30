package com.bergod27.day

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bergod27.day.core.Dashboard
import com.bergod27.day.core.DashboardState
import com.bergod27.day.core.MEALS
import com.bergod27.day.core.Meals
import com.bergod27.day.core.PLANNER
import com.bergod27.day.core.Planner
import com.bergod27.day.core.RealServer
import com.bergod27.day.core.SyncStatus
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.file.Files
import java.time.LocalDateTime
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Uses the app like a person would, with the real server behind it. */
@RunWith(RobolectricTestRunner::class)
class DayScreenTest {
    @get:Rule val screen = createComposeRule()

    private val dir = Files.createTempDirectory("day").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val server = RealServer(dir)
    private val monday = LocalDateTime.parse("2026-10-05T11:42")
    private val opened = mutableListOf<String>()   // pages of the website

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

    private fun device(name: String) = Dashboard(File(dir, name), server.api(), scope, saveDelay = 20.milliseconds).also { runBlocking { it.open() } }

    private fun open(dashboard: Dashboard) = screen.setContent {
        val browser = object : UriHandler { override fun openUri(uri: String) { opened += uri } }
        CompositionLocalProvider(LocalUriHandler provides browser) { DayTheme { DayScreen(dashboard) { monday } } }
    }

    private fun signedIn() = device("phone").also { phone ->
        runBlocking { assertEquals(null, phone.signIn(RealServer.USER, RealServer.PASSWORD)) }
        open(phone)
        waitFor(EMPTY_DAY)
    }

    private fun Dashboard.until(what: DashboardState.() -> Boolean) = runBlocking { withTimeout(10.seconds) { state.first { it.what() } } }

    private fun waitFor(text: String) = screen.waitUntil(10_000) { screen.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
    private fun field(label: String) = screen.onNode(hasSetTextAction() and hasContentDescription(label))
    private fun button(text: String) = screen.onNode(hasText(text) and hasClickAction())
    private fun named(name: String) = screen.onNodeWithContentDescription(name)
    /** Something on the page. Not a touch, because scrolling there can leave it under the tab bar. */
    private fun tap(name: String) = named(name).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    private fun quickAdd(line: String) = field("Quick add").run { performScrollTo(); performTextInput(line); performImeAction() }

    @Test
    fun `sign in, plan a day, and find it on another device`() {
        val phone = device("phone")
        open(phone)
        field("Username").performTextInput("Bernardo")
        field("Password").performTextInput("not this")
        field("Password").performImeAction()
        waitFor("Wrong username or password.")
        field("Password").performTextReplacement(RealServer.PASSWORD)
        button("Sign in").performClick()
        waitFor(EMPTY_DAY)

        field("Quick add").performTextInput("gym 18h")
        screen.onNodeWithText("Will add: Event · “gym” · Today · 18:00–19:00 · Workout").assertExists()
        button("Add").performClick()
        screen.onNodeWithText("Added to Today.").assertExists()
        named("18:00–19:00, gym, Workout").assertExists()
        quickAdd("buy oats")
        named("Done: buy oats").assertIsOff()
        tap("Done: buy oats")
        named("Done: buy oats").assertIsOn()
        tap("Beber um copo (250 ml)")
        field("Notes for the day").performScrollTo().performTextInput("Bring the calculator.")
        waitFor("Saved")

        phone.until { sync == SyncStatus.SAVED && Planner(planner).note(monday.toLocalDate()).isNotEmpty() }
        val laptop = device("laptop")
        runBlocking { laptop.signIn(RealServer.USER, RealServer.PASSWORD) }
        laptop.start()
        val there = laptop.until { loaded }
        val planner = Planner(there.planner)
        assertEquals(listOf("gym" to "18:00"), planner.events.map { it.title to it.start })
        assertEquals(listOf("buy oats" to true), planner.tasks.map { it.title to it.done })
        assertEquals("Bring the calculator.", planner.note(monday.toLocalDate()))
        assertEquals(250.0, Meals(there.meals, emptyMap()).water(monday.toLocalDate()), 0.0)
    }

    @Test
    fun `change and remove what was planned`() {
        val phone = signedIn()
        quickAdd("Calculus 9:00-10:30 #uni weekly")
        tap("09:00–10:30, Calculus, Uni")
        field("Title").assertTextContains("Calculus").performTextReplacement(" ")
        button("Save").performClick()
        screen.onNodeWithText("Give it a title first.").assertExists()
        field("Title").performTextReplacement("Calculus II")
        button("Save").performClick()

        tap("09:00–10:30, Calculus II, Uni")
        button("Remove this day only").performClick()
        button("Remove this day").performClick()
        screen.onNodeWithText(EMPTY_DAY).assertExists()
        tap("Next day")
        repeat(6) { tap("Next day") }
        named("09:00–10:30, Calculus II, Uni").assertExists()

        tap("09:00–10:30, Calculus II, Uni")
        button("Delete all weeks").performClick()
        button("Cancel").performClick()   // asked first, and nothing happened
        button("Delete all weeks").performClick()
        button("Delete all weeks").performClick()
        screen.onNodeWithText(EMPTY_DAY).assertExists()
        assertEquals(emptyList<Any>(), Planner(phone.until { sync == SyncStatus.SAVED }.planner).events)
    }

    @Test
    fun `the other tabs open the website, and signing out does not lose anything`() {
        val phone = signedIn()
        named("Uni, opens the website").performClick()
        assertEquals(listOf("${BuildConfig.SERVER}/#uni"), opened)

        server.stop()
        quickAdd("buy oats")
        phone.until { sync == SyncStatus.OFFLINE }
        named("Account").performClick()
        button("Sign out").performClick()
        waitFor("Some changes on this phone are not saved to your account yet. Signing out now loses them.")
        button("Cancel").performClick()
        named("Done: buy oats").assertExists()
        named("Account").performClick()
        button("Sign out").performClick()
        waitFor("Sign out and lose them")
        button("Sign out and lose them").performClick()
        waitFor("Password")
        assertEquals(emptyList<String>(), File(dir, "phone").list()!!.toList())
    }

    @Test
    fun `pictures of a full day`() {
        val phone = signedIn()
        phone.edit(PLANNER) { parse(PICTURE_PLANNER) }
        phone.edit(MEALS) { parse(PICTURE_MEALS) }
        phone.until { sync == SyncStatus.SAVED }
        picture("today-1")
        swipeUp(120); picture("today-2")
        swipeUp(500); picture("today-3")
        swipeUp(500); picture("today-4")
        swipeUp(500); picture("today-5")
    }

    /** Scrolls the page by [dp], with a finger at its edge, where nothing else scrolls. */
    private fun swipeUp(dp: Int) = screen.onRoot().performTouchInput {
        down(Offset(8.dp.toPx(), 600.dp.toPx()))
        repeat(20) { moveBy(Offset(0f, -dp.dp.toPx() / 20), 40) }
        moveBy(Offset.Zero, 200)
        up()
    }

    private fun parse(json: String) = Json.parseToJsonElement(json) as JsonObject

    /** What is on the phone's screen now, as app/build/screens/[name].png. */
    private fun picture(name: String) {
        screen.waitForIdle()
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        file.outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        const val PICTURE_PLANNER = """{"schema":1,"events":[
            {"id":"e1","title":"Análise Matemática II","date":"2026-10-05","start":"09:00","end":"10:30","category":"uni","weekly":true,"notes":""},
            {"id":"e2","title":"Física II lab","date":"2026-10-05","start":"11:00","end":"13:00","category":"uni","weekly":true,"notes":""},
            {"id":"e3","title":"Lunch with Rita","date":"2026-10-05","start":"13:15","end":"14:00","category":"meal","weekly":false,"notes":""}],
            "tasks":[{"id":"t1","title":"Submit the circuit theory exercises","due":"2026-10-04","category":"uni","done":false,"created":"2026-10-01T10:00:00.000Z"},
            {"id":"t2","title":"Buy oats and milk","due":"2026-10-05","category":"meal","done":false,"created":"2026-10-01T10:00:00.000Z"}],
            "notes":{"2026-10-05":"Ask Rita about the lab report.\nBring the calculator."},"modules":{}}"""
        const val PICTURE_MEALS = """{"version":1,"log":{},"body":{},"plan":{},"water":{"2026-10-05":1250}}"""
        const val EMPTY_DAY = "Nothing scheduled. Tap an hour or use Quick add."
    }
}
