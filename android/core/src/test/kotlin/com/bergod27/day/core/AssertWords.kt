package com.bergod27.day.core

import kotlin.test.fail
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

private val SPACE = Regex("[\\s\u00a0]+")

/** Compares what the app shows with the "words" of the website's [page], and tells where the two part. */
internal fun assertWords(page: JsonObject, app: List<String>) {
    val web = page.strings("words")
    val words = app.map { it.replace(SPACE, " ").trim() }.filter { it.isNotEmpty() }
    if (web == words) return
    val at = (web zip words).takeWhile { (a, b) -> a == b }.size
    fun near(list: List<String>) = list.subList((at - 4).coerceAtLeast(0), (at + 5).coerceAtMost(list.size))
    fail("${page.filterValues { it !is JsonArray && it !is JsonObject }}, word $at\nwebsite: ${near(web)}\napp:     ${near(words)}")
}
