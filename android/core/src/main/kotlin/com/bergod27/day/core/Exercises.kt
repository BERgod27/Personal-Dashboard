package com.bergod27.day.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray

/** The two drawings of a body. */
enum class Side(val label: String) { FRONT("Front"), BACK("Back") }

/** [side] is the drawing that shows it best; what has no place on a body has none. */
enum class Muscle(val label: String, val side: Side? = null) {
    CHEST("Chest", Side.FRONT), BACK("Back", Side.BACK), SHOULDERS("Shoulders", Side.FRONT), BICEPS("Biceps", Side.FRONT), TRICEPS("Triceps", Side.BACK),
    FOREARMS("Forearms", Side.FRONT), CORE("Core", Side.FRONT), QUADS("Quads", Side.FRONT), HAMSTRINGS("Hamstrings", Side.BACK),
    GLUTES("Glutes", Side.BACK), CALVES("Calves", Side.BACK), CARDIO("Cardio"), OTHER("Other");

    /** What the documents call it. */
    internal val id = name.lowercase()

    internal companion object {
        fun of(id: String?): Muscle? = entries.find { it.id == id }
    }
}

class LibraryExercise internal constructor(
    val name: String, val muscle: Muscle, val equipment: String, private val helpers: List<Muscle>,
    internal val popular: Boolean, private val id: String?,
) {
    internal val key = nameKey(name)

    /** What a search looks in. */
    internal val words = "$key ${muscle.label} $equipment".lowercase()

    /** How strongly to colour each muscle on a drawing, from 1 to 4: the main one most, the ones that help lighter. */
    val levels: Map<Muscle, Int> get() = helpers.associateWith { 2 } + (muscle to 4)
    val sides: List<Side> get() = Side.entries.filter { side -> levels.keys.any { it.side == side } }

    /** "also triceps, shoulders" */
    val also: String? get() = if (helpers.isEmpty()) null else "also ${helpers.joinToString { it.label.lowercase() }}"

    /** How to do it, step by step; empty when nobody wrote it down. Not for the main thread: the file is large. */
    fun steps(): List<String> = id?.let { howTo.strings(it) }.orEmpty()

    private companion object {
        val howTo by lazy { script("/exercise-howto.js") }
    }
}

/** A workout to start from: [program] is the split it belongs to. */
class Template(val name: String, val program: String, val exercises: List<Exercise>) {
    class Exercise(val name: String, val sets: Int, val reps: String)

    /** "6 exercises · 18 sets" */
    val size: String get() = "${plural(exercises.size, "exercise")} · ${plural(exercises.sumOf { it.sets }, "set")}"
}

/** The exercise library: the website's own files (modules/workouts), and what tools/web-fixtures.mjs takes from workouts.js. */
object Exercises {
    private val gym = parseObject(resource("/gym.json"))!!
    private val byName = LinkedHashMap<String, LibraryExercise>()

    /** The popular ones first. */
    val all: Collection<LibraryExercise> get() = byName.values

    init {
        val dataset = script("/exercises.js")
        val details = dataset.obj("alias")!!
        for ((name, muscle, equipment) in gym.rows("library")) {
            val (id, helpers) = (details[nameKey(name)] as? JsonArray)?.map { it.content } ?: listOf(null, "")
            add(name, muscle, equipment, helpers.orEmpty(), id, popular = true)
        }
        for ((name, muscle, equipment, helpers, id) in dataset.rows("list")) add(name, muscle, equipment, helpers, id, popular = false)
    }

    private fun add(name: String, muscle: String, equipment: String, helpers: String, id: String?, popular: Boolean) {
        val main = Muscle.of(muscle) ?: return
        val exercise = LibraryExercise(name, main, equipment, helpers.split(' ').mapNotNull(Muscle::of) - main, popular, id)
        byName.putIfAbsent(exercise.key, exercise)
    }

    val templates: List<Template> = gym.getValue("templates").jsonArray.map { template ->
        val (name, program, exercises) = template.jsonArray
        Template(name.content, program.content, exercises.jsonArray.map { (name, sets, reps) -> Template.Exercise(name.content, sets.content.toInt(), reps.content) })
    }

    private val guesses = gym.rows("guesses").map { (words, muscle) -> Regex(words, RegexOption.IGNORE_CASE) to Muscle.of(muscle)!! }

    operator fun get(name: String): LibraryExercise? = byName[nameKey(name)]

    /** The likely muscle for a name that was typed, from English and Portuguese gym words. */
    internal fun guess(name: String): Muscle = guesses.firstOrNull { (words, _) -> words.containsMatchIn(name) }?.second ?: Muscle.OTHER
}

private operator fun JsonElement.component1() = jsonArray[0]
private operator fun JsonElement.component2() = jsonArray[1]
private operator fun JsonElement.component3() = jsonArray[2]
private val JsonElement.content: String get() = (this as JsonPrimitive).content
private fun Map<String, JsonElement>.rows(key: String): List<List<String>> = getValue(key).jsonArray.map { row -> row.jsonArray.map { it.content } }

internal fun resource(name: String): String = Exercises::class.java.getResource(name)!!.readText()

/** The library as the website has it: a name, muscle, equipment, helpers and id for each. */
internal fun exerciseRows(): JsonElement = script("/exercises.js").getValue("list")

/** The data in one of the website's scripts: "window.Name = {…};" under a comment. */
private fun script(name: String) = resource(name).let { parseObject(it.substring(it.indexOf("= {") + 2, it.lastIndexOf('}') + 1))!! }

private val SPACES = Regex("\\s+")

/** A name without spaces that don't count. */
internal fun tidy(name: String): String = name.trim().replace(SPACES, " ")

/** What makes two names the same exercise. */
internal fun nameKey(name: String): String = tidy(name).lowercase()
