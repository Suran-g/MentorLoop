package io.github.surang.mentorloop.ui.goals

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.surang.mentorloop.app.AppContainer
import io.github.surang.mentorloop.domain.goals.GoalTemplates
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.GoalTemplateKind
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import io.github.surang.mentorloop.domain.model.completeTodo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Applies goal and todo mutations through the container stores. Recurrence generation and
 * template instantiation live here/domain rules so both Goals and Today share one behavior.
 */
@Stable
class GoalTodoController(
    private val container: AppContainer,
    private val scope: CoroutineScope,
) {
    var operationError by mutableStateOf(false)
        private set

    fun clearOperationError() {
        operationError = false
    }

    private fun launchGuarded(block: suspend () -> Unit) {
        operationError = false
        scope.launch {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                operationError = true
            }
        }
    }

    fun createGoal(draft: GoalEditorDraft, onCreated: (Goal) -> Unit = {}) {
        launchGuarded {
            val nowMillis = container.clock.now().toEpochMilli()
            val today = container.clock.localDate()
            val created = when (draft.template) {
                null -> container.goalStore.create(
                    Goal(
                        title = draft.title.trim(),
                        description = draft.description.trim(),
                        category = draft.category.trim().ifBlank { "学习" },
                        deadline = draft.deadline,
                        priority = draft.priority,
                        status = draft.status,
                        template = null,
                        createdAt = nowMillis,
                        updatedAt = nowMillis,
                    ),
                )

                GoalTemplateKind.ExamPrep -> {
                    val instantiation = GoalTemplates.examPrep(
                        title = draft.title,
                        description = draft.description,
                        category = draft.category,
                        examDate = draft.deadline,
                        subjects = draft.subjects,
                        dailyStudyMinutes = draft.dailyStudyMinutes ?: 45,
                        priority = draft.priority,
                        today = today,
                        nowMillis = nowMillis,
                    )
                    val savedGoal = container.goalStore.create(
                        instantiation.goal.copy(status = draft.status),
                    )
                    instantiation.todos.forEach { todo ->
                        container.todoStore.create(todo.copy(goalId = savedGoal.id))
                    }
                    savedGoal
                }

                GoalTemplateKind.DailySelfStudy -> {
                    val instantiation = GoalTemplates.dailySelfStudy(
                        title = draft.title,
                        description = draft.description,
                        category = draft.category,
                        deadline = draft.deadline,
                        dailyStudyMinutes = draft.dailyStudyMinutes ?: 30,
                        priority = draft.priority,
                        today = today,
                        nowMillis = nowMillis,
                    )
                    val savedGoal = container.goalStore.create(
                        instantiation.goal.copy(status = draft.status),
                    )
                    instantiation.todos.forEach { todo ->
                        container.todoStore.create(todo.copy(goalId = savedGoal.id))
                    }
                    savedGoal
                }
            }
            onCreated(created)
        }
    }

    fun updateGoal(goalId: Long, draft: GoalEditorDraft) {
        launchGuarded {
            val existing = container.goalStore.goals.first()
                .firstOrNull { it.id == goalId } ?: return@launchGuarded
            val updated = existing.copy(
                title = draft.title.trim(),
                description = draft.description.trim(),
                category = draft.category.trim().ifBlank { "学习" },
                deadline = draft.deadline,
                priority = draft.priority,
                status = draft.status,
                subjects = draft.subjects,
                dailyStudyMinutes = draft.dailyStudyMinutes,
                updatedAt = container.clock.now().toEpochMilli(),
            )
            container.goalStore.update(updated)
        }
    }

    fun setGoalStatus(goalId: Long, status: GoalStatus) {
        launchGuarded {
            val existing = container.goalStore.goals.first()
                .firstOrNull { it.id == goalId } ?: return@launchGuarded
            container.goalStore.update(
                existing.copy(
                    status = status,
                    updatedAt = container.clock.now().toEpochMilli(),
                ),
            )
        }
    }

    fun deleteGoal(goalId: Long) {
        launchGuarded {
            container.todoStore.deleteForGoal(goalId)
            container.goalStore.delete(goalId)
        }
    }

    fun createTodo(draft: TodoEditorDraft, onCreated: (Todo) -> Unit = {}) {
        launchGuarded {
            val nowMillis = container.clock.now().toEpochMilli()
            val created = container.todoStore.create(
                Todo(
                    goalId = draft.goalId,
                    title = draft.title.trim(),
                    notes = draft.notes.trim(),
                    dueAt = draft.dueAt,
                    recurrence = draft.recurrence,
                    estimatedMinutes = draft.estimatedMinutes,
                    status = TodoStatus.Open,
                    completedAt = null,
                    createdAt = nowMillis,
                    updatedAt = nowMillis,
                ),
            )
            onCreated(created)
        }
    }

    fun updateTodo(todoId: Long, draft: TodoEditorDraft) {
        launchGuarded {
            val existing = container.todoStore.todos.first()
                .firstOrNull { it.id == todoId } ?: return@launchGuarded
            container.todoStore.update(
                existing.copy(
                    goalId = draft.goalId,
                    title = draft.title.trim(),
                    notes = draft.notes.trim(),
                    dueAt = draft.dueAt,
                    recurrence = draft.recurrence,
                    estimatedMinutes = draft.estimatedMinutes,
                    updatedAt = container.clock.now().toEpochMilli(),
                ),
            )
        }
    }

    fun deleteTodo(todoId: Long) {
        launchGuarded {
            container.todoStore.delete(todoId)
        }
    }

    fun toggleTodo(todoId: Long) {
        launchGuarded {
            val existing = container.todoStore.todos.first()
                .firstOrNull { it.id == todoId } ?: return@launchGuarded
            val nowMillis = container.clock.now().toEpochMilli()
            if (existing.isCompleted) {
                container.todoStore.update(
                    existing.copy(
                        status = TodoStatus.Open,
                        completedAt = null,
                        updatedAt = nowMillis,
                    ),
                )
            } else {
                val completion = completeTodo(
                    todo = existing,
                    nowMillis = nowMillis,
                    nowLocal = container.clock.localDateTime(),
                )
                container.todoStore.update(completion.completed)
                completion.next?.let { next ->
                    container.todoStore.create(next)
                }
            }
        }
    }
}
