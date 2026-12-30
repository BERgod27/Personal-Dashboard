package com.bergod27.day

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.bergod27.day.core.MEALS
import com.bergod27.day.core.Meals
import com.bergod27.day.core.PLANNER
import com.bergod27.day.core.Planner
import com.bergod27.day.core.RealServer
import com.bergod27.day.core.SyncStatus
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class TodayTest : AppTest("2026-10-05T11:42") {
    private val today = now.toLocalDate()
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

        phone.until { sync == SyncStatus.SAVED && Planner(planner).note(today).isNotEmpty() }
        val laptop = device("laptop")
        runBlocking { laptop.signIn(RealServer.USER, RealServer.PASSWORD) }
        laptop.start()
        val there = laptop.until { loaded }
        val planner = Planner(there.planner)
        assertEquals(listOf("gym" to "18:00"), planner.events.map { it.title to it.start })
        assertEquals(listOf("buy oats" to true), planner.tasks.map { it.title to it.done })
        assertEquals("Bring the calculator.", planner.note(today))
        assertEquals(250.0, Meals(there.meals, emptyMap()).water(today), 0.0)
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
    fun `signing out does not lose anything`() {
        val phone = signedIn()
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
        pictures("today", 4)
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
