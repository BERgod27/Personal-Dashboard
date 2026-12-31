package com.bergod27.day

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.bergod27.day.core.Dashboard
import com.bergod27.day.core.UniConnections
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

class UniTest : AppTest("2026-09-29T10:20") {
    @Test
    fun `connect a timetable by hand, and find it on the page`() {
        signedIn()
        button("Uni").performClick()
        waitFor("Not connected yet")
        button("Connect Moodle and SIGARRA").performClick()
        screen.waitUntil(10_000) { runCatching { button("Save and sync").assertIsEnabled() }.isSuccess }
        field("Username").performTextInput("not a username")
        button("Save and sync").performClick()
        waitFor("That SIGARRA username looks wrong")
        field("Username").performTextClearance()
        tap(screen.onNodeWithText("Type the timetable by hand instead"))
        field("One class per line: day, start, end, course, type, room, teacher").performTextInput("Mon,08:30,10:30,ES,TP,B208,ABC")
        button("Save and sync").performClick()
        waitFor("Synced: ")
        button("Close").performClick()
        waitFor("from your timetable")
        screen.onNodeWithText("Synced ", substring = true).assertExists()
    }

    @Test
    fun `see the week, another day and a deadline`() {
        signedIn { phone -> pushSample(phone) }
        button("Uni").performClick()
        waitFor("Example Student")
        waitFor("Now · ends in 40 min")
        pictures("uni", 4)

        tap("Wednesday 30 September, 2 classes")
        screen.onNodeWithText("Theory-practical · JMS", substring = true).assertExists()
        tap("Next week")
        screen.onNodeWithText("5 Oct – 11 Oct", substring = true).assertExists()
        tap("Next week")
        waitFor("No classes on Wednesday 14 Oct.")
        tap(button("Projeto 1: entrega A1 is due"))
        assertEquals(listOf("https://moodle.up.pt/"), opened)
    }

    @Test
    @Config(qualifiers = "+land")
    fun `a turned phone shows the whole week`() {
        signedIn { phone -> pushSample(phone) }
        button("Uni").performClick()
        waitFor("Example Student")
        named("08:30–10:00, Análise Matemática, Theory-practical · JMS, B209").performScrollTo().assertExists()
        pictures("uni-week", 3)
    }

    /** The website's example data, sent the way the script on a home computer does it. */
    private fun pushSample(phone: Dashboard) = runBlocking {
        val sample = parse(File("../../modules/uni/sample/uni.sample.json").readText())
        server.push(UniConnections(phone).newKey(), JsonObject(sample + sample.getValue("finance").jsonObject))
    }
}
