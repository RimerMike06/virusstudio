package ai.virus.mobile.model

import ai.virus.mobile.core.LanguageModel
import ai.virus.mobile.core.ModelRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Loads the GGUF weights once and reuses them across turns.
 * A fresh inference context is created per turn; model weights remain resident.
 */
class LlamaCppLanguageModel(
    private val engine: LlamaCppEngine,
    private val model: LocalModelInfo,
    private val maxTokens: Int = 384
) : LanguageModel {

    @Volatile
    private var isLoaded = false

    suspend fun load() = withContext(Dispatchers.IO) {
        if (!isLoaded) {
            engine.load(model)
            isLoaded = true
        }
    }

    override suspend fun generate(request: ModelRequest): String = withContext(Dispatchers.IO) {
        if (!isLoaded) {
            engine.load(model)
            isLoaded = true
        }
        val prompt = buildString {
            appendLine("System: ${request.systemInstruction}")
            appendLine()
            request.messages.forEach { message ->
                when (message.role.name) {
                    "USER" -> append("User: ")
                    "ASSISTANT" -> append("Assistant: ")
                    else -> append("System: ")
                }
                appendLine(message.text)
            }
            append("Assistant:")
        }
        engine.generate(model, prompt, maxTokens)
    }

    fun cancel() = engine.cancel()

    suspend fun unload() = withContext(Dispatchers.IO) {
        shutdown()
    }

    fun shutdown() {
        if (isLoaded) {
            engine.unload()
            isLoaded = false
        }
    }
}
