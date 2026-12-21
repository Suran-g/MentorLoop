package io.github.surang.mentorloop.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import androidx.room.withTransaction
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.MessageKind
import io.github.surang.mentorloop.domain.model.MessageStatus
import io.github.surang.mentorloop.domain.model.TokenUsage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val role: String,
    val content: String,
    val status: String,
    val timestamp: Long,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val totalTokens: Int? = null,
    @ColumnInfo(defaultValue = "Text") val kind: String = MessageKind.Text.name,
    val pendingActionId: Long? = null,
    @ColumnInfo(defaultValue = "0") val isProactive: Boolean = false,
    val imageId: Long? = null,
)

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages ORDER BY id ASC")
    fun observeAll(): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages ORDER BY id ASC")
    suspend fun loadAll(): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun loadById(id: Long): MessageEntity?

    @Query("SELECT COUNT(*) FROM messages WHERE imageId = :imageId")
    suspend fun countByImageId(imageId: Long): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: MessageEntity): Long

    @Update
    suspend fun update(entity: MessageEntity)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM messages")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(entities: List<MessageEntity>)
}

class RoomMessageStore(
    private val database: MentorLoopDatabase,
    private val imageStore: ImageStore? = null,
) : MessageStore {
    constructor(context: Context) : this(MentorLoopDatabase.get(context))

    private val dao = database.messageDao()

    override val messages: Flow<List<ChatMessage>> = dao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    override suspend fun append(message: ChatMessage): ChatMessage {
        val id = dao.insert(message.toEntity())
        return message.copy(id = id)
    }

    override suspend fun update(message: ChatMessage) {
        dao.update(message.toEntity())
    }

    override suspend fun delete(id: Long) {
        val target = dao.loadById(id) ?: return
        dao.deleteById(id)
        val imageId = target.imageId ?: return
        if (dao.countByImageId(imageId) == 0) {
            imageStore?.deleteAttachment(imageId)
        }
    }

    override suspend fun replaceAll(messages: List<ChatMessage>) {
        database.withTransaction {
            dao.deleteAll()
            if (messages.isNotEmpty()) {
                dao.insertAll(messages.map { it.toEntity() })
            }
        }
    }

    override suspend fun clear() {
        dao.deleteAll()
    }
}

private fun ChatMessage.toEntity(): MessageEntity = MessageEntity(
    id = id,
    role = role.name,
    content = content,
    status = status.name,
    timestamp = timestamp,
    promptTokens = tokenUsage?.promptTokens,
    completionTokens = tokenUsage?.completionTokens,
    totalTokens = tokenUsage?.totalTokens,
    kind = kind.name,
    pendingActionId = pendingActionId,
    isProactive = isProactive,
    imageId = imageId,
)

private fun MessageEntity.toDomain(): ChatMessage {
    val usage = if (
        promptTokens != null || completionTokens != null || totalTokens != null
    ) {
        TokenUsage(
            promptTokens = promptTokens,
            completionTokens = completionTokens,
            totalTokens = totalTokens,
        )
    } else {
        null
    }
    return ChatMessage(
        id = id,
        role = ChatRole.entries.firstOrNull { it.name == role } ?: ChatRole.User,
        content = content,
        status = MessageStatus.entries.firstOrNull { it.name == status } ?: MessageStatus.Sent,
        timestamp = timestamp,
        tokenUsage = usage,
        kind = MessageKind.entries.firstOrNull { it.name == kind } ?: MessageKind.Text,
        pendingActionId = pendingActionId,
        isProactive = isProactive,
        imageId = imageId,
    )
}
