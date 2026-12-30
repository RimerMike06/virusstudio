package ai.virus.mobile.model

import ai.virus.mobile.core.LanguageModel
import ai.virus.mobile.core.ModelRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Keeps model weights resident across turns while creating a fresh inference
 * context for each request. Uses the Qwen2.5 ChatML conversation format.
 */
class LlamaCppLanguageModel(
    private val engine: LlamaCppEngine,
    private val model: LocalModelInfo,
    private val maxTokens: Int = 192,
    private val promptCharacterBudget: Int = 3600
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
        engine.generate(model, prompt, maxTokens).also { result ->
            if (result.isBlank()) {
                throw IllegalStateException("Модель завершила генерацию без текста. Проверь формат запроса и журнал VIRUS-LLAMA.")
            }
        }
    }

    private fun buildPrompt(request: ModelRequest): String {
        val system = "<|im_start|>system\n${request.systemInstruction.trim()}<|im_end|>\n"
        val budget = (promptCharacterBudget - system.length - 64).coerceAtLeast(512)
        val selected = ArrayDeque<String>()
        var used = 0

        request.messages.asReversed().forEach { message ->
            val role = when (message.role.name) {
                "USER" -> "user"
                "ASSISTANT" -> "assistant"
                else -> "system"
            }
            val text = message.text.trim()
            val block = "<|im_start|>$role\n$text<|im_end|>\n"
            if (used + block.length <= budget) {
                selected.addFirst(block)
                used += block.length
            }
        }

        return buildString {
            append(system)
            if (selected.size < request.messages.size) {
                append("<|im_start|>system\n[Earlier conversation omitted to fit the context.]<|im_end|>\n")
            }
            selected.forEach(::append)
            append("<|im_start|>assistant\n")
        }
    }

    fun cancel(source: String = "LANGUAGE_MODEL") = engine.cancel(source)

    fun diagnosticStatus(): String = runCatching { engine.status() }.getOrDefault("Статус движка недоступен")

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
