package io.github.surang.mentorloop.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import io.github.surang.mentorloop.domain.model.ConversationSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val SINGLE_SUMMARY_ID = 1

@Entity(tableName = "conversation_summary")
data class ConversationSummaryEntity(
    @PrimaryKey val id: Int = SINGLE_SUMMARY_ID,
    val content: String,
    val lastCoveredMessageId: Long,
    val updatedAt: Long,
)

@Dao
interface ConversationSummaryDao {
    @Query("SELECT * FROM conversation_summary WHERE id = 1")
    fun observe(): Flow<ConversationSummaryEntity?>

    @Query("SELECT * FROM conversation_summary WHERE id = 1")
    suspend fun load(): ConversationSummaryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ConversationSummaryEntity)

    @Query("DELETE FROM conversation_summary")
    suspend fun deleteAll()
}

class RoomConversationSummaryStore(
    database: MentorLoopDatabase,
) : ConversationSummaryStore {
    constructor(context: Context) : this(MentorLoopDatabase.get(context))

    private val dao = database.conversationSummaryDao()

    override val summary: Flow<ConversationSummary?> = dao.observe().map { entity ->
        entity?.toDomain()
    }

    override suspend fun load(): ConversationSummary? = dao.load()?.toDomain()

    override suspend fun save(summary: ConversationSummary) {
        dao.upsert(summary.toEntity())
    }

    override suspend fun clear() {
        dao.deleteAll()
    }
}

private fun ConversationSummary.toEntity(): ConversationSummaryEntity = ConversationSummaryEntity(
    id = SINGLE_SUMMARY_ID,
    content = content,
    lastCoveredMessageId = lastCoveredMessageId,
    updatedAt = updatedAt,
)

private fun ConversationSummaryEntity.toDomain(): ConversationSummary = ConversationSummary(
    content = content,
    lastCoveredMessageId = lastCoveredMessageId,
    updatedAt = updatedAt,
)
