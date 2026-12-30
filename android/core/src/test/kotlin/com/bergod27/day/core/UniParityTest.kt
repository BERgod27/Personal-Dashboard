package com.bergod27.day.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Uni page must say the same as the website's, word for word (tools/fixtures/uni.mjs). */
class UniParityTest {
    private val web = parseObject(javaClass.getResource("/uni.json")!!.readText())!!

    @Test
    fun `the page has the same words in the same order`() {
        for (set in web.objects("uni")) {
            val uni = Uni(set.obj("data")!!)
            for (page in set.objects("pages")) {
                val now = LocalDateTime.parse(page.text("now"))
                val day = LocalDate.parse(page.text("day"))
                assertEquals(page.strings("words"), words(uni, now, day), "$now, showing $day")
            }
        }
    }

    @Test
    fun `the timetable opens on today, or on Monday when the weekend is free`() {
        for (set in web.objects("uni")) for (page in set.objects("pages").filter { it.text("now")!! >= "2026-10-10" }) {
            assertEquals(page.text("day"), Uni(set.obj("data")!!).openingDay(LocalDate.parse(page.text("now")!!.take(10))).toString())
        }
    }

    private fun words(uni: Uni, now: LocalDateTime, day: LocalDate): List<String> = buildList {
        fun state(color: Int, vararg states: String?) = add((listOf("cc-$color") + states.filterNotNull()).joinToString(" "))
        fun format(pattern: String, date: LocalDate) = DateTimeFormatter.ofPattern(pattern, Locale.UK).format(date)

        uni.profile.run { addAll(listOf(initials, name, programme, tags)) }
        uni.stats(now).forEach { addAll(listOf(it.label, it.value, it.note)) }
        add(uni.synced)
        uni.problems.forEach { addAll(listOf(it.title, it.text)) }

        addAll(listOf("Timetable", uni.weekLabel(day), "Today"))
        uni.weekOf(day).forEach { addAll(listOf(format("EEE", it), "${it.dayOfMonth}")) }
        if (uni.lessons(day).isEmpty()) add("No classes on ${format("EEEE d MMM", day)}.")
        for (l in uni.lessons(day)) {
            state(l.color, if (l.isNow(now)) "is-now" else if (l.isPast(now)) "is-past" else null)
            addAll(l.time.split("–") + listOf(l.course, l.type))
            if (l.isNow(now)) add(l.left(now))
            addAll(listOf(l.name.orEmpty(), l.detail))
            if (l.room.isNotEmpty()) addAll(listOf("Room", l.room))
        }

        val exams = uni.exams(now)
        add("Exams")
        add(if (exams.isEmpty()) "No exams scheduled." else "${exams.size} coming up")
        for (x in exams) {
            state(x.color, if (x.soon) "is-soon" else null)
            addAll(listOf(format("MMM", x.date), "${x.date.dayOfMonth}", x.course, x.season, x.name, x.detail, x.countdown))
        }
        val deadlines = uni.deadlines(now)
        addAll(listOf("Deadlines", "Next ${Uni.DEADLINE_DAYS} days"))
        if (deadlines.isEmpty()) add("Nothing due in the next ${Uni.DEADLINE_DAYS} days.")
        for (d in deadlines) {
            state(d.color, if (d.late) "is-late" else if (d.soon) "is-soon" else null)
            addAll(listOf(d.course, d.link.orEmpty(), d.title, d.due, d.countdown))
        }

        if (uni.units.isNotEmpty()) addAll(listOf("Course units", uni.unitCount))
        for (u in uni.units) {
            state(u.color)
            addAll(listOf(u.acronym, if (u.grade.isEmpty()) "" else "Grade", u.grade, u.name, u.detail))
        }
        val fees = uni.fees(now)
        if (fees != null || uni.printBalance != null) add("Fees and printing")
        if (fees != null) {
            addAll(listOf("Tuition fees", fees.balance, fees.note))
            fees.unpaid.forEach { addAll(listOf(it.description, it.due.orEmpty(), it.amount)) }
        }
        uni.printBalance?.let { addAll(listOf("Printing balance", it, "Credit left for the faculty printers")) }
    }.map { it.replace('\u00a0', ' ') }.filter { it.isNotEmpty() }
}
