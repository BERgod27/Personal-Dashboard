package com.bergod27.day.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What the server has saved for fetching the Uni data. Links and passwords never come back from it. */
class UniSettings internal constructor(doc: JsonObject) {
    /** The site of the saved calendar link; null when there is none. */
    val moodle: String? = if (doc.flag("moodleConfigured")) doc.text("moodleHost").orEmpty() else null
    val username: String = doc.text("sigarraUser").orEmpty()
    val faculty: String = doc.text("faculty").orEmpty()
    val passwordRemembered: Boolean = doc.flag("passwordRemembered")
    val timetable: String = doc.text("scheduleCsv").orEmpty()
    val localSync: Boolean = doc.flag("localSyncEnabled")
}

/** Moodle, SIGARRA and a timetable typed by hand: the server fetches them. Everything here throws [Failure] with the reason. */
class UniConnections(private val dashboard: Dashboard) {
    suspend fun settings(): UniSettings = UniSettings(dashboard.ask("GET", "/api/uni/settings", orElse = "Your settings could not be read. Try again in a moment."))

    /** Saves what was typed and syncs. An empty [moodleLink] or [password] keeps what the server has. Returns what came of it. */
    suspend fun save(moodleLink: String, username: String, faculty: String, password: String, remember: Boolean, timetable: String): String {
        val link = moodleLink.trim().ifEmpty { null }
        val settings = mapOf("faculty" to json(faculty), "sigarraUser" to json(username), "rememberPassword" to JsonPrimitive(remember), "scheduleCsv" to json(timetable))
        dashboard.ask(
            "PUT", "/api/uni/settings",
            JsonObject(settings).with("moodleIcsUrl" to link?.let(::json), "sigarraPassword" to if (remember && password.isNotEmpty()) json(password) else null),
            orElse = "Your settings were not saved. Try again in a moment.",
        )
        val synced = dashboard.ask(
            "POST", "/api/uni/sync", EMPTY.with("password" to password.ifEmpty { null }?.let(::json)),
            orElse = "Your settings are saved, but the sync did not finish. Press Save and sync to try again.",
        )
        val data = synced.obj("data") ?: EMPTY
        dashboard.showUni(data)
        val counts = listOf("classes" to "class", "exams" to "exam", "deadlines" to "deadline")
            .joinToString { (key, one) -> plural(data.objects(key).size, one, if (one == "class") "classes" else "${one}s") }
        return "Synced: $counts." + if (synced.flag("sigarraSkipped")) " Type your SIGARRA password to update SIGARRA." else ""
    }

    /** A key for the script that syncs SIGARRA from a computer at home; the server shows it only once. */
    suspend fun newKey(): String =
        dashboard.ask("POST", "/api/uni/sync-key", EMPTY, "No key was created. Try again in a moment.").text("key") ?: throw Failure("No key was created. Try again in a moment.")

    suspend fun removeKey() { dashboard.ask("DELETE", "/api/uni/sync-key", EMPTY, "Local sync is still on. Try again in a moment.") }
}
