package com.bergod27.day.core

/** An exercise to pick: from the library, or one that was only typed before. */
class FoundExercise internal constructor(
    val name: String, val muscle: Muscle, private val equipment: String, private val count: Int,
    /** Knows how to do it; null for an exercise that is not in the library. */
    val library: LibraryExercise?,
) {
    internal val key = nameKey(name)

    /** What a search looks in. */
    internal val words get() = "$key ${muscle.label} $equipment".lowercase()
    internal val tool get() = equipment.takeIf { it.isNotEmpty() && muscle != Muscle.CARDIO }

    /** "Chest · Barbell" */
    val about: String get() = listOfNotNull(muscle.label, tool).joinToString(" · ")

    /** "11 times"; null when it was never done. */
    val times: String? get() = if (count > 0) plural(count, "time") else null

    internal companion object {
        val MOST_DONE = compareByDescending<FoundExercise> { it.count }.thenBy { it.key }
    }
}

/** What the exercise list shows for a search. */
class ExerciseSearch internal constructor(
    /** What the matches are done with, the most common first; empty when there is nothing to choose. */
    val equipment: List<String>,
    /** The equipment the list is limited to. */
    val only: String?,
    /** A name that no exercise has yet, to add as a new one, and its muscle. */
    val new: Pair<String, Muscle>?,
    val doneBefore: List<FoundExercise>, val popular: List<FoundExercise>, val others: List<FoundExercise>,
    /** The heading over [others]. */
    val title: String,
) {
    /** The one that Enter picks: a new name comes before what looks like it. */
    val first: String? get() = new?.first ?: (doneBefore + popular + others).firstOrNull()?.name
}

/** Every word typed must be in the name, the muscle or the equipment. An [equipment] that no match uses doesn't count. */
fun Workouts.search(text: String, muscle: Muscle?, equipment: String?): ExerciseSearch {
    val typed = tidy(text)
    val query = nameKey(typed)
    val words = query.split(' ')
    val mine = history.filterKeys { Exercises[it] == null }.map { (_, times) -> tidy(times.last().second.name).let { FoundExercise(it, muscle(it), "", times.size, null) } }
    val matches = (Exercises.all.map { FoundExercise(it.name, it.muscle, it.equipment, history[nameKey(it.name)]?.size ?: 0, it) } + mine)
        .filter { found -> (muscle == null || found.muscle == muscle) && found.words.let { all -> words.all { it in all } } }
    val tools = matches.mapNotNull { it.tool }.groupingBy { it }.eachCount().toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first }).map { it.first }
    val only = equipment?.takeIf { it in tools }

    val (done, rest) = matches.filter { only == null || it.tool == only }.partition { it.times != null }
    // What starts with the search comes before what only has it somewhere.
    val sorted = rest.sortedWith(compareByDescending<FoundExercise> { it.library?.popular }.thenByDescending { it.key.startsWith(query) }.thenBy { it.key })
    val (popular, others) = if (query.isEmpty()) sorted.partition { it.library?.popular == true } else emptyList<FoundExercise>() to sorted
    return ExerciseSearch(
        tools.takeIf { it.size > 1 }.orEmpty(), only, if (typed.isEmpty() || (done + rest).any { it.key == query }) null else typed to (muscle ?: muscle(typed)),
        done.sortedWith(FoundExercise.MOST_DONE), popular, others,
        if (query.isEmpty()) "Full library · ${whole(others.size.toDouble())}" else plural(others.size, "match", "matches"),
    )
}
