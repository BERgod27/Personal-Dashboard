package com.bergod27.day.core

import java.time.Instant
import java.time.ZoneId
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

    /** What it picks or writes for a text, which it reads on its own after the [setup]. Stops when the caller is cancelled. */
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

/** [calls]: the actions it picked. [wrote]: what it said instead. */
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
    val label: String get() {
        val labels = entries.filter { it.hold == null }.ifEmpty { entries }.map { if (it.isDone) "Ticked off" else if (it.isMove) "Moved" else if (it.isCopy) "Copied" else if (it.isDelete) "Deleted" else if (it.isChange || json.flag("changed")) "Changed" else "Added" }.distinct()
        return labels.singleOrNull() ?: "Done"
    }


    /** The question it ends with, and what that was about. */
    internal val question: String? = json.text("ask")
    internal val asked: String? = json.text("asked")
    internal val looked: JsonObject? = json.obj("looked")
    internal val at: Double? = json.number("at")

    internal fun saying(words: String) = Message(if (question != null) json.with("ask" to json(words)) else json.with("say" to json(words)))

    internal fun with(entries: List<Entry>, say: String? = json.text("say")) = Message(json.with("entries" to JsonArray(entries.map { it.json }), "say" to say?.let(::json)))
}

/**
 * Ask tutor: an assistant that knows what is in the app. What was done, eaten or has to be done gets filled in on the
 * right page; what is there already can be moved, changed or deleted; and it answers questions, in its own words.
 *
 * A small model on this phone does it in steps (js/tutor-assistant.js): what does the message want, then the actions,
 * then the answer. What it picks is checked before it is saved: days and amounts come from the words that were typed, what
 * is doubtful waits for a tap, and everything has an Undo. What it says is never taken for something that was done.
 * New entries go through the website's js/tutor-actions.js, like on the website.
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
        scope.launch { for (setup in listOf(rules.log, rules.sort, rules.talk, rules.edit)) model.warmUp(setup) }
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
        if (!work.open.compareAndSet(true, false)) return work.job?.cancel() ?: Unit   // it is done, and only looks for words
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

    private suspend fun answer(work: Working, typed: String, last: Message?) {
        if (UNDO.matches(typed)) return takeBack(work, asked(typed))
        rules.know(data.foods())
        val bare = rules.bareFood(asked(typed))
        val text = rules.whole(asked(typed))

        // Only a number, right after "What weight?": it goes in the open field.
        val open = last?.entries.orEmpty().filter { it.hold != null && it.need != null }.singleOrNull()
        val number = NUMBER.matchEntire(text)?.groupValues?.get(1)
        if (open != null && number != null) {
            if (!close(work)) return
            val filled = data.apply(open.filled(number.replace(',', '.').toDouble()))
            val asked = asked(text)
            dashboard.chat { all -> all.map { m -> if (open in m.entries) m.with(m.entries - open) else m } }
            reply(entries(listOf(filled)))
            return sayDone(asked)
        }

        // "É porco bebé", after a food that was in no list: it is that one.
        last?.entries.orEmpty().filter { it.hold != null && it.options != null }.lastOrNull()?.let { waiting ->
            val asked = asked(text)
            val found = rules.meant(asked, waiting) ?: return@let
            if (!close(work)) return
            dashboard.chat { all -> all.map { m -> if (waiting in m.entries) m.with(m.entries - waiting) else m } }
            reply(entries(listOf(data.apply(found))))
            return sayDone(asked)
        }

        // Only "leitão": no model needed to log that.
        if (bare) {
            // After what there was for dinner yesterday, it was for dinner yesterday too.
            val with = past().firstOrNull()?.takeIf { (it.json.number("age") ?: 99.0) < 15 }?.message?.entries?.lastOrNull { it.type == "food" }
            val there = chat.flatMap { it.entries }.filter { it.saved && it.type == "food" }.map { listOf(it.data["name"], it.data["date"], it.data["slot"]) }
            val call = ToolCall("log_food", mapOf("items" to listOf(mapOf("food" to typed, "quantity" to 1, "unit" to "piece"))))
            val found = rules.plan(listOf(call), "", text, data.context(), null).entries.map { if (with == null) it else it.alongside(with) }.distinctBy { it.data }
                .map { if (listOf(it.data["name"], it.data["date"], it.data["slot"]) in there) it.heldFor("That is logged already. Add it once more?") else it }
            if (found.isNotEmpty()) {
                if (!close(work)) return
                reply(entries(found.map { if (it.hold == null) data.apply(it) else it }))
                return sayDone(asked(text))
            }
        }

        // An answer to the tutor's question goes to the model together with what was said first.
        val full = if (last?.question != null && !text.endsWith("?")) "${last.asked}. $text" else text
        val past = past()
        // Follow-ups are about what was filled in. What was changed or moved since is another matter.
        val next = rules.follow(full, past.map { it.json }, data.context())?.takeIf { next -> next.undo.map { (message, entry) -> past[message].message.entries[entry] }.none { it.isChange || it.isDelete || it.isCopy } }
        val asked = asked(full)
        // A correction of what was just said, or a move in so many words: the rules are sure, without the model.
        if (next != null && (next.move != null || next.undo.isNotEmpty())) {
            if (!close(work)) return
            val gone = if (next.add.isEmpty()) next.undo.map { (message, entry) -> past[message].message.entries[entry] } else emptyList()
            goOn(next, full, past)
            return if (gone.isEmpty()) sayDone(asked) else sayDone(asked, gone.map { line(it).replaceBefore(':', "Deleted") })
        }
        val alone = if (full == text) asked else asked(text)
        when (val wants = rules.sorted(alone, model.ask(rules.sort, rules.sortText(alone)).wrote)) {
            "undo" -> return takeBack(work, alone)
            "edit" -> if (full == text && edit(work, asked)) return   // or it answers the tutor's question
            // Without words, what was looked up is the answer, below.
            "ask", "chat" -> words(alone, wants).let { words ->
                if (words.isNotEmpty()) return if (close(work)) reply("say" to json(words)) else Unit
            }
        }
        if (next != null && next.before == null) return if (close(work)) goOn(next, full, past) else Unit

        var plan = ask(full, next?.before)
        // It makes no sense alone: once more, together with the message before it. That is a guess, so it waits for a tap.
        if ((plan.nothing || plan.ask.isNotEmpty()) && next?.before == null) {
            past.firstOrNull()?.let { rules.goOn(full, it.json) }?.let { before ->
                val guess = ask(full, before)
                if (guess.entries.isNotEmpty()) plan = Plan(JsonObject(mapOf("entries" to toJson(guess.entries.map { it.heldFor("Is this what you meant?") }), "say" to json(guess.say), "ask" to json(guess.ask), "show" to (guess.show ?: json(null)))))
            }
        }
        // Nothing to fill in after all: then it is something to answer, or to ask for.
        if (plan.entries.isEmpty()) {
            val words = if (plan.show != null) words(asked, "ask") else if (plan.nothing) words(asked, "done", note = "If they want something logged, a detail is missing: ask which food, exercise or task, and how much or when. If not, just answer them.") else words(asked, "done", note = plan.ask.ifEmpty { plan.say })
            if (words.isNotEmpty()) {
                if (close(work)) if (plan.ask.isEmpty()) reply("say" to json(words), "looked" to plan.show) else reply("ask" to json(words), "asked" to json(full))
                return
            }
        }
        val found = plan.entries.map { if (it.hold != null && it.options != null) estimated(it) else it }
        if (!close(work)) return
        reply(
            entries(found.map { if (it.hold == null) data.apply(it) else it }), "say" to json(if (plan.nothing) NOT_HERE else plan.say), "ask" to json(plan.ask),
            "asked" to json(if (plan.ask.isEmpty()) "" else full), "looked" to plan.show, "show" to plan.show?.let { data.answer(it).json },
        )
        if (plan.entries.isNotEmpty()) sayDone(asked)
    }

    // ---------------------------------------------------------------- the steps of js/tutor-assistant.js

    private val today get() = now().atZone(ZoneId.systemDefault()).toLocalDate()
    private fun asked(text: String): TutorRules.Asked {
        val said = chat.dropLastWhile { it === working.value?.message }.takeLast(4).map { m ->
            if (m.typed != null) "user" to m.typed else "you" to (listOfNotNull(m.said) + m.entries.map(::line)).joinToString(". ").ifEmpty { m.found?.title.orEmpty() }
        }
        return TutorRules.Asked(text, said, data.board(rules.days(text, today), chat.lastOrNull { it.entries.isNotEmpty() }?.entries.orEmpty()), data.context())
    }

    /** An entry in words, for the model. */
    private fun line(entry: Entry): String = data.describe(entry).let { (title, detail) ->
        val did = if (entry.takenBack) "Taken back" else if (entry.hold != null) "Waiting" else Message(JsonObject(mapOf("entries" to toJson(listOf(entry))))).label
        "$did: $title" + if (detail.isEmpty() || detail == did) "" else " · $detail"
    }

    /** The model's own words for an answer; empty when it has none that can be shown. */
    private suspend fun words(asked: TutorRules.Asked, kind: String, done: List<String> = emptyList(), waiting: List<String> = emptyList(), note: String = ""): String {
        suspend fun say(asked: TutorRules.Asked) = rules.spoken(model.ask(rules.talk, rules.talkText(asked, kind, done, waiting, note)).wrote, done.isNotEmpty())
        val said = say(asked)
        // A small model likes to say the same again. Without its earlier answers in front of it, it can't.
        val again = said.length > 30 && asked.chat.any { (who, before) -> who == "you" && before.take(30) == said.take(30) }
        return if (again && kind == "ask") say(asked.withoutAnswers()) else said
    }

    /** A food that is in no list, with the model's estimate of it to tap. */
    private suspend fun estimated(entry: Entry): Entry =
        rules.guessed(model.ask(rules.guess, entry.data.text("name").orEmpty()).wrote, entry)?.let(entry::offering) ?: entry

    /** What is there gets moved, changed, deleted or ticked off. False when it found neither what to change nor words for that. */
    private suspend fun edit(work: Working, asked: TutorRules.Asked): Boolean {
        // "Undo that and put it back on today", after a move: that is its Undo, and what was there before the move stays where it is.
        val last = chat.lastOrNull { m -> m.entries.any { it.saved } }?.entries?.singleOrNull { it.saved }?.takeIf { it.isMove }
        if (last != null && UNDO_FIRST.containsMatchIn(asked.text) && rules.days(asked.text, today).any { "$it" == last.data.text("from") }) { takeBack(work, asked); return true }
        val picked = rules.edits(asked, model.ask(rules.edit, rules.editText(asked)).calls)
        val entries = picked.mapNotNull { if (it.isMove || it.isCopy) data.move(if (it.isCopy) it.data.with("as" to json("copy")) else it.data, it.hold).first else it }
        if (entries.isEmpty()) {
            val words = words(asked, "done", note = "You could not tell which thing on the dashboard they mean, or what should happen to it. Ask them that.")
            if (words.isNotEmpty() && close(work)) reply("say" to json(words))
            return words.isNotEmpty()
        }
        if (!close(work)) return true
        reply(entries(entries.map { if (it.hold == null) data.apply(it) else it }))
        sayDone(asked)
        return true
    }

    private suspend fun takeBack(work: Working, asked: TutorRules.Asked) {
        if (!close(work)) return
        val undone = undoLast()
        sayDone(asked, undone.map { line(it).replaceBefore(':', "Taken back") }, "undone")
    }


    /** What was just done is in the chat already. Now the model says so as well; when it can't, the entries speak for themselves. */
    private suspend fun sayDone(asked: TutorRules.Asked, done: List<String>? = null, kind: String = "done") {
        val answer = chat.lastOrNull() ?: return
        val (waiting, saved) = answer.entries.partition { it.hold != null }
        // With some of it saved and some of it not, it tends to say that all is done.
        if (waiting.isNotEmpty() && saved.isNotEmpty()) return
        val lines = done ?: saved.map(::line).map { if (answer.json.flag("changed")) it.replaceBefore(':', "Changed") else it }
        val words = words(asked, kind, lines, waiting.map { "${line(it)} (${it.hold})" }, if (lines.isEmpty() && waiting.isEmpty()) answer.said.orEmpty() else "")
        // Meanwhile a tap may have changed the entries.
        if (words.isNotEmpty()) dashboard.chat { all -> all.map { m -> if (m.at == answer.at && m === all.last()) m.saying(words) else m } }
    }

    /** [before]: what the message goes on from. The model gets both, if there is room for them. */
    private suspend fun ask(text: String, before: JsonObject?): Plan {
        val first = before?.text("text")?.takeIf { it.length + text.length <= MAX_CHARS }
        val answer = model.ask(rules.log, if (first == null) text else "$first. $text")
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

    private fun undoLast(): List<Entry> {
        val saved = chat.lastOrNull { m -> m.entries.any { it.saved } }?.entries?.filter { it.saved }.orEmpty()
        withdraw(saved)
        reply("say" to json(if (saved.isEmpty()) "There is nothing to undo." else takenBack(saved)))
        return saved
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
        private val UNDO_FIRST = Regex("^\\s*(undo|desfaz|anula)\\b", RegexOption.IGNORE_CASE)
        private val NUMBER = Regex("(?:com |with |at |a )?([0-9]+(?:[.,][0-9]+)?) ?(?:kgs?|lbs?|reps?|min|minutes?|minutos?)?", RegexOption.IGNORE_CASE)

        val EXAMPLES = listOf(
            "2 eggs and 80 g of oats for breakfast", "passa o que comi hoje para ontem", "bench press 3x8 at 60 kg",
            "o que posso jantar com as calorias que me faltam?", "remind me to hand in the report on Friday", "what do I have tomorrow?",
        )
    }
}
