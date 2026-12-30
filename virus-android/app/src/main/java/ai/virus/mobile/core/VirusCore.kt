package ai.virus.mobile.core

data class ModelRequest(
    val systemInstruction: String,
    val messages: List<ConversationMessage>
)

interface LanguageModel {
    suspend fun generate(request: ModelRequest): String
}

/** Coordinates personality, persistent conversation memory and the active model adapter. */
class VirusCore(
    val personality: VirusPersonality,
    private val memory: ConversationMemory = InMemoryConversationMemory(),
    model: LanguageModel? = null
) {
    @Volatile
    private var activeModel: LanguageModel? = model

    fun setModel(model: LanguageModel?) {
        activeModel = model
    }

    fun hasModel(): Boolean = activeModel != null

    suspend fun send(text: String): String {
        val cleaned = text.trim()
        require(cleaned.isNotEmpty()) { "Message cannot be empty" }

        memory.append(ConversationMessage(role = MessageRole.USER, text = cleaned))
        val engine = activeModel
            ?: return "Сообщение сохранено. Локальная языковая модель не подключена."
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
