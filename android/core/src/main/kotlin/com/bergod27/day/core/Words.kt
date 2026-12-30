package com.bergod27.day.core

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// Dates and numbers in words, in English like the rest of the page they are on.

private fun format(pattern: String) = DateTimeFormatter.ofPattern(pattern, Locale.UK)
private val LONG_DAY = format("EEEE d MMMM")
private val WEEKDAY_AND_DATE = format("EEEE d MMM")
private val SHORT_DAY = format("EEE d MMM")
private val MONTH_DAY = format("d MMM")
private val FULL_DATE = format("d MMM yyyy")
private val MONTH_YEAR = format("MMMM yyyy")
private val WEEKDAY = format("EEEE")
private val SHORT_WEEKDAY = format("EEE")
private val MONTH = format("MMMM")
private val SHORT_MONTH = format("MMM")

fun longDay(day: LocalDate): String = LONG_DAY.format(day)
fun weekdayAndDate(day: LocalDate): String = WEEKDAY_AND_DATE.format(day)
fun shortDay(day: LocalDate): String = SHORT_DAY.format(day)
fun monthDay(day: LocalDate): String = MONTH_DAY.format(day)
fun fullDate(day: LocalDate): String = FULL_DATE.format(day)
fun monthYear(day: LocalDate): String = MONTH_YEAR.format(day)
fun weekday(day: LocalDate): String = WEEKDAY.format(day)
fun shortWeekday(day: LocalDate): String = SHORT_WEEKDAY.format(day)
fun month(day: LocalDate): String = MONTH.format(day)
fun shortMonth(day: LocalDate): String = SHORT_MONTH.format(day)

fun relativeDay(day: LocalDate, today: LocalDate): String? = when (day) {
    today -> "Today"
    today.plusDays(1) -> "Tomorrow"
    today.minusDays(1) -> "Yesterday"
    else -> null
}

fun dayLabel(day: LocalDate, today: LocalDate): String = relativeDay(day, today) ?: shortDay(day)

/** "Today", "Yesterday", "3 days ago" or, from a week on, the date. */
fun daysAgo(day: LocalDate, today: LocalDate): String {
    val days = today.toEpochDay() - day.toEpochDay()
    return if (days in 2..6) "$days days ago" else if (days in 0..1) relativeDay(day, today)!! else shortDay(day)
}

fun plural(count: Int, one: String, many: String = one + "s"): String = "$count ${if (count == 1) one else many}"

/** "6" and "7.5", without needless zeros. */
internal fun plain(value: Double): String = value.toBigDecimal().stripTrailingZeros().toPlainString()

/** "14,220" */
internal fun whole(value: Double): String = String.format(Locale.UK, "%,d", roundTo(value).toLong())
