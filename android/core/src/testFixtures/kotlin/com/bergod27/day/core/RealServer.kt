package com.bergod27.day.core

import kotlinx.serialization.json.JsonObject
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.TimeUnit

/** The real server from this repository (server/server.mjs), with one account on a scratch database in [dir]. */
class RealServer(private val dir: File) {
    private val port = ServerSocket(0).use { it.localPort }
    private var process: Process? = null

    fun api() = Api("http://127.0.0.1:$port")

    fun start() {
        val builder = ProcessBuilder("node", "--disable-warning=ExperimentalWarning", "server.mjs").directory(ROOT).redirectErrorStream(true)
        builder.environment().apply {
            remove("DATABASE_URL")
            putAll(mapOf("PORT" to "$port", "APP_SECRET" to "x".repeat(48), "SIGNUP_CODE" to "letmein", "SQLITE_PATH" to File(dir, "server.db").path))
        }
        val started = builder.start().also { process = it }
        val lines = started.inputStream.bufferedReader()
        while (true) if ("http://localhost" in (lines.readLine() ?: error("the server did not start"))) break
    }

    suspend fun signUp() {
        val account = mapOf("username" to json(USER), "password" to json(PASSWORD), "code" to json("letmein"))
        check(api().call("POST", "/api/signup", body = JsonObject(account)).status in 200..299)
    }

    /** Uni data, sent like server/tools/local-sync.mjs does with its [key]. */
    suspend fun push(key: String, data: JsonObject) {
        val http = java.net.URI("http://127.0.0.1:$port/api/uni/push").toURL().openConnection() as java.net.HttpURLConnection
        http.requestMethod = "POST"
        http.doOutput = true
        http.setRequestProperty("Authorization", "Bearer $key")
        http.setRequestProperty("Content-Type", "application/json")
        http.outputStream.use { it.write(JsonObject(mapOf("user" to json(USER), "data" to data)).toString().toByteArray()) }
        check(http.responseCode == 200) { http.errorStream.reader().readText() }
    }

    fun stop() {
        process?.destroy()
        process?.waitFor(5, TimeUnit.SECONDS)
        process = null
    }

    companion object {
        const val USER = "bernardo"
        const val PASSWORD = "correct horse battery"
        const val NEEDS = "needs Node 22.13+ and `npm install` in server/"
        private val ROOT = File("../../server")
        val available: Boolean get() = File(ROOT, "node_modules").isDirectory
    }
}
