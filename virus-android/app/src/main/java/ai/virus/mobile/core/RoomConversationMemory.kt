package ai.virus.mobile.core

import android.content.Context
import androidx.room.Room
import java.time.Instant

/** Persistent memory; message bodies are encrypted before being stored in Room. */
class RoomConversationMemory(
    context: Context,
    private val cipher: MessageCipher = MessageCipher()
) : ConversationMemory {
    private val database = Room.databaseBuilder(
        context.applicationContext,
        ConversationDatabase::class.java,
        "virus-conversations.db"
    ).build()

    override suspend fun append(message: ConversationMessage) {
        val (encrypted, iv) = cipher.encrypt(message.text)
        database.messages().insert(
            StoredMessage(
                id = message.id,
                role = message.role.name,
                encryptedText = encrypted,
                iv = iv,
                createdAtEpochMillis = message.createdAt.toEpochMilli()
            )
        )
    }

    override suspend fun recent(limit: Int): List<ConversationMessage> =
        database.messages().latest(limit.coerceAtLeast(0))
            .asReversed()
            .map { stored ->
                ConversationMessage(
                    id = stored.id,
                    role = MessageRole.valueOf(stored.role),
                    text = cipher.decrypt(stored.encryptedText, stored.iv),
                    createdAt = Instant.ofEpochMilli(stored.createdAtEpochMillis)
                )
            }

    suspend fun count(): Int = database.messages().count()

    suspend fun clear() {
        database.messages().deleteAll()
    }

    fun close() = database.close()
}
