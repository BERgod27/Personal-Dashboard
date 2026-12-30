package com.bergod27.day.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Joins a document changed here ([mine]) with one changed on another device ([theirs]), given the
 * last version both had ([base]). null means "not there".
 *
 * Objects join field by field and lists whose items have ids join item by item, so two devices
 * can add, tick off and delete different things and keep it all. When both changed the very same
 * value, mine wins, as the later one to be saved. Something deleted on one side but changed on
 * the other is kept.
 */
internal fun merge(base: JsonElement?, mine: JsonElement?, theirs: JsonElement?): JsonElement? = when {
    mine == theirs || mine == base -> theirs
    theirs == base -> mine
    mine is JsonObject && theirs is JsonObject -> JsonObject(mergeFields(base as? JsonObject ?: EMPTY, mine, theirs))
    mine is JsonArray && theirs is JsonArray -> mergeLists(base as? JsonArray, mine, theirs) ?: mine
    else -> mine ?: theirs
}

private fun <K> mergeFields(base: Map<K, JsonElement>, mine: Map<K, JsonElement>, theirs: Map<K, JsonElement>): Map<K, JsonElement> {
    val out = LinkedHashMap<K, JsonElement>()
    for (key in theirs.keys + mine.keys) merge(base[key], mine[key], theirs[key])?.let { out[key] = it }
    return out
}

/** Their order first, then what was added here; null when the items can't be told apart by id. */
private fun mergeLists(base: JsonArray?, mine: JsonArray, theirs: JsonArray): JsonArray? {
    return JsonArray(mergeFields(byId(base ?: JsonArray(emptyList())).orEmpty(), byId(mine) ?: return null, byId(theirs) ?: return null).values.toList())
}

private fun byId(list: JsonArray): Map<String, JsonElement>? =
    list.associateBy { (it as? JsonObject)?.text("id") ?: return null }.takeIf { it.size == list.size }
