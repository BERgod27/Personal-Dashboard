package com.bergod27.day

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.bergod27.day.core.Dashboard
import com.bergod27.day.core.MEALS
import com.bergod27.day.core.PLANNER
import com.bergod27.day.core.RealServer
import com.bergod27.day.core.blankPlanner
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupTest : AppTest("2026-12-31T20:10") {
    private val planner = parse(
        """{"schema":1,"events":[{"id":"e1","title":"Jantar de ano novo","date":"2026-12-31","start":"20:30","end":"","category":"personal","weekly":false,"notes":""}],
        "tasks":[{"id":"t1","title":"Comprar passas","due":null,"done":false,"doneAt":null,"category":"personal","notes":"12 por pessoa","created":"2026-12-30T10:00:00.000Z"}],
        "notes":{"2026-12-31":"Feliz ano novo"},"modules":{"workout":{"sessions":[{"id":"w1","date":"2026-12-30","title":"Push","exercises":[]}]}}}""",
    )
    private val meals = parse("""{"version":1,"log":{},"water":{"2026-12-31":750}}""")
    private val laptop by lazy { device("laptop").also { runBlocking { it.signIn(RealServer.USER, RealServer.PASSWORD) } } }

    private fun Dashboard.fill() { edit(PLANNER) { planner }; edit(MEALS) { meals } }
    private fun openBackup() { named("Account").performClick(); button("Data and backup").performClick() }

    @Test
    fun `copy everything, erase it, and put it back`() {
        val phone = signedIn { it.fill() }
        named("Done: Comprar passas").assertExists()
        openBackup()
        picture("backup")
        button("Copy backup").performClick()
        waitFor("Copied. Paste it somewhere safe")
        val copy = "${ApplicationProvider.getApplicationContext<Context>().getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text}"

        tap(button("Erase everything"))
        waitFor("Copy a backup first if you might want them back.")
        picture("backup-erase")
        button("Erase all data").performClick()
        waitFor("Data and backup", gone = true)
        named("Done: Comprar passas").assertDoesNotExist()
        phone.until { !unsent }
        laptop.start()
        laptop.until { planner == blankPlanner() && "${this.meals}" != "{}" } // a device that has just started is blank too
        assertEquals("the meals stay", meals, laptop.state.value.meals)

        openBackup()
        tap(button("Restore"))
        waitFor("Paste a backup or choose a file first.")
        field("Backup to restore").performTextInput(copy.dropLast(5))
        tap(button("Restore"))
        waitFor("Could not read that backup. Check that you pasted all of it.")
        picture("backup-half")
        field("Backup to restore").performTextReplacement(copy)
        tap(button("Restore"))
        waitFor("It has 1 event, 1 task, 1 note and 1 workout.")
        picture("backup-restore")
        button("Cancel").performClick()
        assertEquals(blankPlanner(), phone.state.value.planner)
        tap(button("Restore"))
        button("Replace my data").performClick()
        waitFor("Restored.")
        button("Close").performClick()
        named("Done: Comprar passas").assertExists()
        laptop.start()
        laptop.until { planner == this@BackupTest.planner }
    }

    @Test
    fun `keep a backup as a file, and choose it again`() {
        val phone = signedIn { it.fill() }
        openBackup()
        button("Save backup file").performClick()
        waitFor("The phone’s Files app is turned off.")
        picked = File(dir, "dashboard-backup.json")
        button("Save backup file").performClick()
        waitFor("Saved.")
        phone.edit(PLANNER) { blankPlanner() }
        tap(button("Choose file"))
        waitFor("It has 1 event, 1 task, 1 note and 1 workout.")
        button("Replace my data").performClick()
        waitFor("Restored.")
        assertEquals(planner, phone.state.value.planner)

        picked = File(dir, "photo.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        tap(button("Choose file"))
        waitFor("That file is not a dashboard backup.")
        picked = File(dir, "gone.json")
        tap(button("Choose file"))
        waitFor("That file is not a dashboard backup.")
        assertEquals(planner, phone.state.value.planner)
    }
}
