package com.bergod27.day.core

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import org.mozilla.javascript.ContextFactory
import org.mozilla.javascript.json.JsonParser

// The account's documents stay JSON trees instead of becoming classes: the web app may keep
// fields in them that this app doesn't know, and saving must give every one of them back.

internal val EMPTY = JsonObject(emptyMap())

internal fun JsonObject.obj(key: String): JsonObject? = get(key) as? JsonObject
internal fun JsonObject.objects(key: String): List<JsonObject> = (get(key) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
internal fun JsonObject.strings(key: String): List<String> = (get(key) as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
internal fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.flag(key: String): Boolean = (get(key) as? JsonPrimitive)?.booleanOrNull == true
internal fun JsonObject.int(key: String): Int? = text(key)?.toIntOrNull()

/** A number that may have been saved as text, with a comma or a point. */
internal fun JsonObject.number(key: String): Double? = text(key)?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it.isFinite() }

/** This object with some fields changed; a null value removes the field. */
internal fun JsonObject.with(vararg fields: Pair<String, JsonElement?>): JsonObject {
    val out = LinkedHashMap(this)
    for ((key, value) in fields) if (value == null) out.remove(key) else out[key] = value
    return JsonObject(out)
}

internal fun json(value: String?): JsonElement = if (value == null) JsonNull else JsonPrimitive(value)

/** 8 and not 8.0, like JavaScript writes it. */
internal fun jsonNumber(value: Double): JsonElement = if (value % 1 == 0.0) JsonPrimitive(value.toLong()) else JsonPrimitive(value)

private val PRETTY = Json { prettyPrint = true; prettyPrintIndent = "  " }
internal fun JsonObject.toText(pretty: Boolean): String = if (pretty) PRETTY.encodeToString(JsonObject.serializer(), this) else toString()

internal fun parseObject(text: String): JsonObject? = try {
    Json.parseToJsonElement(text) as? JsonObject
} catch (e: SerializationException) {
    null
}

/**
 * A backup that was pasted or read from a file. Read twice, because Kotlin's reader also takes words without quotes and
 * line breaks inside a text: a copy like that was damaged on the way, and the website could not open what came of it.
 */
internal fun readBackup(text: String): JsonObject? {
    val json = text.trim { it.isWhitespace() || it == '\uFEFF' }
    return try {
        ContextFactory().call { js -> JsonParser(js, js.initSafeStandardObjects()).parseValue(json) }
        parseObject(json)
    } catch (_: JsonParser.ParseException) {
        null
    }
}
