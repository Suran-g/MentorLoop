package io.github.surang.mentorloop.data

import io.github.surang.mentorloop.domain.model.Todo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Persistent storage for todos. Production is Room-backed; tests use an in-memory fake through
 * the container seam.
 */
interface TodoStore {
    val todos: Flow<List<Todo>>

    suspend fun create(todo: Todo): Todo

    suspend fun update(todo: Todo)

    suspend fun delete(id: Long)

    suspend fun deleteForGoal(goalId: Long)

    suspend fun loadAll(): List<Todo>

    /** Replaces every todo with [todos], preserving explicit ids for backup restore. */
    suspend fun replaceAll(todos: List<Todo>)

    suspend fun clear()
}

class InMemoryTodoStore(
    initial: List<Todo> = emptyList(),
) : TodoStore {
    private val state = MutableStateFlow(initial)
    private var nextId: Long = (initial.maxOfOrNull { it.id } ?: 0L) + 1L

    override val todos: Flow<List<Todo>> = state

    override suspend fun create(todo: Todo): Todo {
        val assigned = if (todo.id == 0L) {
            val id = nextId
            nextId += 1L
            todo.copy(id = id)
        } else {
            if (todo.id >= nextId) nextId = todo.id + 1L
            todo
        }
        state.value = state.value + assigned
        return assigned
    }

    override suspend fun update(todo: Todo) {
        state.value = state.value.map { existing ->
            if (existing.id == todo.id) todo else existing
        }
    }

    override suspend fun delete(id: Long) {
        state.value = state.value.filterNot { it.id == id }
    }

    override suspend fun deleteForGoal(goalId: Long) {
        state.value = state.value.filterNot { it.goalId == goalId }
    }

    override suspend fun loadAll(): List<Todo> = state.value

    override suspend fun replaceAll(todos: List<Todo>) {
        state.value = todos
        nextId = (todos.maxOfOrNull { it.id } ?: 0L) + 1L
    }

    override suspend fun clear() {
        state.value = emptyList()
        nextId = 1L
    }
}
