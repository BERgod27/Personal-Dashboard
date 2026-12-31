package com.bergod27.day.core

import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Collections
import java.util.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/** The same words must fill in the same things, and be answered the same, on the phone and on the website (tools/fixtures/tutor.mjs). */
class TutorTest {
    private val web = parseObject(javaClass.getResource("/tutor.json")!!.readText())!!
    private val docs = web.obj("docs")!!
    private val dir = Files.createTempDirectory("tutor").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val model = GivenModel()
    private var now = Instant.EPOCH
    private val dashboard = Dashboard(dir, Api("http://127.0.0.1:1"), scope, saveDelay = 1.hours)
    private val tutor = Tutor(dashboard, model, scope) { now }
    private val zone = TimeZone.getDefault()

    /** Answers like the model did when the website was asked. */
    private inner class GivenModel : TutorModel {
        private val answers = web.obj("answers")!!
        val asked: MutableList<String> = Collections.synchronizedList(mutableListOf())
        var fails: String? = null
        var hangs = false
        override val size = 0L
        override val state = MutableStateFlow<ModelState>(ModelState.Here(ready = true))
        override fun look() {}
        override fun download(anyNetwork: Boolean) {}
        override fun cancelDownload() {}
        override fun remove() {}
        override fun warmUp(setup: ModelSetup) {}
        override suspend fun ask(setup: ModelSetup, text: String): ModelAnswer {
            asked += text
            fails?.let { throw ModelStopped(it) }
            if (hangs) awaitCancellation()
            val answer = answers.obj(text)!!
            return ModelAnswer(answer["calls"]!!.jsonArray.map { it.jsonArray }.map { ToolCall(it[0].jsonPrimitive.content, (it.getOrNull(1) as? JsonObject).orEmpty().mapValues { (_, value) -> plain(value) }) }, answer.text("wrote").orEmpty())
        }

        /** Every number a Double, as Google's engine gives them. */
        private fun plain(value: JsonElement): Any? = when (value) {
            is JsonObject -> value.mapValues { plain(it.value) }
            is JsonArray -> value.map(::plain)
            is JsonPrimitive -> if (value.isString) value.content else value.booleanOrNull ?: value.doubleOrNull
        }
    }

    @BeforeTest
    fun open() = runBlocking {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Lisbon"))
        dashboard.write("session", parseObject("""{"username": "bernardo", "token": "x", "loaded": true}"""))
        dashboard.write("uni", docs.obj("uni"))
        dashboard.open()
    }

    @AfterTest
    fun cleanUp() = runBlocking {
        scope.coroutineContext.job.cancelAndJoin()
        TimeZone.setDefault(zone)
        dir.deleteRecursively()
        Unit
    }

    private fun start(at: String, planner: JsonObject, meals: JsonObject) {
        now = LocalDateTime.parse(at).atZone(ZoneId.systemDefault()).toInstant()
        tutor.newChat()
        dashboard.edit(PLANNER) { planner }
        dashboard.edit(MEALS) { meals }
    }

    /** The [chat], how its entries read and what changed in the documents, compared with the website after [step]. */
    private fun compare(about: String, chat: List<JsonObject>, step: JsonObject, planner: JsonObject, meals: JsonObject) {
        val state = dashboard.state.value
        val given = state.chat.flatMap { it.entries }.mapNotNull { it.json.obj("undo") }.flatMap { listOfNotNull(it.text("id"), it.text("session")) + it.strings("ids") }.filterNot(KNOWN::matches).distinct()
        fun tidy(json: JsonElement): JsonElement = when (json) {
            is JsonObject -> JsonObject(json.mapValues { tidy(it.value) })
            is JsonArray -> JsonArray(json.map(::tidy))
            is JsonPrimitive -> if (json.isString && json.content in given) json("new${given.indexOf(json.content) + 1}") else json
        }
        val app = state.chat.map { message ->
            val lines = message.entries.map { tutor.describe(it) }.map { JsonArray(listOf(json(it.title), json(it.detail))) }
            tidy(message.json.with("lines" to JsonArray(lines))) as JsonObject
        }
        for ((i, message) in chat.withIndex()) assertEquals(full(message), app.getOrNull(i)?.let(::full), "message $i after: $about")
        assertEquals(chat.size, app.size, about)
        assertEquals(step.obj("planner"), tidy(changes(planner, state.planner)).takeIf { it != EMPTY }, "planner after: $about")
        assertEquals(step.obj("meals"), tidy(changes(meals, state.meals)).takeIf { it != EMPTY }, "meals after: $about")
    }

    /** Without the fields that say nothing: the website leaves some of them out, and the app others. */
    private fun full(json: JsonObject) = json.filterValues { it != JsonNull && it != json("") && it != JsonPrimitive(false) && it != JsonArray(emptyList()) && it != EMPTY }

    /** Like changes() in tools/fixtures/tutor.mjs. */
    private fun changes(a: JsonElement?, b: JsonElement?): JsonElement = when {
        a is JsonArray && b is JsonArray -> JsonObject(mapOf("new" to JsonArray(b - a.toSet()), "gone" to JsonArray(a - b.toSet())))
        a is JsonObject && b is JsonObject -> JsonObject((a.keys + b.keys).filter { a[it] != b[it] }.associateWith { changes(a[it], b[it]) })
        else -> b ?: JsonNull
    }

    private fun say(text: String) = runBlocking {
        tutor.send(text)
        if (model.hangs) { withTimeout(20.seconds) { while (model.asked.isEmpty()) delay(5) }; tutor.stop() }
        withTimeout(20.seconds) { tutor.isBusy.first { !it } }
    }

    @Test
    fun `a message does what it does on the website`() {
        for (run in web.objects("messages")) {
            val planner = docs.obj("planner")!!.with("tasks" to run["tasks"])
            val meals = docs.obj("meals")!!
            for (step in run.objects("messages")) {
                start(run.text("at")!!, planner, meals)
                say(step.text("text")!!)
                compare(step.text("text")!!, listOf(JsonObject(mapOf("role" to json("user"), "text" to step["text"]!!)), step.obj("answer")!!), step, planner, meals)
            }
        }
    }

    @Test
    fun `a conversation goes on like on the website`() {
        val plays = web.getValue("plays").jsonArray
        for (play in plays) {
            val planner = (if (play === plays.last()) web.obj("inPounds")!! else docs.obj("planner")!!)
            val meals = docs.obj("meals")!!
            start("2027-02-16T14:05", planner, meals)
            val chat = mutableListOf<JsonObject>()
            var about = ""
            for (step in play.jsonArray.map { it as JsonObject }) {
                about += " > " + (step.text("say") ?: "tap ${step["tap"]}")
                model.asked.clear()
                model.fails = step.text("fails")
                model.hangs = step.flag("stop")
                now = now.plusSeconds(60L * (step.int("wait") ?: 0))
                step.text("say")?.let(::say)
                (step["tap"] as? JsonArray)?.map { it.jsonPrimitive.int }?.let { (m, e) ->
                    val entry = dashboard.state.value.chat[m].entries[e]
                    val options = entry.options
                    when {
                        entry.hold == null -> tutor.toggle(entry)
                        entry.need != null -> tutor.add(entry, step.text("typed").orEmpty())
                        options != null -> tutor.add(entry, options[step.int("option") ?: 0])
                        else -> tutor.add(entry)
                    }
                }
                for ((i, message) in step["changed"]?.jsonArray.orEmpty().map { it.jsonArray }) {
                    val at = i.jsonPrimitive.int
                    if (at < chat.size) chat[at] = message as JsonObject else chat += message as JsonObject
                }
                assertEquals(step.strings("asked"), model.asked, about)
                assertEquals(step.text("box"), tutor.back.value, about)
                tutor.backTaken()
                compare(about, chat, step, planner, meals)
            }
        }
    }

    @Test
    fun `a look-up finds the same`() {
        val data = TutorData(dashboard) { now }
        start(web.objects("lookUps").first().text("at")!!, docs.obj("planner")!!, docs.obj("meals")!!)
        for (run in web.objects("lookUps")) {
            now = LocalDateTime.parse(run.text("at")!!).atZone(ZoneId.systemDefault()).toInstant()
            assertEquals(full(run.obj("found")!!), full(data.answer(run.obj("asked")!!).json), "${run["at"]} ${run["asked"]}")
        }
    }

    @Test
    fun `two quick taps take an entry back once`() {
        start("2027-02-16T14:05", docs.obj("planner")!!, docs.obj("meals")!!)
        say("bebi 2 copos de água")
        val entry = dashboard.state.value.chat.last().entries.single()
        fun water() = Meals(dashboard.state.value.meals).water(LocalDate.of(2027, 2, 16))
        assertEquals(1250.0, water())
        tutor.toggle(entry)
        tutor.toggle(entry)
        assertEquals(750.0, water())
        tutor.toggle(dashboard.state.value.chat.last().entries.single())
        assertEquals(1250.0, water())
    }

    @Test
    fun `the chat is there again, and a message that got no answer is back in the box`() = runBlocking {
        start("2027-02-16T14:05", docs.obj("planner")!!, docs.obj("meals")!!)
        say("bebi 2 copos de água")
        dashboard.chat { it + Message(parseObject("""{"role": "user", "text": "corri 5 km em 27 minutos"}""")!!) }
        withTimeout(20.seconds) { while (dashboard.read("chat")?.objects("messages")?.size != 3) delay(5) }

        val later = Dashboard(dir, Api("http://127.0.0.1:1"), scope)
        later.open()
        val again = Tutor(later, model, scope) { now }
        again.open()
        assertEquals("corri 5 km em 27 minutos", again.back.value)
        assertEquals(listOf("bebi 2 copos de água", null), later.state.value.chat.map { it.typed })
        assertEquals(Line("Water", "500 ml"), again.describe(later.state.value.chat.last().entries.single()))
    }

    @Test
    fun `signing out empties the chat, and a late answer fills in nothing`() = runBlocking {
        start("2027-02-16T14:05", docs.obj("planner")!!, docs.obj("meals")!!)
        say("bebi 2 copos de água")
        model.hangs = true
        tutor.send("corri 5 km em 27 minutos")
        withTimeout(20.seconds) { while (model.asked.size < 2) delay(5) }
        assertEquals(Dashboard.SignOut.DONE, dashboard.signOut(discard = true))
        tutor.stop()
        assertEquals(emptyList(), dashboard.state.value.chat)
        assertEquals(null, tutor.back.value)
        assertEquals(null, dashboard.read("chat"))
        dashboard.edit(MEALS) { it.addWater(LocalDate.of(2027, 2, 16), 250.0) }
        assertEquals(EMPTY, dashboard.state.value.meals)
    }

    private companion object {
        /** An id of the documents that the test starts with. */
        val KNOWN = Regex("[a-z]\\d+")
    }
}
