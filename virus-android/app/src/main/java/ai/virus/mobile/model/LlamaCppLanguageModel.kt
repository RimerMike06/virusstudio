package ai.virus.mobile.model

import ai.virus.mobile.core.LanguageModel
import ai.virus.mobile.core.ModelRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Keeps model weights resident across turns while creating a fresh inference
 * context for each request. Oldest chat turns are trimmed to fit the native
 * context budget conservatively.
 */
class LlamaCppLanguageModel(
    private val engine: LlamaCppEngine,
    private val model: LocalModelInfo,
    private val maxTokens: Int = 384,
    private val promptCharacterBudget: Int = 6000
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
        val prompt = buildPrompt(request)
        engine.generate(model, prompt, maxTokens)
    }

    private fun buildPrompt(request: ModelRequest): String {
        val system = "System: ${request.systemInstruction}\n\n"
        val budget = (promptCharacterBudget - system.length - 32).coerceAtLeast(512)
        val selected = ArrayDeque<String>()
        var used = 0

        request.messages.asReversed().forEach { message ->
            val prefix = when (message.role.name) {
                "USER" -> "User: "
                "ASSISTANT" -> "Assistant: "
                else -> "System: "
            }
            val line = prefix + message.text + "\n"
            if (used + line.length <= budget) {
                selected.addFirst(line)
                used += line.length
            }
        }

        return buildString {
            append(system)
            if (selected.size < request.messages.size) {
                appendLine("[Earlier conversation omitted to fit the context.]")
            }
            selected.forEach { append(it) }
            append("Assistant:")
        }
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
