package com.bergod27.day.core

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

const val PLANNER = "personal-dashboard.v1"
const val MEALS = "pd.meals.v1"

enum class SyncStatus(val label: String) {
    SAVED("Saved"), SAVING("Saving…"), OFFLINE("Offline, will save when back"), ERROR("Not saved yet, retrying")
}

/** One of the account's documents: the copy here, and the last one the server had. */
internal class Doc(val value: JsonObject?, val server: JsonObject?, val version: Int, val pending: Boolean)

/** [token] is null after the server ended the session; the data stays until the next sign-in. */
internal class Session(val username: String, val token: String?)

/** Something that could not be done, with the reason in words for the screen. */
class Failure(message: String) : Exception(message)

class DashboardState internal constructor(
    /** False until the copy on this phone has been read. */
    val opened: Boolean = false,
    /** False until the account's data has been on this phone once. */
    val loaded: Boolean = false,
    internal val session: Session? = null,
    internal val docs: Map<String, Doc> = emptyMap(),
    val uni: JsonObject? = null,
    /** The server has no uni data either: nothing is connected yet. */
    val uniMissing: Boolean = false,
    val sync: SyncStatus = SyncStatus.SAVED,
    /** A message to show once; [Dashboard.noticeShown] clears it. */
    val notice: String? = null,
    /** The workout in progress. Only this phone knows it, until it is saved in the planner. */
    val workout: Draft? = null,
    /** The chat with the tutor, the oldest message first. It stays on this phone too. */
    val chat: List<Message> = emptyList(),
) {
    val signedIn: Boolean get() = session?.token != null
    val username: String? get() = session?.username
    val planner: JsonObject get() = docs[PLANNER]?.value ?: EMPTY
    val meals: JsonObject get() = docs[MEALS]?.value ?: EMPTY

    /** Something changed here that the server doesn't have yet. */
    val unsent: Boolean get() = docs.values.any { it.pending }

    internal fun copy(
        opened: Boolean = this.opened, loaded: Boolean = this.loaded, session: Session? = this.session, docs: Map<String, Doc> = this.docs,
        uni: JsonObject? = this.uni, uniMissing: Boolean = this.uniMissing, sync: SyncStatus = this.sync, notice: String? = this.notice,
        workout: Draft? = this.workout, chat: List<Message> = this.chat,
    ) = DashboardState(opened, loaded, session, docs, uni, uniMissing, sync, notice, workout, chat)
}

/**
 * The account's data on this phone. Every change is kept in [dir] at once and sent to the server
 * a moment later, so the app works without a connection; what another device changed meanwhile is
 * merged in (merge). The server's side of this is /api/state, one versioned document per key.
 */
class Dashboard(
    private val dir: File,
    private val api: Api,
    private val scope: CoroutineScope,
    private val saveDelay: Duration = 700.milliseconds,
    private val retryDelay: Duration = 10.seconds,
    private val pullEvery: Duration = 2.minutes,
) {
    private val current = MutableStateFlow(DashboardState())
    val state: StateFlow<DashboardState> = current
    val news = NewsDesk(this, scope)

    private val network = Mutex()   // one conversation with the server at a time
    private val disk = Mutex()
    private var stored = DashboardState()
    private var foreground: Job? = null
    private var saving: Job? = null
    @Volatile private var uniAsked = 0L

    /** Reads the copy on this phone. Call it once, before anything else. */
    suspend fun open() = withContext(Dispatchers.IO) {
        val session = read(SESSION)
        val read = DashboardState(
            opened = true,
            loaded = session?.flag("loaded") == true,
            session = session?.text("username")?.let { Session(it, session.text("token")) },
            docs = KEYS.mapNotNull { key -> readDoc(key)?.let { key to it } }.toMap(),
            uni = read(UNI),
            workout = read(WORKOUT)?.let(Draft::read),
            chat = read(CHAT)?.objects("messages").orEmpty().map(::Message),
        )
        stored = read
        current.value = read
    }

    /** Call when the app comes to the front: catches up with the server, and keeps doing so. */
    fun start() {
        foreground?.cancel()
        foreground = scope.launch {
            current.first { it.opened }
            scope.launch { refreshUni() }
            while (true) {
                scope.launch { sync(pull = true) }.join()   // apart from this job, so stop() can't cut a save short
                delay(if (current.value.sync == SyncStatus.SAVED) pullEvery else retryDelay)
            }
        }
    }

    /** Call when the app leaves the screen: sends what is waiting and stops asking for news. */
    fun stop() {
        foreground?.cancel()
        foreground = null
        scope.launch { sync(pull = false) }
    }

    /** Sends what is waiting while the app is not on screen. True when there is nothing left to try. */
    suspend fun sendWaiting(): Boolean {
        current.first { it.opened }
        sync(pull = false)
        return current.value.run { !unsent || !signedIn }
    }

    /** Changes a document of whoever is signed in. [change] may run more than once, so it must only use what it is given. */
    fun edit(key: String, change: (JsonObject) -> JsonObject) {
        current.update { s ->
            if (s.session == null) return
            val doc = s.docs[key]
            val changed = Doc(change(doc?.value ?: EMPTY), doc?.server, doc?.version ?: 0, pending = true)
            s.copy(docs = s.docs + (key to changed), sync = SyncStatus.SAVING)
        }
        scope.launch { store() }
        saving?.cancel()
        saving = scope.launch {
            delay(saveDelay)
            scope.launch { sync(pull = false) }
        }
    }

    fun keepWorkout(draft: Draft?) {
        current.update { it.copy(workout = draft) }
        scope.launch { store() }
    }

    internal fun chat(change: (List<Message>) -> List<Message>) {
        current.update { it.copy(chat = change(it.chat)) }
        scope.launch { store() }
    }

    fun noticeShown() = current.update { it.copy(notice = null) }

    // Signing in or out replaces the screen that asked for it, and must be finished all the same:
    // so both run in the app's scope, not the caller's.

    /** Returns what went wrong, or null when it worked. */
    suspend fun signIn(username: String, password: String): String? = scope.async { signInNow(username, password) }.await()

    private suspend fun signInNow(username: String, password: String): String? {
        val reply = try {
            network.withLock { api.call("POST", "/api/login", body = JsonObject(mapOf("username" to json(username), "password" to json(password)))) }
        } catch (e: IOException) {
            return "Could not reach the server. Check your connection."
        }
        val name = reply.json?.obj("user")?.text("username")
        if (reply.status != 200 || name == null || reply.session == null) return reply.json?.text("error") ?: "The server is not ready yet. Try again in a minute."
        current.update { s ->
            // The same person signing in again keeps the changes that were not sent yet.
            (if (s.username == name) s else DashboardState(opened = true)).copy(session = Session(name, reply.session))
        }
        uniAsked = 0L
        store()
        if (foreground != null) start()
        return null
    }

    enum class SignOut { DONE, UNSENT, FAILED }

    /**
     * Signs out and removes the account's data from this phone. UNSENT: some changes could not be
     * saved, so nothing was done; [discard] drops them. FAILED: the other devices are still signed in.
     */
    suspend fun signOut(everywhere: Boolean = false, discard: Boolean = false): SignOut = scope.async { signOutNow(everywhere, discard) }.await()

    private suspend fun signOutNow(everywhere: Boolean, discard: Boolean): SignOut {
        if (!discard) {
            sync(pull = false)
            if (current.value.unsent) return SignOut.UNSENT
        }
        network.withLock {
            val answered = try {
                api.call("POST", if (everywhere) "/api/logout-all" else "/api/logout", current.value.session?.token, EMPTY).status == 200
            } catch (e: IOException) {
                false
            }
            if (everywhere && !answered) return SignOut.FAILED
            current.value = DashboardState(opened = true)
            store()
        }
        return SignOut.DONE
    }

    // ---------------------------------------------------------------- the server

    private class SignedOut : Exception()
    private class Refused(message: String) : Exception(message)

    internal suspend fun sync(pull: Boolean) = network.withLock {
        val token = current.value.session?.token ?: return@withLock
        try {
            if (pull) pull(token)
            push(token)
            current.update { it.copy(sync = if (it.unsent) SyncStatus.SAVING else SyncStatus.SAVED) }
        } catch (e: IOException) {
            current.update { it.copy(sync = SyncStatus.OFFLINE) }
        } catch (e: Refused) {
            current.update { it.copy(sync = if (it.unsent) SyncStatus.ERROR else SyncStatus.OFFLINE) }
        } catch (e: SignedOut) {
            endSession()
        }
        store()
    }

    private fun endSession() = current.update { it.copy(session = Session(it.username.orEmpty(), null)) }

    /** Something other than the documents. It is finished even if the screen that asked is gone; [orElse] is for a refusal without a reason. */
    internal suspend fun ask(method: String, path: String, body: JsonObject? = null, orElse: String): JsonObject = scope.async {
        val token = current.value.session?.token
        val reply = try {
            api.call(method, path, token, body)
        } catch (e: IOException) {
            return@async Result.failure(Failure("The server could not be reached. Check your connection and try again."))
        }
        if (reply.status == 401 && current.value.session?.token == token) { endSession(); store() }
        if (reply.status == 200 && reply.json != null) Result.success(reply.json) else Result.failure(Failure(reply.json?.text("error") ?: orElse))
    }.await().getOrThrow()

    private suspend fun pull(token: String) {
        val reply = api.call("GET", "/api/state", token)
        // Anything but a real answer must not be read as "the account is empty".
        val docs = if (reply.status == 200) reply.json?.obj("docs") else null
        if (docs == null) throw problem(reply)
        for (key in KEYS) adopt(key, docs.obj(key))
        current.update { it.copy(loaded = true) }
    }

    /** Sends every changed document. Typing goes on meanwhile, so what changed again waits its turn. */
    private suspend fun push(token: String) {
        repeat(MAX_SAVES) {
            val (key, doc) = current.value.docs.entries.firstOrNull { it.value.pending } ?: return
            val body = JsonObject(mapOf("value" to json(doc.value.toString()), "baseVersion" to JsonPrimitive(doc.version)))
            val reply = api.call("PUT", "/api/state/$key", token, body)
            when (reply.status) {
                200 -> {
                    val version = reply.json?.int("version") ?: throw problem(reply)
                    change(key) { now -> Doc(now?.value, doc.value, version, pending = now?.value !== doc.value) }
                }
                409 -> adopt(key, reply.json?.obj("current"))   // another device saved first
                else -> throw problem(reply)
            }
            store()
        }
    }

    /** Takes in the server's copy of a document; null when it has none. */
    private fun adopt(key: String, remote: JsonObject?) {
        val theirs = remote?.let { parseObject(it.text("value").orEmpty()) ?: throw Refused("The saved $key can't be read") }
        val version = remote?.int("version") ?: 0
        change(key) { doc ->
            when {
                // Nothing on the server yet: this phone's copy becomes the account's.
                theirs == null -> doc?.value?.let { Doc(it, null, 0, pending = true) }
                doc == null -> Doc(theirs, theirs, version, pending = false)
                version == doc.version -> doc
                !doc.pending -> Doc(theirs, theirs, version, pending = false)
                else -> {
                    val merged = merge(doc.server, doc.value, theirs) as JsonObject
                    Doc(merged, theirs, version, pending = merged != theirs)
                }
            }
        }
    }

    private fun change(key: String, change: (Doc?) -> Doc?) = current.update { s ->
        val doc = change(s.docs[key])
        s.copy(docs = if (doc == null) s.docs - key else s.docs + (key to doc))
    }

    private fun problem(reply: Api.Reply): Exception =
        if (reply.status == 401) SignedOut() else Refused(reply.json?.text("error") ?: "HTTP ${reply.status}")

    internal fun showUni(uni: JsonObject?) = current.update { it.copy(uni = uni, uniMissing = uni == null) }

    /** Shows the last synced uni data, then has the server refresh it if it is over an hour old. */
    private suspend fun refreshUni() {
        val token = current.value.session?.token ?: return
        // Opened again right away? By the phone's clock: the one that only goes forward stands still while the phone sleeps.
        if (System.currentTimeMillis() - uniAsked in 0..5 * 60_000L) return
        fun show(uni: JsonObject?) { if (current.value.session?.token == token) showUni(uni) }
        try {
            val saved = api.call("GET", "/api/uni", token)
            if (saved.status == 200) show(saved.json) else if (saved.status == 404) show(null)
            val fresh = api.call("POST", "/api/uni/sync", token, JsonObject(mapOf("ifStale" to JsonPrimitive(true))))
            if (fresh.status == 200) fresh.json?.obj("data")?.let(::show)
            uniAsked = System.currentTimeMillis()
            if (fresh.json?.flag("forgotPassword") == true) {
                current.update { it.copy(notice = "The SIGARRA sign-in failed, so your saved password was removed. Type it again in Account, Uni connections.") }
            }
        } catch (e: IOException) {
            // Offline: the copy on this phone stays on screen.
        }
        store()
    }

    // ---------------------------------------------------------------- the copy on this phone

    /** Writes what changed since the last time. */
    private suspend fun store() = withContext(Dispatchers.IO) {
        disk.withLock {
            val now = current.value
            if (now.session !== stored.session || now.loaded != stored.loaded) {
                write(SESSION, now.session?.let {
                    JsonObject(mapOf("username" to json(it.username), "token" to json(it.token), "loaded" to JsonPrimitive(now.loaded)))
                })
            }
            for (key in KEYS) if (now.docs[key] !== stored.docs[key]) write(key, now.docs[key]?.let(::toJson))
            if (now.uni !== stored.uni) write(UNI, now.uni)
            if (now.workout !== stored.workout) write(WORKOUT, now.workout?.toJson())
            if (now.chat !== stored.chat) write(CHAT, now.chat.ifEmpty { null }?.let { JsonObject(mapOf("messages" to JsonArray(it.map(Message::json)))) })
            stored = now
        }
    }

    private fun toJson(doc: Doc) = JsonObject(buildMap {
        put("version", JsonPrimitive(doc.version))
        doc.value?.let { put("value", it) }
        // The server's copy is only needed to merge, so it is left out while the two are the same.
        put("pending", JsonPrimitive(doc.pending))
        if (doc.pending) doc.server?.let { put("server", it) }
    })

    private fun readDoc(key: String): Doc? {
        val saved = read(key) ?: return null
        val value = saved.obj("value")
        val pending = saved.flag("pending")
        return Doc(value, if (pending) saved.obj("server") else value, saved.int("version") ?: 0, pending)
    }

    internal fun read(name: String): JsonObject? = try {
        parseObject(File(dir, "$name.json").readText())
    } catch (e: IOException) {
        null
    }

    /** In one step, so the app being closed halfway leaves the old copy. null removes it. */
    internal fun write(name: String, json: JsonObject?) {
        val file = File(dir, "$name.json")
        if (json == null) { file.delete(); return }
        dir.mkdirs()
        val next = File(dir, "$name.tmp")
        next.outputStream().use { out ->
            out.write(json.toString().toByteArray())
            out.fd.sync()
        }
        Files.move(next.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }

    private companion object {
        val KEYS = listOf(PLANNER, MEALS)
        const val SESSION = "session"
        const val UNI = "uni"
        const val WORKOUT = "workout"
        const val CHAT = "chat"
        const val MAX_SAVES = 8
    }
}
