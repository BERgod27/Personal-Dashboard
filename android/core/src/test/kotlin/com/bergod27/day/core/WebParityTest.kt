package com.bergod27.day.core

import java.time.Instant
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** The same input must give the same day on the phone and on the website (tools/web-fixtures.mjs). */
class WebParityTest {
    private val web = parseObject(javaClass.getResource("/web.json")!!.readText())!!
    private val docs = web.obj("docs")!!
    private val meals = Meals(docs.obj("meals")!!)
    private val agenda = Agenda(Planner(docs.obj("planner")!!), meals, docs.obj("uni"))

    private fun JsonObject.day(key: String) = LocalDate.parse(text(key))

    @Test
    fun `quick add reads a line like the web app`() {
        for (run in web.objects("quick")) for (line in run.objects("lines")) {
            val expected = QuickItem(
                line.text("title")!!, line.day("date"), line.text("start"), line.text("end"), Category.of(line.text("category")), line.flag("weekly"),
            )
            val item = parseQuickAdd(line.text("text")!!, run.day("base"), run.day("today"))
            assertEquals(expected, item, "\"${line.text("text")}\" on ${run.text("today")}")
            assertEquals(line.text("kind") == "event", item.isEvent)
        }
    }

    @Test
    fun `the schedule has the same items in the same order`() {
        for (day in web.objects("days")) {
            val expected = day.objects("events").map {
                DayEvent(it.text("id")!!, it.text("title")!!, it.text("start"), it.text("end"), Category.of(it.text("category")), it.flag("weekly"), it.flag("sample"), it.text("source"))
            }
            assertEquals(expected, agenda.events(day.day("date")), day.text("date"))
        }
    }

    @Test
    fun `the task list has the same items`() {
        for (day in web.objects("days")) {
            val expected = day.objects("tasks").map {
                DayTask(it.text("id")!!, it.text("title")!!, parseDate(it.text("due")), it.flag("done"), Category.of(it.text("category")), it.flag("sample"), it.text("source"))
            }
            assertEquals(expected, agenda.tasks(day.day("date"), web.day("today")).map { it.copy(created = "") }, day.text("date"))
        }
    }

    @Test
    fun `a backup of the planner is the same text, and reads back the same`() {
        assertEquals(web.text("backup"), plannerBackup(docs.obj("planner")!!, Instant.parse("2026-10-05T13:50:00Z")))
        assertEquals(web["blankPlanner"], blankPlanner())
        assertEquals("9 events, 8 tasks, 1 note and 2 workouts", contents(docs.obj("planner")!!))
        assertEquals("0 events, 0 tasks, 0 notes and 0 workouts", contents(blankPlanner()))
        for (backup in web.objects("backups")) assertEquals(backup["planner"].takeIf { it != JsonNull }, readPlannerBackup(backup.text("text")!!), backup.text("text"))
    }

    @Test
    fun `the nutrition card adds up the same`() {
        for (day in web.objects("days")) {
            val date = day.day("date")
            val expected = day.obj("meals")!!
            val eaten = meals.eaten(date)
            assertEquals(listOf("kcal", "protein", "carbs", "fat", "water").map { expected.number(it) }, listOf(eaten.kcal, eaten.protein, eaten.carbs, eaten.fat, meals.water(date)).map { roundTo(it) }, "$date")
            val body = expected["body"].takeIf { it != JsonNull } as JsonObject?
            assertEquals(body?.let { Weight(it.number("trend")!!, it.number("kgPerWeek")) }, meals.weight(date), "$date")
        }
        assertEquals(300.0, meals.glass)
        assertEquals(2000.0, meals.waterGoal)
    }
}
