package com.bergod27.day

import com.bergod27.day.core.ModelAnswer
import com.bergod27.day.core.ModelSetup
import com.bergod27.day.core.ModelState
import com.bergod27.day.core.ToolCall
import com.bergod27.day.core.TutorModel
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow

/** A model that picks what it was told to pick for a message, and thinks forever about any other. */
class FakeModel : TutorModel {
    override val state = MutableStateFlow<ModelState>(ModelState.Missing())
    override val size = 2_481_831_936
    private val answers = ConcurrentHashMap<String, ModelAnswer>()

    private val said = ConcurrentHashMap<String, String>()

    /** What it says in the other steps (js/tutor-assistant.js), when this is in what it reads. */
    fun says(words: String, about: String) { said[about] = words }

    fun picks(text: String, vararg calls: Pair<String, Map<String, Any?>>) { answers[text] = ModelAnswer(calls.map { (name, arguments) -> ToolCall(name, arguments) }, "") }

    override fun look() {}
    override fun download(anyNetwork: Boolean) { state.value = ModelState.Downloading(0, size, if (anyNetwork) "about 9 min left" else "waiting for Wi-Fi") }
    override fun cancelDownload() { state.value = ModelState.Missing() }
    override fun remove() { state.value = ModelState.Missing() }
    override fun warmUp(setup: ModelSetup) {}
    override suspend fun ask(setup: ModelSetup, text: String): ModelAnswer =
        if (setup.tools.any { "log_food" in it }) answers[text] ?: awaitCancellation() else ModelAnswer(emptyList(), said.entries.find { it.key in text }?.value.orEmpty())
}
