package io.github.surang.mentorloop.data

import io.github.surang.mentorloop.domain.model.PendingAction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Persistent storage for pending/confirmed/rejected/failed mutating tool calls. Production uses
 * Room; tests use the in-memory implementation, optionally shared across container recreation.
 */
interface PendingActionStore {
    val actions: Flow<List<PendingAction>>

    suspend fun create(action: PendingAction): PendingAction

    suspend fun update(action: PendingAction)

    suspend fun loadAll(): List<PendingAction>

    suspend fun load(id: Long): PendingAction?

    /** Replaces every pending action with [actions], preserving explicit ids for backup restore. */
    suspend fun replaceAll(actions: List<PendingAction>)

    suspend fun clear()
}

class InMemoryPendingActionStore(
    initial: List<PendingAction> = emptyList(),
) : PendingActionStore {
    private val state = MutableStateFlow(initial)
    private var nextId: Long = (initial.maxOfOrNull { it.id } ?: 0L) + 1L

    override val actions: Flow<List<PendingAction>> = state

    override suspend fun create(action: PendingAction): PendingAction {
        val assigned = if (action.id == 0L) {
            val id = nextId
            nextId += 1L
            action.copy(id = id)
        } else {
            if (action.id >= nextId) nextId = action.id + 1L
            action
        }
        state.value = state.value + assigned
        return assigned
    }

    override suspend fun update(action: PendingAction) {
        state.value = state.value.map { existing ->
            if (existing.id == action.id) action else existing
        }
    }

    override suspend fun loadAll(): List<PendingAction> = state.value

    override suspend fun load(id: Long): PendingAction? = state.value.firstOrNull { it.id == id }

    override suspend fun replaceAll(actions: List<PendingAction>) {
        state.value = actions
        nextId = (actions.maxOfOrNull { it.id } ?: 0L) + 1L
    }

    override suspend fun clear() {
        state.value = emptyList()
        nextId = 1L
    }
}
