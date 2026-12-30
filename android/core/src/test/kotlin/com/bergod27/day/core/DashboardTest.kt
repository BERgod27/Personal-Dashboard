package com.bergod27.day.core

import com.bergod27.day.core.RealServer.Companion.PASSWORD
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assumptions.assumeTrue

/** Runs the app's data layer against the real server (server/server.mjs) on a scratch database. */
class DashboardTest {
    private val dir = Files.createTempDirectory("day").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val server = RealServer(dir)
    private val day = LocalDate.parse("2026-10-05")

    @BeforeTest
    fun startServer() {
        assumeTrue(RealServer.available, RealServer.NEEDS)
        server.start()
    }

    @AfterTest
    fun cleanUp() {
        scope.cancel()
        server.stop()
        dir.deleteRecursively()
    }

    /** One device: its own folder, and quick timers so the test doesn't wait. */
    private suspend fun device(name: String) =
        Dashboard(File(dir, name), server.api(), scope, 20.milliseconds, 100.milliseconds, 200.milliseconds).also { it.open() }

    private suspend fun signedIn(name: String) = device(name).also {
        assertNull(it.signIn("Bernardo", PASSWORD))
        it.start()
        it.until { loaded }
    }

    private suspend fun Dashboard.until(what: DashboardState.() -> Boolean) = withTimeout(10.seconds) { state.first { it.what() } }
    private fun Dashboard.quickAdd(line: String, id: String) = edit(PLANNER) { it.add(parseQuickAdd(line, day, day), id, Instant.EPOCH) }
    private fun DashboardState.titles() = Planner(planner).run { (events.map { it.title } + tasks.map { it.title }).toSet() }

    private fun test(block: suspend () -> Unit) = runBlocking {
        server.signUp()
        block()
    }

    @Test
    fun `signing in tells what went wrong and keeps the session`() = test {
        val phone = device("phone")
        assertEquals("Wrong username or password.", phone.signIn("bernardo", "nope"))
        assertFalse(phone.state.value.signedIn)
        assertNull(phone.signIn(" Bernardo ", PASSWORD))
        assertEquals("bernardo", phone.state.value.username)
        assertTrue(device("phone").state.value.signedIn, "after the app was closed")
    }

    @Test
    fun `a change reaches the account and the other device`() = test {
        val phone = signedIn("phone")
        val laptop = signedIn("laptop")
        phone.quickAdd("gym 18h", "a")
        phone.edit(MEALS) { it.addWater(day, 250.0) }
        phone.until { sync == SyncStatus.SAVED }
        laptop.until { titles() == setOf("gym") && Meals(meals, emptyMap()).water(day) == 250.0 }
    }

    @Test
    fun `changes made offline survive a restart and join the other device's`() = test {
        val phone = signedIn("phone")
        phone.quickAdd("shared", "s")
        phone.until { sync == SyncStatus.SAVED }
        val laptop = signedIn("laptop")

        server.stop()
        phone.quickAdd("from the phone", "a")
        phone.until { sync == SyncStatus.OFFLINE }
        phone.stop()
        val reopened = device("phone")
        assertEquals(setOf("shared", "from the phone"), reopened.state.value.titles())

        server.start()
        laptop.edit(PLANNER) { it.setDone("s", true, Instant.EPOCH) }
        laptop.quickAdd("from the laptop", "b")
        laptop.until { sync == SyncStatus.SAVED }
        laptop.stop()

        reopened.start()
        val all = setOf("shared", "from the phone", "from the laptop")
        val phoneNow = reopened.until { sync == SyncStatus.SAVED && titles() == all }
        assertTrue(Planner(phoneNow.planner).tasks.first { it.id == "s" }.done)
        assertEquals(all, signedIn("third").state.value.titles())
    }

    @Test
    fun `what was left unsent goes out without the app on screen`() = test {
        val phone = signedIn("phone")
        server.stop()
        phone.quickAdd("gym 18h", "a")
        phone.until { sync == SyncStatus.OFFLINE }
        phone.stop()
        val later = device("phone")
        assertFalse(later.sendWaiting())
        server.start()
        assertTrue(later.sendWaiting())
        assertEquals(setOf("gym"), signedIn("laptop").state.value.titles())
    }

    @Test
    fun `a save based on an old version is merged, not lost`() = test {
        val phone = signedIn("phone")
        val laptop = signedIn("laptop")
        phone.stop()   // no longer hears about the laptop
        laptop.quickAdd("from the laptop", "b")
        laptop.until { sync == SyncStatus.SAVED }
        phone.quickAdd("from the phone", "a")
        phone.until { sync == SyncStatus.SAVED && titles().size == 2 }
        laptop.until { titles() == setOf("from the laptop", "from the phone") }
    }

    @Test
    fun `an ended session asks to sign in and then sends what was waiting`() = test {
        val phone = signedIn("phone")
        phone.stop()
        assertEquals(Dashboard.SignOut.DONE, signedIn("laptop").signOut(everywhere = true))
        phone.quickAdd("gym 18h", "a")
        phone.until { !signedIn }
        assertEquals(setOf("gym"), phone.state.value.titles())
        assertNull(phone.signIn("bernardo", PASSWORD))
        phone.sync(pull = true)
        assertEquals(SyncStatus.SAVED, phone.state.value.sync)
        assertEquals(setOf("gym"), signedIn("laptop").state.value.titles())
    }

    @Test
    fun `a workout in progress stays on its phone, also when the app is closed`() = test {
        val phone = signedIn("phone")
        val draft = Draft(day, "Push", startedAt = 0).add(DraftExercise(1, "Bench press", cardio = false, rest = 60, target = "6–8", listOf(DraftSet(2, "62,5", "8", done = true), DraftSet(3, "62,5"))))
        phone.keepWorkout(draft)
        assertFalse(phone.state.value.unsent, "the account doesn't have it")
        withTimeout(10.seconds) { while (!File(dir, "phone/workout.json").exists()) delay(5.milliseconds) }

        val again = device("phone")
        val kept = again.state.value.workout!!
        fun Draft.words() = "$title, $startedAt, $progress, " + exercises.joinToString { "${it.name} ${it.rest} ${it.target} " + it.sets.map { set -> set.copy(key = 0) } }
        assertEquals(draft.words(), kept.words())

        again.keepWorkout(null)
        withTimeout(10.seconds) { while (File(dir, "phone/workout.json").exists()) delay(5.milliseconds) }
        assertNull(device("phone").state.value.workout)
    }

    @Test
    fun `signing out clears the phone but never drops an unsent change by itself`() = test {
        val phone = signedIn("phone")
        phone.quickAdd("gym 18h", "a")
        phone.until { sync == SyncStatus.SAVED }
        server.stop()
        phone.quickAdd("run 7h", "b")
        phone.keepWorkout(Draft(day, "Legs"))
        assertEquals(Dashboard.SignOut.UNSENT, phone.signOut())
        assertEquals(Dashboard.SignOut.FAILED, phone.signOut(everywhere = true, discard = true))
        assertEquals(setOf("gym", "run"), phone.state.value.titles())
        assertEquals(Dashboard.SignOut.DONE, phone.signOut(discard = true))
        assertEquals(emptyList(), File(dir, "phone").list()!!.toList())
        assertFalse(device("phone").state.value.signedIn)
    }
}
