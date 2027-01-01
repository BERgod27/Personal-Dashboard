package com.bergod27.day

import com.bergod27.day.core.ModelAnswer
import com.bergod27.day.core.ModelSetup
import com.bergod27.day.core.ToolCall
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LiteRtLmJniException
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.OpenApiTool
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.google.ai.edge.litertlm.tool
import java.io.File

/** A model in memory. All of it is used on one thread, except [stop]. */
interface RunningModel : AutoCloseable {
    val onGraphics: Boolean

    /** What it picks or writes for a text, on its own, after what the [setup] tells it. */
    fun ask(setup: ModelSetup, text: String): ModelAnswer

    /** Reads a setup already, so that the first message after it doesn't wait for that. */
    fun prepare(setup: ModelSetup) {}

    /** Cuts the answer short that another thread is waiting for: its ask() fails. */
    fun stop()
}

/**
 * Gemma 4 E2B (Google, Apache 2.0), run by Google's LiteRT-LM on the graphics chip or on the processor. What it is told
 * is read into it once for every setup, and each message starts from a copy of that, so only the message itself takes time.
 * With the settings of js/tutor-worker.js, because the checks were tested with those.
 */
class Gemma(file: File, cache: File, override val onGraphics: Boolean, setup: ModelSetup) : RunningModel {
    private fun config(setup: ModelSetup) = ConversationConfig(
        systemInstruction = Contents.of(setup.system),
        tools = setup.tools.map { tool(Declared(it)) },
        automaticToolCalling = false,   // the app checks and carries out what it picks
        samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 1.0),   // always the likeliest word, so the same message gives the same result
        maxOutputToken = 400,
        thinkingConfig = ThinkingConfig(enableThinking = false),
        prefillPrefaceOnInit = true,
    )
    private val engine: Engine

    /** What one setup tells it, and the last message that went on from there. */
    private class Told(val config: ConversationConfig, val base: Conversation) { var talk: Conversation? = null }
    private val told = mutableMapOf<ModelSetup, Told>()
    @Volatile private var talk: Conversation? = null

    init {
        Engine.setNativeMinLogSeverity(LogSeverity.ERROR)
        cache.mkdirs()   // what it works out at the first start, for the next ones
        engine = Engine(EngineConfig(file.path, if (onGraphics) Backend.GPU() else Backend.CPU(THREADS), maxNumTokens = 2048, cacheDir = cache.path))
        engine.initialize()
        try { tell(setup) } catch (e: Throwable) { engine.close(); throw e }
    }

    private fun tell(setup: ModelSetup) = told.getOrPut(setup) { config(setup).let { Told(it, engine.createConversation(it)) } }

    override fun prepare(setup: ModelSetup) { tell(setup) }

    override fun ask(setup: ModelSetup, text: String): ModelAnswer {
        val told = tell(setup)
        val copy = try { told.base.clone() } catch (_: LiteRtLmJniException) { engine.createConversation(told.config) }
        // Only now may the copy before it go: on a graphics chip each one waits for the last, which is refused once that is closed.
        told.talk?.close()
        told.talk = copy
        talk = copy
        val answer = copy.sendMessage(text)
        return ModelAnswer(answer.toolCalls.map { ToolCall(it.name, it.arguments) }, "${answer.contents}")
    }

    override fun stop() { talk?.cancelProcess() }

    override fun close() {
        for (it in told.values) { it.talk?.close(); it.base.close() }
        engine.close()
    }

    /** An action as the model reads about it. The app carries it out, not the engine. */
    private class Declared(private val json: String) : OpenApiTool {
        override fun getToolDescriptionJsonString() = json
        override fun execute(paramsJsonString: String) = error("The app does this itself")
    }

    private companion object {
        const val THREADS = 4
    }
}
