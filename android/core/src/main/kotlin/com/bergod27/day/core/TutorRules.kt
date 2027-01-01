package com.bergod27.day.core

import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.mozilla.javascript.Context
import org.mozilla.javascript.ContextFactory
import org.mozilla.javascript.ScriptableObject

/** An action the language model picked, with whatever it filled in. */
class ToolCall(internal val name: String, internal val arguments: Map<String, Any?>)

/** What the language model is told before a message: a text, and the actions it can pick, each described in JSON. */
class ModelSetup(val system: String, val tools: List<String>)

/** What to do with a message. The fields are described at plan() in js/tutor-actions.js. */
internal class Plan(json: JsonObject) {
    val entries: List<Entry> = json.objects("entries").map(::Entry)
    val show: JsonObject? = json.obj("show")
    val ask: String = json.text("ask").orEmpty()
    val say: String = json.text("say").orEmpty()
    val nothing: Boolean = json.flag("nothing")
}

/** What a message means after the ones before it, see follow() in js/tutor-actions.js. [undo]: places in what was given as past. */
internal class Follow(json: JsonObject) {
    val undo: List<Pair<Int, Int>> = (json["undo"] as? JsonArray).orEmpty().map { place -> place.jsonArray.map { it.jsonPrimitive.int }.let { (message, entry) -> message to entry } }
    val add: List<Entry> = json.objects("add").map(::Entry)
    val show: JsonObject? = json.obj("show")

    /** What is on the pages already and goes to another day, for [TutorData.move]; its "hold" is in [moveHold]. */
    val move: JsonObject? = json.obj("move")
    val moveHold: String? = json.text("hold")
    val say: String? = json.text("say")
    val changed: Boolean = json.flag("changed")
    val before: JsonObject? = json.obj("before")
}

/**
 * The website's own checks of what the model picked, run as they are (js/tutor-actions.js), so that the same words
 * do the same here and there, and a fix on the website is a fix here. They are pure, and never see the network or the files.
 */
internal class TutorRules {
    private val scripts = object : ContextFactory() {
        // Android can't run the Java classes that Rhino would compile a script to.
        override fun makeContext(): Context = super.makeContext().apply { isInterpretedMode = true; languageVersion = Context.VERSION_ECMASCRIPT }
    }
    private val scope: ScriptableObject = scripts.call { js ->
        js.initSafeStandardObjects().also { scope -> for (file in FILES) js.evaluateString(scope, resource(file), file, 1, null) }
    }
    private var foods: JsonElement? = null

    private val setups = call("setup", exerciseRows()) as JsonObject
    private fun setup(step: String) = setups.obj(step)!!.let { ModelSetup(it.text("system")!!, it.objects("tools").map(JsonObject::toString)) }

    /** What the model is told for something new, for [sort], [edit] and [talk]: see js/tutor-assistant.js. */
    val log: ModelSetup = setup("log")
    val sort: ModelSetup = setup("sort")
    val edit: ModelSetup = setup("edit")
    val talk: ModelSetup = setup("talk")
    val guess: ModelSetup = setup("guess")

    /** A script runs on one thread at a time. */
    @Synchronized private fun call(name: String, given: JsonElement): JsonElement =
        Json.parseToJsonElement(scripts.call { js -> ScriptableObject.callMethod(js, scope, "call", arrayOf(name, given.toString())) } as String)

    /** The foods to choose from, as [TutorData.foods] gives them. Call it before the others. */
    fun know(foods: JsonElement) {
        if (foods != this.foods) call("foods", foods)
        this.foods = foods
    }

    /** [before]: the message this one goes on from, which the model saw too. */
    fun plan(calls: List<ToolCall>, wrote: String, text: String, context: JsonObject, before: JsonObject?): Plan = Plan(call("plan", JsonObject(mapOf(
        "calls" to toJson(calls),
        "said" to json(wrote), "text" to json(text), "env" to context, "before" to (before ?: JsonNull),
    ))) as JsonObject)

    /** [past]: the tutor's answers so far, the newest first; null when the message stands on its own. */
    fun follow(text: String, past: List<JsonObject>, context: JsonObject): Follow? =
        (call("follow", JsonObject(mapOf("text" to json(text), "past" to JsonArray(past), "env" to context))) as? JsonObject)?.let(::Follow)

    /** A message with all that the steps of js/tutor-assistant.js look at. [chat]: who said what before it. */
    class Asked(val text: String, val chat: List<Pair<String, String>>, private val board: JsonObject, private val context: JsonObject) {
        fun withoutAnswers() = Asked(text, chat.filter { it.first == "user" }, board, context)
        internal val json = JsonObject(mapOf(
            "text" to json(text), "board" to board, "env" to context,
            "chat" to JsonArray(chat.map { (who, said) -> JsonObject(mapOf("who" to json(who), "text" to json(said))) }),
        ))
    }
    private fun text(name: String, asked: Asked, vararg more: Pair<String, JsonElement>) = (call(name, asked.json.with(*more)) as JsonPrimitive).content

    /** The days that a message names. */
    fun days(text: String, today: LocalDate): List<LocalDate> =
        (call("days", JsonObject(mapOf("text" to json(text), "today" to json("$today")))) as JsonArray).mapNotNull { parseDate(it.jsonPrimitive.content) }

    fun sortText(asked: Asked): String = text("sortText", asked)

    /** "new", "edit", "undo", "ask" or "chat", from the word that the model wrote. */
    fun sorted(asked: Asked, word: String): String = text("sorted", asked, "word" to json(word))

    fun editText(asked: Asked): String = text("editText", asked)
    fun edits(asked: Asked, calls: List<ToolCall>): List<Entry> = (call("edits", asked.json.with("calls" to toJson(calls))) as JsonArray).map { Entry(it as JsonObject) }

    /** [done], [waiting]: what was just saved, and what still needs a tap, in words. [note]: why nothing was done. */
    fun talkText(asked: Asked, kind: String, done: List<String>, waiting: List<String>, note: String): String =
        text("talkText", asked, "kind" to json(kind), "done" to toJson(done as Any), "waiting" to toJson(waiting as Any), "note" to json(note))

    /** "comi uma" with the food that they were talking about; anything else as it is. */
    fun whole(asked: Asked): String = text("whole", asked)

    /** Only the name of a food, with nothing around it. */
    fun bareFood(asked: Asked): Boolean = (call("bareFood", asked.json) as JsonPrimitive).content == "true"

    /** What is said about a food that was in no list: [entry] with the food it is, or null when it is about something else. */
    fun meant(asked: Asked, entry: Entry): Entry? = (call("meant", asked.json.with("entry" to entry.json)) as? JsonObject)?.let(::Entry)

    /** The model's estimate for such a food, as one more thing to tap. */
    fun guessed(said: String, entry: Entry): Entry.Option? = (call("guessed", JsonObject(mapOf("said" to json(said), "entry" to entry.json))) as? JsonObject)?.let(Entry::Option)

    /** The model's own words as they may be shown; empty when they can't be. */
    fun spoken(said: String, did: Boolean): String = (call("spoken", JsonObject(mapOf("said" to json(said), "did" to JsonPrimitive(did)))) as JsonPrimitive).content

    private fun toJson(calls: List<ToolCall>) = JsonArray(calls.map { JsonObject(mapOf("name" to json(it.name), "arguments" to toJson(it.arguments))) })

    /** What a message that makes no sense alone may take from the [last] one; null when it can't be about that. */
    fun goOn(text: String, last: JsonObject): JsonObject? = call("goOn", JsonObject(mapOf("text" to json(text), "last" to last))) as? JsonObject

    private companion object {
        val FILES = listOf("/food-names.js", "/exercise-names.js", "/tutor-actions.js", "/tutor-assistant.js", "/tutor.js")
    }
}

/** What a model's tool call holds, whatever kinds of numbers and lists its engine makes. */
internal fun toJson(value: Any?): JsonElement = when (value) {
    null -> JsonNull
    is Boolean -> JsonPrimitive(value)
    is Number -> value.toDouble().let { if (it.isFinite()) jsonNumber(it) else JsonNull }
    is Map<*, *> -> JsonObject(value.entries.associate { "${it.key}" to toJson(it.value) })
    is Iterable<*> -> JsonArray(value.map(::toJson))
    else -> json("$value")
}
