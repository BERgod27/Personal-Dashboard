package com.bergod27.day.core

import java.time.DateTimeException
import java.time.LocalDate

/** What a quick add line means: an event when it has a time, a task when it doesn't. */
data class QuickItem(
    val title: String,
    val date: LocalDate,
    val start: String?,
    val end: String?,
    val category: Category,
    val weekly: Boolean,
) {
    val isEvent: Boolean get() = start != null
}

/**
 * Reads one line of text the way js/core.js does (WebParityTest compares the two):
 *
 *     "Calculus 9:00-10:30 #uni weekly"  a weekly event
 *     "gym 18h tomorrow"                 an event at 18:00
 *     "buy oats"                         a task due on [day], the day on screen
 *
 * The patterns spell out [0-9] and a plain space, because \d, \s and \w match more on Android
 * than in a browser.
 */
fun parseQuickAdd(text: String, day: LocalDate, today: LocalDate): QuickItem {
    var date = day
    var dateSet = false
    var category: Category? = null
    var weekly = false
    var start: String? = null
    var end: String? = null

    var s = " " + text.map { if (it.isWhitespace() || it == '\uFEFF') ' ' else it }.joinToString("") + " "

    s = TAG.replace(s) { m -> Category.fromWord(m.groupValues[1])?.let { category = it }; " " }
    s = s.take(WEEKLY) { weekly = true; true }
    s = s.take(TODAY) { date = today; dateSet = true; true }
    s = s.take(TOMORROW) { date = today.plusDays(1); dateSet = true; true }

    s = s.take(DAY_MONTH) { m ->
        val (dd, mm, yyyy) = m.destructured
        val year = yyyy.toIntOrNull() ?: today.year
        val found = dateOf(year, mm.toInt(), dd.toInt()) ?: return@take false
        // Without a year it is the next such day; 29/02 becomes 1 March in a year without one.
        date = if (yyyy.isEmpty() && found < today) dateOf(year + 1, mm.toInt(), dd.toInt()) ?: LocalDate.of(year + 1, 3, 1) else found
        dateSet = true
        true
    }

    s = s.take(WEEKDAY) { m ->
        val (prefix, name) = m.destructured
        val index = WEEKDAYS.indexOfFirst { fold(name) in it }
        val from = if (dateSet) date else today
        date = from.plusDays(((index - from.weekday + 7) % 7).toLong())
        dateSet = true
        if (prefix.startsWith("every", ignoreCase = true)) weekly = true
        true
    }

    s = s.take(TIME_RANGE) { m ->
        val (h1, m1, ap1, h2, m2, ap2) = m.destructured
        val a = time(h1, m1, ap1.ifEmpty { ap2 }) ?: return@take false
        val b = time(h2, m2, ap2) ?: return@take false
        start = a
        end = b
        true
    }

    if (start == null) {
        s = s.take(SINGLE_TIME) { m ->
            val (h, mm, _, ampm, bareHour) = m.destructured
            val t = time(h.ifEmpty { bareHour }, mm, ampm) ?: return@take false
            start = t
            end = clock(minutes(t)!! + 60)
            true
        }
    }

    val title = s.replace(SPACES, " ").trim()
    return QuickItem(title, date, start, end, category ?: Category.guess(title), weekly)
}

/** English and Portuguese weekday names, Monday first. */
private val WEEKDAYS = listOf(
    listOf("monday", "mon", "segunda", "seg"),
    listOf("tuesday", "tue", "tues", "terca", "ter"),
    listOf("wednesday", "wed", "quarta", "qua"),
    listOf("thursday", "thu", "thur", "thurs", "quinta", "qui"),
    listOf("friday", "fri", "sexta", "sex"),
    listOf("saturday", "sat", "sabado", "sab"),
    listOf("sunday", "sun", "domingo", "dom"),
)

private fun pattern(text: String) = Regex(text, RegexOption.IGNORE_CASE)

private const val TIME = "([0-9]{1,2})(?:[h:.]([0-9]{2})|h)? *(am|pm)?"
private val TAG = Regex("#([A-Za-z0-9_À-ÿ\\-]+)")
private val WEEKLY = pattern(" (?:weekly|every week|semanal|todas as semanas)(?= )")
private val TODAY = pattern(" (?:today|hoje)(?= )")
private val TOMORROW = pattern(" (?:tomorrow|amanh[aã])(?= )")
private val DAY_MONTH = Regex(" ([0-9]{1,2})/([0-9]{1,2})(?:/([0-9]{4}))?(?= )")
private val WEEKDAY = pattern(" (every +|on +|[àa]s? +)?(${WEEKDAYS.flatten().joinToString("|")})(?:-feira)?\\.?(?= )")
private val TIME_RANGE = pattern(" (?:from +|das +)?$TIME *(?:-|–|to|até|ate|às|as) *$TIME(?= )")
private val SINGLE_TIME = pattern(" (?:at +|[àa]s +)?([0-9]{1,2})(?:[h:.]([0-9]{2})|(h)| *(am|pm))(?= )| (?:at|[àa]s) +([0-9]{1,2})(?= )")
private val SPACES = Regex(" +")

/** Cuts the first match out of the line, unless [use] turns it down. */
private inline fun String.take(regex: Regex, use: (MatchResult) -> Boolean): String {
    val match = regex.find(this) ?: return this
    return if (use(match)) replaceRange(match.range, " ") else this
}

private fun time(hour: String, minute: String, ampm: String): String? {
    var h = hour.toInt()
    val m = minute.toIntOrNull() ?: 0
    if (ampm.equals("pm", ignoreCase = true) && h < 12) h += 12
    if (ampm.equals("am", ignoreCase = true) && h == 12) h = 0
    return if (h > 23 || m > 59) null else clock(h * 60 + m)
}

private fun dateOf(year: Int, month: Int, day: Int): LocalDate? = try {
    LocalDate.of(year, month, day)
} catch (e: DateTimeException) {
    null
}
