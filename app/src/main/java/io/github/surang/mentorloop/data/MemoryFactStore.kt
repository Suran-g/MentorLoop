package io.github.surang.mentorloop.data

import io.github.surang.mentorloop.domain.memory.MemoryContentValidation
import io.github.surang.mentorloop.domain.memory.MemoryFactRules
import io.github.surang.mentorloop.domain.model.MemoryCategory
import io.github.surang.mentorloop.domain.model.MemoryFact
import io.github.surang.mentorloop.domain.model.MemoryFactInput
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

data class MemoryFactUpsert(
    val fact: MemoryFact,
    val created: Boolean,
    val previousContent: String? = null,
)

/**
 * Persistent storage for structured memory facts. Production uses Room; tests use the
 * in-memory fake through the container seam, optionally shared across recreation.
 *
 * Upserts deduplicate by category plus normalized content key: an existing fact is updated
 * (preserving id/createdAt) instead of accumulating duplicates.
 */
interface MemoryFactStore {
    val facts: Flow<List<MemoryFact>>

    suspend fun loadAll(): List<MemoryFact>

    suspend fun findByKey(category: MemoryCategory, contentKey: String): MemoryFact?

    suspend fun insert(fact: MemoryFact): MemoryFact

    suspend fun update(fact: MemoryFact)

    suspend fun delete(id: Long)

    suspend fun clear()

    /** Replaces every fact with [facts], preserving explicit ids for backup restore. */
    suspend fun replaceAll(facts: List<MemoryFact>)

    suspend fun upsert(
        input: MemoryFactInput,
        sourceMessageId: Long?,
        nowMillis: Long,
    ): MemoryFactUpsert {
        val normalized = when (val validation = MemoryFactRules.validateContent(input.content)) {
            is MemoryContentValidation.Valid -> validation.normalized
            is MemoryContentValidation.Invalid ->
                throw IllegalArgumentException(validation.message)
        }
        val key = MemoryFactRules.contentKey(normalized)
        val existing = findByKey(input.category, key)
        return if (existing == null) {
            val created = insert(
                MemoryFact(
                    category = input.category,
                    content = normalized,
                    sourceMessageId = sourceMessageId,
                    createdAt = nowMillis,
                    updatedAt = nowMillis,
                ),
            )
            MemoryFactUpsert(fact = created, created = true)
        } else {
            val updated = existing.copy(
                content = normalized,
                sourceMessageId = sourceMessageId ?: existing.sourceMessageId,
                updatedAt = nowMillis,
            )
            update(updated)
            MemoryFactUpsert(
                fact = updated,
                created = false,
                previousContent = existing.content,
            )
        }
    }
}

class InMemoryMemoryFactStore(
    initial: List<MemoryFact> = emptyList(),
) : MemoryFactStore {
    private val state = MutableStateFlow(initial)
    private var nextId: Long = (initial.maxOfOrNull { it.id } ?: 0L) + 1L

    override val facts: Flow<List<MemoryFact>> = state

    override suspend fun loadAll(): List<MemoryFact> = state.value

    override suspend fun findByKey(
        category: MemoryCategory,
        contentKey: String,
    ): MemoryFact? = state.value.firstOrNull { fact ->
        fact.category == category &&
            MemoryFactRules.contentKey(MemoryFactRules.normalizeContent(fact.content) ?: fact.content) ==
            contentKey
    }

    override suspend fun insert(fact: MemoryFact): MemoryFact {
        val assigned = if (fact.id == 0L) {
            val id = nextId
            nextId += 1L
            fact.copy(id = id)
        } else {
            if (fact.id >= nextId) nextId = fact.id + 1L
            fact
        }
        state.value = state.value + assigned
        return assigned
    }

    override suspend fun update(fact: MemoryFact) {
        state.value = state.value.map { existing ->
            if (existing.id == fact.id) fact else existing
        }
    }

    override suspend fun delete(id: Long) {
        state.value = state.value.filterNot { it.id == id }
    }

    override suspend fun clear() {
        state.value = emptyList()
        nextId = 1L
    }

    override suspend fun replaceAll(facts: List<MemoryFact>) {
        state.value = facts
        nextId = (facts.maxOfOrNull { it.id } ?: 0L) + 1L
    }
}
