package io.github.surang.mentorloop.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import androidx.room.withTransaction
import io.github.surang.mentorloop.domain.memory.MemoryFactRules
import io.github.surang.mentorloop.domain.model.MemoryCategory
import io.github.surang.mentorloop.domain.model.MemoryFact
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Entity(
    tableName = "memory_facts",
    indices = [Index(value = ["category", "contentKey"], unique = true)],
)
data class MemoryFactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val category: String,
    val content: String,
    val contentKey: String,
    val sourceMessageId: Long?,
    val createdAt: Long,
    val updatedAt: Long,
)

@Dao
interface MemoryFactDao {
    @Query("SELECT * FROM memory_facts ORDER BY id ASC")
    fun observeAll(): Flow<List<MemoryFactEntity>>

    @Query("SELECT * FROM memory_facts ORDER BY id ASC")
    suspend fun loadAll(): List<MemoryFactEntity>

    @Query(
        "SELECT * FROM memory_facts WHERE category = :category AND contentKey = :contentKey " +
            "LIMIT 1",
    )
    suspend fun findByKey(category: String, contentKey: String): MemoryFactEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: MemoryFactEntity): Long

    @Update
    suspend fun update(entity: MemoryFactEntity)

    @Query("DELETE FROM memory_facts WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM memory_facts")
    suspend fun clear()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(entities: List<MemoryFactEntity>)
}

class RoomMemoryFactStore(
    private val database: MentorLoopDatabase,
) : MemoryFactStore {
    constructor(context: Context) : this(MentorLoopDatabase.get(context))

    private val dao = database.memoryFactDao()

    override val facts: Flow<List<MemoryFact>> = dao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    override suspend fun loadAll(): List<MemoryFact> = dao.loadAll().map { it.toDomain() }

    override suspend fun findByKey(
        category: MemoryCategory,
        contentKey: String,
    ): MemoryFact? = dao.findByKey(category.wireName, contentKey)?.toDomain()

    override suspend fun insert(fact: MemoryFact): MemoryFact {
        val entity = fact.toEntity()
        val id = dao.insert(entity)
        return fact.copy(id = id)
    }

    override suspend fun update(fact: MemoryFact) {
        dao.update(fact.toEntity())
    }

    override suspend fun delete(id: Long) {
        dao.delete(id)
    }

    override suspend fun clear() {
        dao.clear()
    }

    override suspend fun replaceAll(facts: List<MemoryFact>) {
        database.withTransaction {
            dao.clear()
            if (facts.isNotEmpty()) {
                dao.insertAll(facts.map { it.toEntity() })
            }
        }
    }
}

private fun MemoryFact.toEntity(): MemoryFactEntity = MemoryFactEntity(
    id = id,
    category = category.wireName,
    content = content,
    contentKey = MemoryFactRules.contentKey(content),
    sourceMessageId = sourceMessageId,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

private fun MemoryFactEntity.toDomain(): MemoryFact = MemoryFact(
    id = id,
    category = MemoryCategory.fromWire(category) ?: MemoryCategory.Other,
    content = content,
    sourceMessageId = sourceMessageId,
    createdAt = createdAt,
    updatedAt = updatedAt,
)
