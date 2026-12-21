package io.github.surang.mentorloop.data

import io.github.surang.mentorloop.domain.model.Goal
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Persistent storage for goals. Production is Room-backed; tests use an in-memory fake through
 * the container seam, optionally shared across container recreation to simulate restarts.
 */
interface GoalStore {
    val goals: Flow<List<Goal>>

    suspend fun create(goal: Goal): Goal

    suspend fun update(goal: Goal)

    suspend fun delete(id: Long)

    suspend fun loadAll(): List<Goal>

    /** Replaces every goal with [goals], preserving explicit ids for backup restore. */
    suspend fun replaceAll(goals: List<Goal>)

    suspend fun clear()
}

class InMemoryGoalStore(
    initial: List<Goal> = emptyList(),
) : GoalStore {
    private val state = MutableStateFlow(initial)
    private var nextId: Long = (initial.maxOfOrNull { it.id } ?: 0L) + 1L

    override val goals: Flow<List<Goal>> = state

    override suspend fun create(goal: Goal): Goal {
        val assigned = if (goal.id == 0L) {
            val id = nextId
            nextId += 1L
            goal.copy(id = id)
        } else {
            if (goal.id >= nextId) nextId = goal.id + 1L
            goal
        }
        state.value = state.value + assigned
        return assigned
    }

    override suspend fun update(goal: Goal) {
        state.value = state.value.map { existing ->
            if (existing.id == goal.id) goal else existing
        }
    }

    override suspend fun delete(id: Long) {
        state.value = state.value.filterNot { it.id == id }
    }

    override suspend fun loadAll(): List<Goal> = state.value

    override suspend fun replaceAll(goals: List<Goal>) {
        state.value = goals
        nextId = (goals.maxOfOrNull { it.id } ?: 0L) + 1L
    }

    override suspend fun clear() {
        state.value = emptyList()
        nextId = 1L
    }
}
