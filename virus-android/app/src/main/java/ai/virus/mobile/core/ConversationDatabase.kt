package ai.virus.mobile.core

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase

@Entity(tableName = "conversation_messages")
data class StoredMessage(
    @PrimaryKey val id: String,
    val role: String,
    val encryptedText: ByteArray,
    val iv: ByteArray,
    val createdAtEpochMillis: Long
)

@Dao
interface ConversationMessageDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: StoredMessage)

    @Query("SELECT * FROM conversation_messages ORDER BY createdAtEpochMillis DESC LIMIT :limit")
    suspend fun latest(limit: Int): List<StoredMessage>

    @Query("SELECT COUNT(*) FROM conversation_messages")
    suspend fun count(): Int

    @Query("DELETE FROM conversation_messages")
    suspend fun deleteAll()
}

@Database(entities = [StoredMessage::class], version = 1, exportSchema = false)
abstract class ConversationDatabase : RoomDatabase() {
    abstract fun messages(): ConversationMessageDao
}
