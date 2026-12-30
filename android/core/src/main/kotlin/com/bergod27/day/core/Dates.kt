package com.bergod27.day.core

import java.time.DateTimeException
import java.time.LocalDate

/** "2026-10-05" as a date; null for anything else, so one bad record can't break a day. */
fun parseDate(text: String?): LocalDate? = try {
    text?.let(LocalDate::parse)
} catch (e: DateTimeException) {
    null
}

/** Monday = 0 to Sunday = 6: the week starts on Monday, as in Portugal. */
val LocalDate.weekday: Int get() = dayOfWeek.value - 1

/** "09:30" as minutes since midnight. */
fun minutes(time: String?): Int? {
    val (h, m) = time?.split(":")?.takeIf { it.size >= 2 } ?: return null
    return (h.toIntOrNull() ?: return null) * 60 + (m.toIntOrNull() ?: return null)
}

/** Minutes since midnight as "09:30", kept inside the day. */
fun clock(minutes: Int): String {
    val m = minutes.coerceIn(0, 24 * 60 - 1)
    return "${(m / 60).toString().padStart(2, '0')}:${(m % 60).toString().padStart(2, '0')}"
}
