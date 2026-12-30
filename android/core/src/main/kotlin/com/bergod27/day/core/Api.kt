package com.bergod27.day.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** The dashboard's own server (server/server.mjs). The session is the web app's cookie, sent by hand. */
class Api(baseUrl: String) {
    private val base = baseUrl.trimEnd('/')

    init {
        // The password and the session go to this address, so only a test server may be plain http.
        require(base.startsWith("https://") || LOCAL.containsMatchIn(base)) { "The server address must start with https://" }
    }

    /** [json] is null when the answer was not a JSON object; [session] is set by a sign-in. */
    class Reply(val status: Int, val json: JsonObject?, val session: String?)

    /** Throws IOException when the server can't be reached. */
    suspend fun call(method: String, path: String, session: String? = null, body: JsonObject? = null): Reply = withContext(Dispatchers.IO) {
        val http = URL(base + path).openConnection() as HttpURLConnection
        try {
            http.requestMethod = method
            http.instanceFollowRedirects = false
            http.useCaches = false
            http.connectTimeout = 20_000
            http.readTimeout = 100_000   // the free host sleeps, and takes about a minute to wake up
            http.setRequestProperty("Accept", "application/json")
            if (session != null) http.setRequestProperty("Cookie", "$COOKIE=$session")
            if (body != null) {
                http.doOutput = true
                http.setRequestProperty("Content-Type", "application/json")
                http.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val status = http.responseCode
            val answer = (if (status >= 400) http.errorStream else http.inputStream)?.use { it.readBytes().decodeToString() }.orEmpty()
            Reply(status, parseObject(answer), sessionFrom(http))
        } catch (e: RuntimeException) {
            // Some Android versions report a broken connection with one of these.
            throw IOException(e)
        } finally {
            http.disconnect()
        }
    }

    private fun sessionFrom(http: HttpURLConnection): String? = http.headerFields.entries
        .filter { it.key.equals("Set-Cookie", ignoreCase = true) }.flatMap { it.value }
        .firstOrNull { it.startsWith("$COOKIE=") }
        ?.substringAfter('=')?.substringBefore(';')?.ifEmpty { null }

    private companion object {
        const val COOKIE = "pd_session"
        val LOCAL = Regex("^http://(localhost|127\\.0\\.0\\.1|10\\.0\\.2\\.2)(:[0-9]+)?$")
    }
}
