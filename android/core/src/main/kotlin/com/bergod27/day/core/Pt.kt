package com.bergod27.day.core

import java.math.RoundingMode
import java.time.LocalDate
import kotlin.math.abs

/** Dates and numbers in Portuguese, for Refeições. Words.kt has the English ones. */
object Pt {
    private val DAYS = listOf("segunda", "terça", "quarta", "quinta", "sexta", "sábado", "domingo")
    private val MONTHS = listOf("janeiro", "fevereiro", "março", "abril", "maio", "junho", "julho", "agosto", "setembro", "outubro", "novembro", "dezembro")

    /** "segunda-feira, 28 de dezembro" */
    fun longDay(day: LocalDate): String = "${DAYS[day.weekday]}${if (day.weekday < 5) "-feira" else ""}, ${date(day)}"

    /** "28 de dezembro" */
    fun date(day: LocalDate): String = "${day.dayOfMonth} de ${MONTHS[day.monthValue - 1]}"

    /** "28/12" */
    fun shortDate(day: LocalDate): String = "${day.dayOfMonth}/${day.monthValue.toString().padStart(2, '0')}"

    /** "28/12/2026" */
    fun fullDate(day: LocalDate): String = "${shortDate(day)}/${day.year}"

    /** "segunda, 28/12" */
    fun shortDay(day: LocalDate): String = "${DAYS[day.weekday]}, ${shortDate(day)}"

    /** "Seg" */
    fun weekday(day: LocalDate): String = DAYS[day.weekday].take(3).replaceFirstChar { it.uppercase() }

    /** "1250" */
    fun whole(value: Double): String = Math.round(value).toString()

    /** "74,5" and "75": at most [decimals] after the comma. */
    fun number(value: Double, decimals: Int = 1): String =
        value.toBigDecimal().setScale(decimals, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().replace('.', ',')

    /** A number as it was typed, with a comma or a point; null for anything else. */
    fun parse(typed: String): Double? = typed.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }

    /** "+0,3" or "−0,3" */
    fun signed(value: Double, decimals: Int = 1): String = (if (value > 0) "+" else if (value < 0) "−" else "") + number(abs(value), decimals)
}
