package com.bergod27.day.core

import java.time.Instant
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The language model on this phone, as Ask tutor sees it. */
interface TutorModel {
    val state: StateFlow<ModelState>

    /** Of its file, in bytes. */
    val size: Long

    /** Looks if the model is there, when the chat opens. */
    fun look()

    /** Gets the model once, from the network. [anyNetwork]: also over mobile data. */
    fun download(anyNetwork: Boolean)
    fun cancelDownload()
    fun remove()

    /** Starts it before it is asked, which takes a few seconds. Does nothing when it isn't there, or runs already. */
    fun warmUp(setup: ModelSetup)

    /** What it picks for a message, which it reads on its own. Stops when the caller is cancelled. */
    suspend fun ask(setup: ModelSetup, text: String): ModelAnswer
}

sealed interface ModelState {
    /** Not looked yet. */
    data object Unknown : ModelState

    /** Not on this phone. [trouble]: what went wrong the last time, in words. [metered]: the phone is on mobile data now. */
    data class Missing(val trouble: String? = null, val metered: Boolean = false) : ModelState

    /** [note]: how long it will take, or what it waits for; empty while that isn't known. */
    data class Downloading(val have: Long, val size: Long, val note: String) : ModelState

    /** Downloaded, and being compared with what it should be. */
    data object Checking : ModelState

    /** On this phone, and in memory only when it is [ready]. [about]: how long the last answer took, and on what. */
    data class Here(val starting: Boolean = false, val ready: Boolean = false, val about: String? = null) : ModelState
}

/** [calls]: the actions it picked. [wrote]: what it said instead; it is never shown. */
class ModelAnswer(internal val calls: List<ToolCall>, internal val wrote: String) {
    fun picked(action: String): Boolean = calls.any { it.name == action }
}

/** The model could not be started or stopped halfway; the message is what its engine said. */
class ModelStopped(message: String) : Exception(message)

/** One message of the chat, typed here or by the tutor. */
class Message internal constructor(internal val json: JsonObject) {
    /** What was typed; null for a message of the tutor. */
    val typed: String? = if (json.text("role") == "user") json.text("text") else null
    val entries: List<Entry> = json.objects("entries").map(::Entry)
    val said: String? = json.text("say") ?: json.text("ask")
    val found: LookUp? = json.obj("show")?.let(::LookUp)

    /** What went wrong, for whoever wants to know. */
    val detail: String? = json.text("detail")

    /** What goes over its entries. */
    val label: String get() = if (entries.all { it.isDone || it.hold != null }) "Ticked off" else if (entries.all { it.isMove || it.hold != null }) "Moved" else if (json.flag("changed")) "Changed" else "Added"

    /** The question it ends with, and what that was about. */
    internal val question: String? = json.text("ask")
    internal val asked: String? = json.text("asked")
    internal val looked: JsonObject? = json.obj("looked")
    internal val at: Double? = json.number("at")

    internal fun with(entries: List<Entry>, say: String? = json.text("say")) = Message(json.with("entries" to JsonArray(entries.map { it.json }), "say" to say?.let(::json)))
}

/**
 * Ask tutor: what was done, eaten or has to be done is typed as it comes, and gets filled in on the right page, with
 * an Undo on every entry. The website's js/tutor.js, with the same rules: a small model on this phone only picks the
 * action, the checks read days and amounts from the words that were typed (TutorRules), what is doubtful waits for a
 * tap, and nothing can delete. Every sentence in the chat is the app's own.
 *
 * The chat is part of [DashboardState], and stays on this phone. Call this from the screen's thread.
 */
class Tutor(private val dashboard: Dashboard, val model: TutorModel, private val scope: CoroutineScope, private val now: () -> Instant = Instant::now) {
    private val data = TutorData(dashboard, now)
    private val rules by lazy(::TutorRules)

    /** A message that is being worked on. Whoever closes it has the say: the answer, or a tap on Stop. */
    private class Working(val message: Message) {
        val open = AtomicBoolean(true)
        var job: Job? = null
    }
    private val working = MutableStateFlow<Working?>(null)
    private val busy = MutableStateFlow(false)
    private val returned = MutableStateFlow<String?>(null)

    val isBusy: StateFlow<Boolean> = busy

    /** A message that got no answer, to put back in the box. */
    val back: StateFlow<String?> = returned
    fun backTaken() { returned.value = null }

    private val chat get() = dashboard.state.value.chat

    /** Call when the chat opens. */
    fun open() {
        model.look()
        // The app was closed on a message without an answer.
        if (working.value == null) chat.lastOrNull()?.let(::takeBack)
        warmUp()
    }

    /** Has everything ready for the next message. */
    fun warmUp() {
        scope.launch { model.warmUp(rules.setup) }
    }

    fun describe(entry: Entry): Line = data.describe(entry)

    fun newChat() {
        stop()
        returned.value = null
        dashboard.chat { emptyList() }
    }

    // ---------------------------------------------------------------- taps on what is in the chat

    /** Undo, or Add back. */
    fun toggle(entry: Entry) = change(entry) { if (it.saved) data.undo(it) else data.apply(it) }

    /** Adds what waited for a tap: with the food it was, or with the number that was missing. */
    fun add(entry: Entry) = change(entry, data::apply)
    fun add(entry: Entry, option: Entry.Option) = change(entry) { data.apply(it.chosen(option)) }

    /** False when that is no number. */
    fun add(entry: Entry, typed: String): Boolean {
        val number = typed.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 || it == 0.0 && entry.field == "weight" } ?: return false
        change(entry) { data.apply(it.filled(number)) }
        return true
    }

    private fun change(entry: Entry, change: (Entry) -> Entry) {
        if (chat.none { entry in it.entries }) return   // a second tap on what has changed already
        val changed = change(entry)
        dashboard.chat { all -> all.map { m -> if (entry in m.entries) m.with(m.entries.map { if (it === entry) changed else it }) else m } }
    }

    // ---------------------------------------------------------------- a message

    fun send(typed: String) {
        val text = typed.trim()
        if (text.isEmpty() || working.value != null) return
        val before = chat
        val work = Working(Message(JsonObject(mapOf("role" to json("user"), "text" to json(text)))))
        working.value = work
        busy.value = true
        dashboard.chat { it + work.message }
        work.job = scope.launch {
            try {
                answer(work, text, before.lastOrNull())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!work.open.compareAndSet(true, false)) return@launch
                takeBack(work.message)
                reply("say" to json("The model stopped. Send it again to restart it. If it keeps stopping, the reason is under Details."), "detail" to json(e.message))
            } finally {
                if (working.compareAndSet(work, null)) busy.value = false
            }
        }
    }

    /** Stops the answer, and gives the message back. */
    fun stop() {
        val work = working.value ?: return
        if (!work.open.compareAndSet(true, false)) return
        work.job?.cancel()
        takeBack(work.message)
        if (working.compareAndSet(work, null)) busy.value = false
    }

    private fun takeBack(message: Message) {
        val text = message.typed ?: return
        if (chat.lastOrNull() !== message) return   // signed out, or a new chat
        dashboard.chat { it - message }
        returned.value = text
    }

    /** True for the one that may answer. The entries are saved right after, so from here on there is no way back. */
    private fun close(work: Working) = work.open.compareAndSet(true, false) && chat.lastOrNull() === work.message

    private suspend fun answer(work: Working, text: String, last: Message?) {
        if (UNDO.matches(text)) return if (close(work)) undoLast() else Unit

        // Only a number, right after "What weight?": it goes in the open field.
        val open = last?.entries.orEmpty().filter { it.hold != null && it.need != null }.singleOrNull()
        val number = NUMBER.matchEntire(text)?.groupValues?.get(1)
        if (open != null && number != null) {
            if (!close(work)) return
            val filled = data.apply(open.filled(number.replace(',', '.').toDouble()))
            dashboard.chat { all -> all.map { m -> if (open in m.entries) m.with(m.entries - open) else m } }
            return reply(entries(listOf(filled)))
        }

        // An answer to the tutor's question goes to the model together with what was said first.
        val full = if (last?.question != null && !text.endsWith("?")) "${last.asked}. $text" else text
        rules.know(data.foods())
        val past = past()
        val next = rules.follow(full, past.map { it.json }, data.context())
        if (next != null && next.before == null) return if (close(work)) goOn(next, full, past) else Unit

        var plan = ask(full, next?.before)
        // It makes no sense alone: once more, together with the message before it. That is a guess, so it waits for a tap.
        if ((plan.nothing || plan.ask.isNotEmpty()) && next?.before == null) {
            past.firstOrNull()?.let { rules.goOn(full, it.json) }?.let { before ->
                val guess = ask(full, before)
                if (guess.entries.isNotEmpty()) plan = Plan(JsonObject(mapOf("entries" to toJson(guess.entries.map { it.heldFor("Is this what you meant?") }), "say" to json(guess.say), "ask" to json(guess.ask), "show" to (guess.show ?: json(null)))))
            }
        }
        if (!close(work)) return
        reply(
            entries(plan.entries.map { if (it.hold == null) data.apply(it) else it }), "say" to json(if (plan.nothing) NOT_HERE else plan.say), "ask" to json(plan.ask),
            "asked" to json(if (plan.ask.isEmpty()) "" else full), "looked" to plan.show, "show" to plan.show?.let { data.answer(it).json },
        )
    }

    /** [before]: what the message goes on from. The model gets both, if there is room for them. */
    private suspend fun ask(text: String, before: JsonObject?): Plan {
        val first = before?.text("text")?.takeIf { it.length + text.length <= MAX_CHARS }
        val answer = model.ask(rules.setup, if (first == null) text else "$first. $text")
        return rules.plan(answer.calls, answer.wrote, text, data.context(), before)
    }

    /** An answer of the tutor, for messages that go on from it. */
    private class Past(val message: Message, val json: JsonObject)

    /** The newest first. */
    private fun past(): List<Past> = chat.zipWithNext().mapNotNull { (from, m) ->
        if (m.typed != null || m.at == null || from.typed == null || m.entries.isEmpty() && m.looked == null) return@mapNotNull null
        Past(m, JsonObject(mapOf(
            "text" to json(m.asked?.ifEmpty { null } ?: from.typed), "entries" to toJson(m.entries), "looked" to (m.looked ?: json(null)), "age" to JsonPrimitive((now().toEpochMilli() - m.at) / 60_000),
        )))
    }.asReversed()

    /** What needs no model: a correction, the same once more, or a look-up of another day. */
    private fun goOn(next: Follow, text: String, past: List<Past>) {
        if (!next.say.isNullOrEmpty()) return reply("ask" to json(next.say), "asked" to json(text))
        if (next.move != null) {
            val (entry, say) = data.move(next.move, next.moveHold)
            return if (entry == null) reply("say" to json(say)) else reply(entries(listOf(if (entry.hold == null) data.apply(entry) else entry)))
        }
        if (next.show != null) return reply("show" to data.answer(next.show).json, "looked" to next.show)
        val undone = next.undo.map { (message, entry) -> past[message].message.entries[entry] }
        withdraw(undone)
        if (next.add.isEmpty()) return reply("say" to json(takenBack(undone)))
        // "asked": what these entries are about, for the message after this one.
        reply(entries(next.add.map { if (it.hold == null) data.apply(it) else it }), "changed" to JsonPrimitive(next.changed), "asked" to json(past.firstOrNull()?.json?.text("text")))
    }

    /** Takes entries back: saved ones out of the pages, waiting ones out of the chat. */
    private fun withdraw(entries: List<Entry>) {
        val undone = entries.filter { it.saved }.associateWith(data::undo)
        dashboard.chat { all ->
            all.map { m ->
                val left = m.entries.mapNotNull { if (it in entries) undone[it] else it }
                if (m.entries.none { it in entries }) m else if (left.isEmpty()) m.with(left, m.json.text("say")?.ifEmpty { null } ?: "Changed below.") else m.with(left)
            }
        }
    }

    private fun undoLast() {
        val saved = chat.lastOrNull { m -> m.entries.any { it.saved } }?.entries?.filter { it.saved } ?: return reply("say" to json("There is nothing to undo."))
        withdraw(saved)
        reply("say" to json(takenBack(saved)))
    }

    private fun takenBack(entries: List<Entry>) = "Taken back: ${entries.joinToString { data.describe(it).title }}."

    private fun entries(entries: List<Entry>) = "entries" to toJson(entries)
    private fun toJson(entries: List<Entry>) = JsonArray(entries.map { it.json })

    private fun reply(vararg fields: Pair<String, JsonElement?>) {
        val full = fields.filter { (_, value) -> value != null && value != JsonPrimitive("") && value != json(null) }
        val message = Message(EMPTY.with("role" to json("tutor"), *full.toTypedArray(), "at" to JsonPrimitive(now().toEpochMilli())))
        dashboard.chat { (it + message).takeLast(MAX_KEEP) }
    }

    companion object {
        /** More would not fit in what the model can read at once. */
        const val MAX_CHARS = 800
        private const val MAX_KEEP = 40
        private const val NOT_HERE = "I can only fill in and look up what is on this dashboard: meals, water, weight, workouts, tasks, events and exams. Nothing was changed."
        private val UNDO = Regex("(undo|undo that|undo it|desfaz|desfazer|anula|anular)[.!]?", RegexOption.IGNORE_CASE)
        private val NUMBER = Regex("(?:com |with |at |a )?([0-9]+(?:[.,][0-9]+)?) ?(?:kgs?|lbs?|reps?|min|minutes?|minutos?)?", RegexOption.IGNORE_CASE)

        val EXAMPLES = listOf(
            "2 eggs and 80 g of oats for breakfast", "bench press 3x8 at 60 kg", "corri 5 km em 27 minutos",
            "remind me to hand in the report on Friday", "aulas de inglês todas as terças das 18h às 19h30", "what do I have tomorrow?",
        )
    }
}
