package ai.virus.mobile.model

import ai.virus.mobile.core.LanguageModel
import ai.virus.mobile.core.ModelRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Adapts the synchronous JNI inference bridge to VIRUS CORE's suspend API.
 * Native inference is deliberately dispatched away from the Android main thread.
 */
class LlamaCppLanguageModel(
    private val engine: LlamaCppEngine,
    private val model: LocalModelInfo,
    private val maxTokens: Int = 384
) : LanguageModel {

    override suspend fun generate(request: ModelRequest): String = withContext(Dispatchers.IO) {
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
}
