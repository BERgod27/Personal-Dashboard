package com.bergod27.day

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// Dates in words, in English like the rest of the page they are on.

private fun format(pattern: String) = DateTimeFormatter.ofPattern(pattern, Locale.UK)
private val LONG_DAY = format("EEEE d MMMM")
private val WEEKDAY_AND_DATE = format("EEEE d MMM")
private val SHORT_DAY = format("EEE d MMM")
private val WEEKDAY = format("EEEE")
private val SHORT_WEEKDAY = format("EEE")
private val MONTH = format("MMMM")
private val SHORT_MONTH = format("MMM")

fun longDay(day: LocalDate): String = LONG_DAY.format(day)
fun weekdayAndDate(day: LocalDate): String = WEEKDAY_AND_DATE.format(day)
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

fun dayLabel(day: LocalDate, today: LocalDate): String = relativeDay(day, today) ?: SHORT_DAY.format(day)
