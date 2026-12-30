package com.bergod27.day

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.bergod27.day.core.Dashboard
import com.bergod27.day.core.Muscle
import com.bergod27.day.core.PLANNER
import com.bergod27.day.core.Workouts
import com.bergod27.day.core.weekday
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

class WorkoutsTest : AppTest("2026-12-28T11:42") {
    @Test
    fun `do a workout again, with the rest timer`() {
        val phone = signedIn(::log)
        openWorkouts()
        waitFor("14,220 kg")
        pictures("workouts", 3)
        swipeUp(-1500)
        tap(button("Repeat Legs"))
        waitFor("Workout in progress")
        nth("Set 1 done").performClick()   // with last time's numbers
        waitFor("Rest · Squat")
        waitFor("945 kg")
        pictures("workouts-live", 4)
        swipeUp(-2000)

        now = now.plusSeconds(30)
        waitFor("1:00")
        named("15 seconds more").performClick()
        waitFor("1:15")
        now = now.plusSeconds(75)
        waitFor("Rest over · next set")

        nth("Weight, set 2").performTextInput("112,5")
        nth("Set 2 done").performClick()
        waitFor("Rest · Squat")
        button("Skip").performClick()
        nth("Set 3").performClick()
        waitFor("W")
        nth("Remove set 3").performClick()
        button("Undo").performClick()
        nth("Set 3, warm-up").assertExists()
        nth("Remove set 3").performClick()

        button("History").performClick()
        button("Resume").performClick()
        now = now.plusMinutes(40)
        waitFor("41:45")
        button("Finish").performClick()
        waitFor("Workout saved · 1 new PR")
        waitFor("16 workouts")
        val saved = phone.workouts().all.first()
        assertEquals("Legs, 42 min, Squat: 112.5 kg × 8", "${saved.title}, ${phone.workouts().timeSpent(saved)}, ${saved.exercises.single().let { "${it.name}: ${phone.workouts().bestSet(it)}" }}")
        assertEquals(null, phone.state.value.workout)
    }

    @Test
    fun `build a workout from the library and a new exercise`() {
        val phone = signedIn()
        openWorkouts()
        scrollTo("it becomes a routine you can start again")
        tap(button("Start empty workout"))
        field("Workout name").performTextInput("Arms")
        button("Finish").performClick()
        waitFor("Fill in at least one set first")

        tap(button("Add exercise"))
        waitFor("Popular")
        picture("workouts-library")
        field("Search exercises").performTextInput("barbell curl")
        named("How to do Barbell curl").performClick()
        waitFor("Biceps · also forearms")
        waitFor("1.")
        picture("workouts-how-to")
        button("Barbell curl").performClick()
        waitFor("No exercises yet", gone = true)

        tap(button("Add exercise"))
        tap(button("Forearms"))
        field("Search exercises").performTextInput("Towel hang")
        button("Add “Towel hang”").performClick()
        waitFor("Forearms")
        assertEquals("Barbell curl, Towel hang", phone.state.value.workout!!.exercises.joinToString { it.name })
        assertEquals(Muscle.FOREARMS, phone.workouts().muscle("towel hang"))

        nth("Set 1 done").performClick()
        waitFor("Enter the reps first")
        nth("Reps, set 1").performTextInput("12")
        nth("Set 1 done").performClick()
        tap("More for Barbell curl")
        button("Move down").performClick()
        assertEquals("Towel hang, Barbell curl", phone.state.value.workout!!.exercises.joinToString { it.name })
        tap("More for Towel hang")
        button("Remove").performClick()
        waitFor("Towel hang removed")
        swipeUp(400)
        tap(button("Discard workout"))
        waitFor("Discard “Arms”? Nothing will be saved.")
        screen.onAllNodes(hasText("Discard workout") and hasClickAction()).onLast().performClick()
        waitFor("Start empty workout")
        assertEquals(null, phone.state.value.workout)
    }

    @Test
    fun `correct an old workout, and delete one`() {
        val phone = signedIn(::log)
        openWorkouts()
        button("History").performClick()
        waitFor("15 workouts")
        pictures("workouts-history", 2)
        swipeUp(-600)
        named("Saturday 26 December, 1 workout").performClick()
        waitFor("Show all")
        nth("Edit workout").performClick()
        waitFor("Editing workout")
        nth("Reps, set 1").performTextInput("5")
        button("Save").performClick()
        waitFor("Changes saved")
        assertEquals("125 kg × 7", phone.workouts().let { log -> log.bestSet(log.all[1].exercises[0]) })

        nth("Delete workout").performClick()
        waitFor("Delete “Pull” from Saturday 26 December?")
        screen.onNode(hasText("Delete workout")).performClick()
        waitFor("Workout deleted")
        waitFor("14 workouts")
        assertEquals(32, phone.workouts().all.size)
    }

    @Test
    fun `see the progress of an exercise`() {
        signedIn(::log)
        openWorkouts()
        button("Progress").performClick()
        waitFor("33 days trained in the last 17 weeks")
        pictures("workouts-progress", 6)
        tap(button("Barbell curl"))
        waitFor("first logged 31 Oct 2026")
        pictures("workouts-exercise", 2)
        tap(button("Volume"))
        waitFor("Per session")
        swipeUp(-900)
        button("All exercises").performClick()
        waitFor("33 days trained in the last 17 weeks", gone = true)   // back where the list was
        button("Barbell curl").assertExists()
    }

    @Test
    fun `change the settings and bring in a spreadsheet`() {
        val phone = signedIn(::log)
        openWorkouts()
        button("Settings").performClick()
        pictures("workouts-settings", 2)
        swipeUp(-600)
        tap("Units: Kilograms (kg, km)")
        button("Pounds (lb, mi)").performClick()
        tap("Default rest: 1:30 min")
        button("2:00 min").performClick()
        tap(field("Backup text"))
        field("Backup text").performTextInput("Date,Exercise Name,Set Order,Weight,Reps\n2026-01-05,Front squat,1,60,8")
        tap(button("Import pasted text"))
        waitFor("Imported 1 workout")
        val log = phone.workouts()
        assertEquals("lb, 120 s, 34 workouts, the first with Front squat", "${log.unit}, ${log.rest} s, ${log.all.size} workouts, the first with ${log.all.last().exercises[0].name}")
    }

    @Test
    @Config(qualifiers = "+land")
    fun `turned, with a workout in progress`() {
        signedIn(::log)
        openWorkouts()
        pictures("workouts-wide", 2)
        swipeUp(-600)
        tap(button("Repeat Legs"))
        waitFor("Workout in progress")
        pictures("workouts-wide-live", 2)
        nth("Set 1 done").performClick()
        waitFor("Rest · ")
        picture("workouts-wide-rest")
        swipeUp(-600)
        button("History").performClick()
        pictures("workouts-wide-history", 3)
        scrollTo("Log sessions")
        button("Progress").performClick()
        waitFor("Workouts this week")
        pictures("workouts-wide-progress", 6)
    }

    private fun openWorkouts() {
        button("Workouts").performClick()
        waitFor("Log sessions and track each exercise over time.")
    }

    private fun Dashboard.workouts() = Workouts(state.value.planner)

    /** Something that every exercise or workout has; the first one, unless told otherwise. */
    private fun nth(name: String, index: Int = 0) = screen.onAllNodesWithContentDescription(name)[index]

    /** Nine weeks of push, pull and legs, a little heavier each time. */
    private fun log(phone: Dashboard) = phone.edit(PLANNER) { planner ->
        val plans = listOf(
            "Push" to listOf("Bench press" to 60, "Overhead press" to 40, "Incline dumbbell press" to 22, "Lateral raise" to 8, "Triceps pushdown" to 25),
            "Pull" to listOf("Deadlift" to 100, "Pull-up" to 0, "Barbell row" to 55, "Barbell curl" to 25, "Hammer curl" to 12),
            "Legs" to listOf("Squat" to 80, "Romanian deadlift" to 70, "Leg press" to 140, "Lying leg curl" to 35, "Standing calf raise" to 60),
        )
        val days = (62L downTo 0L).filter { it % 11 != 4L }.map { now.toLocalDate().minusDays(it) }.filter { it.weekday in listOf(0, 2, 4, 5) }
        val sessions = buildJsonArray {
            days.forEachIndexed { i, day ->
                val (title, exercises) = plans[i % 3]
                add(buildJsonObject {
                    put("id", "s$i"); put("date", "$day"); put("title", title); put("createdAt", i); put("duration", 55 + i % 4 * 6)
                    putJsonArray("exercises") {
                        exercises.forEachIndexed { e, (name, weight) ->
                            add(buildJsonObject {
                                put("name", name)
                                putJsonArray("sets") {
                                    repeat(3) { set ->
                                        add(buildJsonObject {
                                            put("weight", if (weight == 0) 0.0 else weight + i / 3 * if (weight > 50) 2.5 else 1.0)
                                            put("reps", 10 - set - (if (e == 0) 2 else 0) + (i + 1) % 2)
                                        })
                                    }
                                }
                            })
                        }
                    }
                })
            }
        }
        JsonObject(planner + ("modules" to buildJsonObject { putJsonObject("workout") { put("version", 1); put("unit", "kg"); put("sessions", sessions) } }))
    }
}
