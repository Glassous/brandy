package com.glassous.brandy.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "conversations", primaryKeys = ["accountId", "id"])
data class ConversationEntity(
    val accountId: String,
    val id: String,
    val kind: String,
    val targetId: String,
    val title: String,
    val avatar: String = "",
    val lastPreview: String = "",
    val lastAt: Long = 0L,
    val unread: Int = 0,
    val pinnedAt: Long = 0L,
    val muted: Boolean = false,
    val draft: String = "",
    val syncedAt: Long = 0L,
)

@Entity(
    tableName = "messages",
    primaryKeys = ["localId"],
    indices = [
        Index(value = ["accountId", "conversationId", "createdAt"]),
        Index(value = ["accountId", "serverId"], unique = true),
    ],
)
data class MessageEntity(
    val localId: String,
    val accountId: String,
    val conversationId: String,
    val serverId: String? = null,
    val senderId: String,
    val senderName: String = "",
    val senderAvatar: String = "",
    val content: String,
    val createdAt: Long,
    val status: String = MessageStatus.SENT,
    val recalled: Boolean = false,
    val edited: Boolean = false,
    val quoteId: String = "",
    val quoteSenderName: String = "",
    val quoteContent: String = "",
    val clientSentAt: Long = 0L,
)

object MessageStatus {
    const val PENDING = "pending"
    const val SENT = "sent"
    const val FAILED = "failed"
    const val UNCERTAIN = "uncertain"
}

@Entity(tableName = "cache_entries", primaryKeys = ["accountId", "cacheKey"])
data class CacheEntity(
    val accountId: String,
    val cacheKey: String,
    val json: String,
    val updatedAt: Long,
)

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations WHERE accountId = :accountId ORDER BY (CASE WHEN pinnedAt > 0 THEN 0 ELSE 1 END), pinnedAt DESC, lastAt DESC")
    fun observeAll(accountId: String): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE accountId = :accountId AND id = :id")
    fun observe(accountId: String, id: String): Flow<ConversationEntity?>

    @Query("SELECT * FROM conversations WHERE accountId = :accountId AND id = :id")
    suspend fun get(accountId: String, id: String): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE accountId = :accountId")
    suspend fun list(accountId: String): List<ConversationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(items: List<ConversationEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ConversationEntity)

    @Query("UPDATE conversations SET unread = 0 WHERE accountId = :accountId AND id = :id")
    suspend fun markRead(accountId: String, id: String)

    @Query("UPDATE conversations SET unread = unread + 1 WHERE accountId = :accountId AND id = :id")
    suspend fun incrementUnread(accountId: String, id: String)

    @Query("UPDATE conversations SET draft = :draft WHERE accountId = :accountId AND id = :id")
    suspend fun updateDraft(accountId: String, id: String, draft: String)

    @Query("UPDATE conversations SET pinnedAt = :pinnedAt WHERE accountId = :accountId AND id = :id")
    suspend fun updatePinned(accountId: String, id: String, pinnedAt: Long)

    @Query("UPDATE conversations SET muted = :muted WHERE accountId = :accountId AND id = :id")
    suspend fun updateMuted(accountId: String, id: String, muted: Boolean)

    @Query("UPDATE conversations SET title = :title, avatar = CASE WHEN :avatar = '' THEN avatar ELSE :avatar END WHERE accountId = :accountId AND id = :id")
    suspend fun updateInfo(accountId: String, id: String, title: String, avatar: String)

    @Query("DELETE FROM conversations WHERE accountId = :accountId AND id = :id")
    suspend fun delete(accountId: String, id: String)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE accountId = :accountId AND conversationId = :conversationId ORDER BY createdAt DESC, localId DESC LIMIT :limit OFFSET :offset")
    fun observePage(accountId: String, conversationId: String, limit: Int, offset: Int): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE accountId = :accountId AND conversationId = :conversationId ORDER BY createdAt DESC, localId DESC LIMIT 1")
    suspend fun latest(accountId: String, conversationId: String): MessageEntity?

    @Query("SELECT COUNT(*) FROM messages WHERE accountId = :accountId AND conversationId = :conversationId")
    suspend fun count(accountId: String, conversationId: String): Int

    @Query("SELECT * FROM messages WHERE accountId = :accountId AND serverId = :serverId LIMIT 1")
    suspend fun byServerId(accountId: String, serverId: String): MessageEntity?

    @Query("SELECT MAX(createdAt) FROM messages WHERE accountId = :accountId AND conversationId = :conversationId AND serverId IS NOT NULL")
    suspend fun latestServerTime(accountId: String, conversationId: String): Long?

    @Query("SELECT * FROM messages WHERE accountId = :accountId AND conversationId = :conversationId AND status = :status ORDER BY createdAt ASC")
    suspend fun byStatus(accountId: String, conversationId: String, status: String): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE accountId = :accountId AND conversationId = :conversationId AND status = :status ORDER BY clientSentAt ASC")
    suspend fun pending(accountId: String, conversationId: String, status: String = MessageStatus.PENDING): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE accountId = :accountId AND status = :status")
    suspend fun allPending(accountId: String, status: String = MessageStatus.PENDING): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: MessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<MessageEntity>)

    @Query("UPDATE messages SET serverId = :serverId, createdAt = :createdAt, status = :status WHERE localId = :localId")
    suspend fun confirm(localId: String, serverId: String, createdAt: Long, status: String = MessageStatus.SENT)

    @Query("UPDATE messages SET status = :status WHERE localId = :localId")
    suspend fun setStatus(localId: String, status: String)

    @Query("UPDATE messages SET recalled = 1 WHERE accountId = :accountId AND serverId = :serverId")
    suspend fun markRecalled(accountId: String, serverId: String)

    @Query("UPDATE messages SET content = :content, edited = 1 WHERE accountId = :accountId AND serverId = :serverId")
    suspend fun markEdited(accountId: String, serverId: String, content: String)

    @Query("DELETE FROM messages WHERE accountId = :accountId AND conversationId = :conversationId")
    suspend fun deleteConversation(accountId: String, conversationId: String)
}

@Dao
interface CacheDao {
    @Query("SELECT json FROM cache_entries WHERE accountId = :accountId AND cacheKey = :key")
    fun observeJson(accountId: String, key: String): Flow<String?>

    @Query("SELECT * FROM cache_entries WHERE accountId = :accountId AND cacheKey = :key")
    suspend fun get(accountId: String, key: String): CacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(item: CacheEntity)

    @Query("DELETE FROM cache_entries WHERE accountId = :accountId")
    suspend fun clear(accountId: String)

    @Query("DELETE FROM messages WHERE accountId = :accountId")
    suspend fun clearMessages(accountId: String)

    @Query("DELETE FROM conversations WHERE accountId = :accountId")
    suspend fun clearConversations(accountId: String)
}

@Database(
    entities = [ConversationEntity::class, MessageEntity::class, CacheEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class BrandyDatabase : RoomDatabase() {
    abstract fun conversations(): ConversationDao
    abstract fun messages(): MessageDao
    abstract fun cache(): CacheDao
}
