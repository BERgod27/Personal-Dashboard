package com.bergod27.day.core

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

    val setup: ModelSetup = call("setup", exerciseRows()).let { it as JsonObject }.let { ModelSetup(it.text("system")!!, it.objects("tools").map(JsonObject::toString)) }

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
        "calls" to JsonArray(calls.map { JsonObject(mapOf("name" to json(it.name), "arguments" to toJson(it.arguments))) }),
        "said" to json(wrote), "text" to json(text), "env" to context, "before" to (before ?: JsonNull),
    ))) as JsonObject)

    /** [past]: the tutor's answers so far, the newest first; null when the message stands on its own. */
    fun follow(text: String, past: List<JsonObject>, context: JsonObject): Follow? =
        (call("follow", JsonObject(mapOf("text" to json(text), "past" to JsonArray(past), "env" to context))) as? JsonObject)?.let(::Follow)

    /** What a message that makes no sense alone may take from the [last] one; null when it can't be about that. */
    fun goOn(text: String, last: JsonObject): JsonObject? = call("goOn", JsonObject(mapOf("text" to json(text), "last" to last))) as? JsonObject

    private companion object {
        val FILES = listOf("/food-names.js", "/exercise-names.js", "/tutor-actions.js", "/tutor.js")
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
