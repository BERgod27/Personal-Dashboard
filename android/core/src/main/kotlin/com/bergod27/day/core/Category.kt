package com.bergod27.day.core

import java.text.Normalizer
import java.util.Locale

/** The areas of the planner. [id] is what the documents store. */
enum class Category(val id: String, val label: String, private val aliases: List<String>) {
    UNI("uni", "Uni", listOf("uni", "class", "aula", "aulas", "feup", "study", "estudo", "exam", "exame")),
    WORKOUT("workout", "Workout", listOf("workout", "gym", "treino", "ginasio", "run", "corrida", "sport")),
    MEAL("meal", "Meal", listOf("meal", "food", "refeicao", "lunch", "almoco", "dinner", "jantar", "breakfast", "pequeno-almoco")),
    PERSONAL("personal", "Personal", listOf("personal", "pessoal", "me", "home", "casa"));

    companion object {
        fun of(id: String?): Category = entries.find { it.id == id } ?: PERSONAL

        internal fun fromWord(word: String): Category? = fold(word).let { w -> entries.find { w in it.aliases } }

        /** A light guess, so "Gym" or "Almoço" land in the right area without a tag. */
        internal fun guess(title: String): Category =
            fold(title).split(NOT_A_WORD).firstNotNullOfOrNull(::fromWord) ?: PERSONAL

        private val NOT_A_WORD = Regex("[^a-z\\-]+")
    }
}

private val ACCENTS = Regex("[\\u0300-\\u036f]")

/** Lower case without accents, so "Almoço" matches "almoco". */
internal fun fold(text: String): String =
    Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(ACCENTS, "")
