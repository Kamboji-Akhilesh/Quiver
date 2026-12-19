package com.quiver.app.ai.engine

import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/**
 * The Gemini Nano that ships with the phone (Android AICore), used through ML Kit's
 * Prompt API. No model file to download into Quiver, and nothing leaves the phone.
 * Only some phones have it; everywhere else [status] is UNAVAILABLE and Quiver
 * keeps using its own Gemma model.
 */
object GeminiNano {
    /** Stands in for a model file path so the agent and [EngineHolder] need no other change. */
    const val PATH = "gemini-nano://on-device"

    /** A [FeatureStatus]: AVAILABLE, DOWNLOADABLE, DOWNLOADING or UNAVAILABLE. */
    suspend fun status(): Int = runCatching {
        val m = Generation.getClient()
        try { m.checkStatus() } finally { m.close() }
    }.getOrDefault(FeatureStatus.UNAVAILABLE)

    /** Asks AICore to fetch Nano (the phone's own download, managed by Google). Returns the new status. */
    suspend fun download(): Int {
        runCatching {
            val m = Generation.getClient()
            try { m.download().collect { } } finally { m.close() }
        }
        return status()
    }
}

class GeminiNanoEngine : InferenceEngine {
    private val model by lazy { Generation.getClient() }

    // Streamed chunks are new text (deltas), the same shape MediaPipeEngine emits.
    override fun generate(prompt: String): Flow<String> =
        model.generateContentStream(prompt)
            .map { it.candidates.firstOrNull()?.text.orEmpty() }
            .catch { throw IllegalStateException("Gemini Nano couldn't answer: ${it.message}", it) }

    override fun close() { runCatching { model.close() } }
}
