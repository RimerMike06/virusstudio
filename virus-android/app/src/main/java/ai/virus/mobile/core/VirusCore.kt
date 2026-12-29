package ai.virus.mobile.core

data class ModelRequest(
    val systemInstruction: String,
    val messages: List<ConversationMessage>
)

interface LanguageModel {
    suspend fun generate(request: ModelRequest): String
}

/**
 * Orchestrates personality, local conversation context and a replaceable
 * inference engine. A real local model adapter is intentionally injected later.
 */
class VirusCore(
    val personality: VirusPersonality,
    private val memory: ConversationMemory = InMemoryConversationMemory(),
    private val model: LanguageModel? = null
) {
    suspend fun send(text: String): String {
        val cleaned = text.trim()
        require(cleaned.isNotEmpty()) { "Message cannot be empty" }

        memory.append(ConversationMessage(role = MessageRole.USER, text = cleaned))
        val engine = model ?: return "Я получил сообщение. Локальная языковая модель ещё не подключена."
        val response = engine.generate(
            ModelRequest(
                systemInstruction = personality.systemInstruction,
                messages = memory.recent()
            )
        ).trim()

        if (response.isNotEmpty()) {
            memory.append(ConversationMessage(role = MessageRole.ASSISTANT, text = response))
        }
        return response
    }

    suspend fun history(limit: Int = 30): List<ConversationMessage> = memory.recent(limit)
}
