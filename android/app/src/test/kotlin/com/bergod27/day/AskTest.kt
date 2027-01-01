package com.bergod27.day

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.bergod27.day.core.Dashboard
import com.bergod27.day.core.Meals
import com.bergod27.day.core.ModelState
import com.bergod27.day.core.RealServer
import com.bergod27.day.core.Workouts
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** Ask tutor on the screen, and what it saves. What a message means is TutorTest's part: there it is compared with the website. */
class AskTest : AppTest("2026-12-30T20:57") {
    private val today = now.toLocalDate()
    private val here = ModelState.Here(about = "last answer in 1.2 s on the graphics chip")
    private fun ask() = named("Ask the tutor").performClick()
    private fun say(text: String) = field("Your message").run { performTextReplacement(text); performImeAction() }
    private fun Dashboard.eaten() = Meals(state.value.meals).eaten(today).kcal

    @Test
    fun `get the model, say what happened, and find it filled in`() {
        val phone = signedIn()
        ask()
        waitFor("It only uses Wi-Fi.")
        picture("ask-setup")
        button("Download 2.5 GB").performClick()
        waitFor("0 MB of 2.5 GB · waiting for Wi-Fi")
        button("Cancel").performClick()
        model.state.value = ModelState.Missing(metered = true)
        button("Use mobile data").performClick()
        model.state.value = ModelState.Downloading(1_190_000_000, model.size, "about 4 min left")
        waitFor("1.2 GB of 2.5 GB · about 4 min left")
        picture("ask-download")
        goBack()
        named("Ask the tutor, download at 47%").performClick()
        model.state.value = here
        waitFor("Gemma 4 E2B, 2.5 GB on this phone, last answer in 1.2 s on the graphics chip.")

        button("bench press 3x8 at 60 kg").performClick()
        field("Your message").assertTextContains("bench press 3x8 at 60 kg")   // to change it before it is sent
        model.picks("2 eggs and 80 g of oats for breakfast", "log_food" to mapOf("day" to "today", "meal" to "breakfast", "items" to listOf(mapOf("food" to "eggs", "quantity" to 2.0, "unit" to "piece"), mapOf("food" to "oats", "quantity" to 80.0, "unit" to "g"))))
        say("2 eggs and 80 g of oats for breakfast")
        waitFor("80 g · 303 kcal · Breakfast")
        assertEquals(446.0, phone.eaten(), 1.0)
        named("Undo Ovo (1 grande ≈ 50 g)").performClick()
        waitFor("Taken back")
        assertEquals(303.0, phone.eaten(), 1.0)
        named("Add back Ovo (1 grande ≈ 50 g)").performClick()
        waitFor("Taken back", gone = true)
        say("no, it was 100 g of oats")
        waitFor("Changed")
        assertEquals(522.0, phone.eaten(), 1.0)

        model.picks("bench press 3x8", "log_sets" to mapOf("exercise" to "bench press", "sets" to 3.0, "reps" to 8.0))
        say("bench press 3x8")
        waitFor("What weight?")
        field("kg").performTextInput("62,5")
        named("Add Bench press").performClick()
        waitFor("3 × 8 at 62.5 kg")
        model.picks("comi uma francesinha com molho", "log_food" to mapOf("day" to "today", "items" to listOf(mapOf("food" to "francesinha", "quantity" to 1.0, "unit" to "piece"), mapOf("food" to "molho", "quantity" to 1.0, "unit" to "piece"))))
        say("comi uma francesinha com molho")
        waitFor("“Molho” is not in your food list. Is it one of these?")
        picture("ask-chat")
        named("Add Molho de soja").performClick()
        waitFor("Is it one of these?", gone = true)
        assertEquals(1910.0, phone.eaten(), 1.0)

        model.picks("what have I eaten today?", "look_up" to mapOf("what" to "meals", "day" to "today"))
        say("what have I eaten today?")
        waitFor("Open Refeições")
        button("Open Refeições").performClick()
        waitFor("Tutor", gone = true)
        screen.onNode(hasText("Refeições") and isSelectable()).assertIsSelected()
        scrollTo("Francesinha")

        ask()
        model.says("Comeste 1910 kcal hoje.", about = "quantas calorias comi")
        say("quantas calorias comi")
        waitFor("Comeste 1910 kcal hoje.")
        goBack()

        phone.until { !unsent }
        val laptop = device("laptop")
        runBlocking { laptop.signIn(RealServer.USER, RealServer.PASSWORD) }
        laptop.start()
        laptop.until { loaded }
        assertEquals(1910.0, laptop.eaten(), 1.0)
        assertEquals(listOf("Bench press"), Workouts(laptop.state.value.planner).all.single().exercises.map { it.name })
        assertEquals("the chat stays on this phone", emptyList<Any>(), laptop.state.value.chat)
    }

    @Test
    fun `stop a message, come back to the chat, and start again`() {
        val phone = signedIn()
        model.state.value = here
        ask()
        field("Your message").performTextInput("half a thought")
        goBack()
        waitFor("Schedule")
        ask()
        field("Your message").assertTextContains("half a thought")
        say("something it thinks about forever")   // the model was not told what to pick
        waitFor("Working on it…")
        named("Stop").performClick()
        waitFor("Working on it…", gone = true)
        field("Your message").assertTextContains("something it thinks about forever")
        assertEquals(emptyList<Any>(), phone.state.value.chat)

        model.picks("bebi 2 copos de água", "log_water" to mapOf("ml" to 500.0))
        say("bebi 2 copos de água")
        waitFor("Water")
        named("Close").performClick()
        ask()
        waitFor("Water")
        named("New chat").performClick()
        waitFor("Tell me, or ask me")
        assertEquals("what it filled in stays", 500.0, Meals(phone.state.value.meals).water(today), 0.0)

        button("Remove it").performClick()
        waitFor("Your entries stay. To use the tutor here again, you would download 2.5 GB again.")
        screen.onAllNodes(hasText("Remove it") and hasClickAction())[1].performClick()
        waitFor("Set up the tutor on this phone")
    }
}
