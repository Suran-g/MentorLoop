package io.github.surang.mentorloop.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import androidx.room.withTransaction
import io.github.surang.mentorloop.ai.MiniJson
import io.github.surang.mentorloop.domain.model.PendingAction
import io.github.surang.mentorloop.domain.model.PendingActionChange
import io.github.surang.mentorloop.domain.model.PendingActionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Entity(tableName = "pending_actions")
data class PendingActionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val toolName: String,
    val argumentsJson: String,
    val title: String,
    val summary: String,
    val changesJson: String,
    val status: String,
    val errorDetail: String?,
    val createdAt: Long,
    val resolvedAt: Long?,
    val undoSnapshotJson: String? = null,
)

@Dao
interface PendingActionDao {
    @Query("SELECT * FROM pending_actions ORDER BY id ASC")
    fun observeAll(): Flow<List<PendingActionEntity>>

    @Query("SELECT * FROM pending_actions ORDER BY id ASC")
    suspend fun loadAll(): List<PendingActionEntity>

    @Query("SELECT * FROM pending_actions WHERE id = :id")
    suspend fun loadById(id: Long): PendingActionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: PendingActionEntity): Long

    @Update
    suspend fun update(entity: PendingActionEntity)

    @Query("DELETE FROM pending_actions")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(entities: List<PendingActionEntity>)
}

class RoomPendingActionStore(
    private val database: MentorLoopDatabase,
) : PendingActionStore {
    constructor(context: Context) : this(MentorLoopDatabase.get(context))

    private val dao = database.pendingActionDao()

    override val actions: Flow<List<PendingAction>> = dao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    override suspend fun create(action: PendingAction): PendingAction {
        val id = dao.insert(action.toEntity())
        return action.copy(id = id)
    }

    override suspend fun update(action: PendingAction) {
        dao.update(action.toEntity())
    }

    override suspend fun loadAll(): List<PendingAction> = dao.loadAll().map { it.toDomain() }

    override suspend fun load(id: Long): PendingAction? = dao.loadById(id)?.toDomain()

    override suspend fun replaceAll(actions: List<PendingAction>) {
        database.withTransaction {
            dao.deleteAll()
            if (actions.isNotEmpty()) {
                dao.insertAll(actions.map { it.toEntity() })
            }
        }
    }

    override suspend fun clear() {
        dao.deleteAll()
    }
}

private fun PendingAction.toEntity(): PendingActionEntity = PendingActionEntity(
    id = id,
    toolName = toolName,
    argumentsJson = argumentsJson,
    title = title,
    summary = summary,
    changesJson = encodePendingChanges(changes),
    status = status.name,
    errorDetail = errorDetail,
    createdAt = createdAt,
    resolvedAt = resolvedAt,
    undoSnapshotJson = undoSnapshotJson,
)

private fun PendingActionEntity.toDomain(): PendingAction = PendingAction(
    id = id,
    toolName = toolName,
    argumentsJson = argumentsJson,
    title = title,
    summary = summary,
    changes = decodePendingChanges(changesJson),
    status = PendingActionStatus.entries.firstOrNull { it.name == status }
        ?: PendingActionStatus.Pending,
    errorDetail = errorDetail,
    createdAt = createdAt,
    resolvedAt = resolvedAt,
    undoSnapshotJson = undoSnapshotJson,
)

private fun encodePendingChanges(changes: List<PendingActionChange>): String =
    MiniJson.stringify(
        changes.map { change ->
            linkedMapOf(
                "label" to change.label,
                "before" to change.before,
                "after" to change.after,
            )
        },
    )

private fun decodePendingChanges(raw: String): List<PendingActionChange> {
    val parsed = runCatching { MiniJson.parse(raw) }.getOrNull() as? List<*> ?: return emptyList()
    return parsed.mapNotNull { item ->
        val map = item as? Map<*, *> ?: return@mapNotNull null
        val label = map["label"] as? String ?: return@mapNotNull null
        val after = map["after"] as? String ?: return@mapNotNull null
        PendingActionChange(
            label = label,
            before = map["before"] as? String,
            after = after,
        )
    }
}
