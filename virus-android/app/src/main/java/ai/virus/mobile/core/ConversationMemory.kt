package ai.virus.mobile.core

import java.time.Instant
import java.util.UUID

enum class MessageRole { USER, ASSISTANT, SYSTEM }

data class ConversationMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: MessageRole,
    val text: String,
    val createdAt: Instant = Instant.now()
)

interface ConversationMemory {
    suspend fun append(message: ConversationMessage)
    suspend fun recent(limit: Int = 30): List<ConversationMessage>
}

/**
 * Development-only storage. Replace with Room + encrypted-at-rest storage
 * before shipping persistent conversation history.
 */
class InMemoryConversationMemory : ConversationMemory {
    private val messages = mutableListOf<ConversationMessage>()

    override suspend fun append(message: ConversationMessage) {
        messages += message
    }

    override suspend fun recent(limit: Int): List<ConversationMessage> =
        messages.takeLast(limit.coerceAtLeast(0))
}
