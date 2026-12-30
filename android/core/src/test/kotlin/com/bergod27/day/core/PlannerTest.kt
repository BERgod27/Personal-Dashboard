package com.bergod27.day.core

import java.time.Instant
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject

class PlannerTest {
    private val monday = LocalDate.parse("2026-10-05")
    private val now = Instant.parse("2026-10-05T14:50:00Z")
    private val draft = ItemDraft(Kind.EVENT, "Calculus", Category.UNI, monday, "09:00", "10:30", weekly = true, notes = "")

    @Test
    fun `quick add saves the fields the web app saves`() {
        val doc = EMPTY.add(parseQuickAdd("Calculus 9:00-10:30 #uni weekly", monday, monday), "a", now)
            .add(parseQuickAdd("buy oats", monday, monday), "b", now)
        assertEquals(
            """{"events":[{"id":"a","title":"Calculus","date":"2026-10-05","start":"09:00","end":"10:30","category":"uni","weekly":true,"notes":""}],""" +
                """"tasks":[{"id":"b","title":"buy oats","due":"2026-10-05","done":false,"doneAt":null,"created":"2026-10-05T14:50:00.000Z","category":"personal","notes":""}]}""",
            doc.toString(),
        )
    }

    @Test
    fun `an edit keeps every field this app does not know`() {
        val doc = parseObject("""{"schema":1,"later":[1.50],"events":[{"id":"a","title":"Old","date":"2026-10-05","start":"08:00","end":"09:00","until":"2027-01-01","colour":"red","sample":true}],"modules":{"x":{"y":1}}}""")!!
        val saved = doc.save(draft, "a", Kind.EVENT, monday, "new", now)
        assertEquals("""{"schema":1,"later":[1.50],"events":[{"id":"a","title":"Calculus","date":"2026-10-05","start":"09:00","end":"10:30","until":"2027-01-01","colour":"red","category":"uni","notes":"","weekly":true}],"modules":{"x":{"y":1}}}""", saved.toString())
    }

    @Test
    fun `an end before the start becomes an hour`() {
        val event = Planner(EMPTY.save(draft.copy(start = "14:00", end = "13:00"), null, Kind.EVENT, monday, "a", now)).events.single()
        assertEquals("15:00", event.end)
    }

    @Test
    fun `an event turned into a task moves to the other list`() {
        val event = EMPTY.save(draft, null, Kind.EVENT, monday, "a", now)
        val planner = Planner(event.save(draft.copy(kind = Kind.TASK, date = null), "a", Kind.EVENT, monday, "b", now))
        assertTrue(planner.events.isEmpty())
        assertEquals("b" to null, planner.tasks.single().let { it.id to it.due })
    }

    @Test
    fun `a weekly event can skip one day`() {
        val doc = EMPTY.save(draft, null, Kind.EVENT, monday, "a", now)
        fun days(d: JsonObject) = (0L..3L).map { monday.plusWeeks(it) }.filter { Planner(d).events.single().occursOn(it) }.map { it.dayOfMonth }
        assertEquals(listOf(5, 12, 19, 26), days(doc))
        val skipped = doc.skipDay("a", monday.plusWeeks(1))
        assertEquals(listOf(5, 19, 26), days(skipped))
        assertEquals(listOf(19, 26), days(skipped.skipDay("a", monday)), "the first day moves past the one already skipped")
    }

    @Test
    fun `ticking a task off keeps it on today only`() {
        val doc = EMPTY.add(parseQuickAdd("buy oats", monday.minusDays(3), monday), "a", now).setDone("a", true, now)
        val task = Planner(doc).tasks.single()
        assertTrue(task.done)
        assertTrue(task.showsOn(monday, today = monday))
        assertFalse(task.showsOn(monday.plusDays(1), today = monday.plusDays(1)))
        assertFalse(Planner(doc.setDone("a", false, now)).tasks.single().done)
    }

    @Test
    fun `notes, samples, deletes and water`() {
        val noted = EMPTY.setNote(monday, "Bring the calculator")
        assertEquals("Bring the calculator", Planner(noted).note(monday))
        assertEquals("""{"notes":{}}""", noted.setNote(monday, "  ").toString())

        val doc = parseObject("""{"events":[{"id":"a","sample":true},{"id":"b"}],"tasks":[{"id":"c","sample":true}]}""")!!
        assertEquals("""{"events":[{"id":"b"}],"tasks":[]}""", doc.removeSamples().toString())
        assertEquals("""{"events":[{"id":"a","sample":true}],"tasks":[{"id":"c","sample":true}]}""", doc.delete(Kind.EVENT, "b").toString())

        assertEquals("""{"water":{"2026-10-05":250}}""", EMPTY.addWater(monday, 250.0).toString())
        assertEquals("""{"water":{}}""", EMPTY.addWater(monday, 250.0).addWater(monday, -250.0).toString())
    }

    @Test
    fun `one broken record does not hide the others`() {
        val doc = parseObject("""{"events":[null,{"id":"a","date":"soon"},{"id":"b","title":"Fine","date":"2026-10-05","start":"25h"}],"tasks":"none"}""")!!
        val events = Agenda(Planner(doc), Meals(EMPTY, emptyMap()), null).events(monday)
        assertEquals(listOf("Fine"), events.map { it.title })
        assertEquals(emptyList(), placeEvents(events))
    }

    @Test
    fun `overlapping events share the width`() {
        fun event(start: String, end: String?) = DayEvent(start, start, start, end, Category.UNI)
        val placed = placeEvents(listOf(event("08:00", "10:00"), event("09:00", "11:00"), event("10:00", "12:00"), event("12:00", null), event("23:00", "01:00")))
        assertEquals(listOf(0 to 2, 1 to 2, 0 to 2, 0 to 1, 0 to 1), placed.map { it.lane to it.lanes })
        assertEquals(12 * 60 + 20, placed[3].to)
        assertEquals(23 * 60 + 20, placed[4].to)
    }
}
