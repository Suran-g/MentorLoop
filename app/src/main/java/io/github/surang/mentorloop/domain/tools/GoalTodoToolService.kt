package io.github.surang.mentorloop.domain.tools

import io.github.surang.mentorloop.ai.MiniJson
import io.github.surang.mentorloop.app.AppTransactionRunner
import io.github.surang.mentorloop.data.GoalStore
import io.github.surang.mentorloop.data.PendingActionStore
import io.github.surang.mentorloop.data.TodoStore
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.PendingAction
import io.github.surang.mentorloop.domain.model.PendingActionStatus
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import io.github.surang.mentorloop.domain.model.completeTodo
import io.github.surang.mentorloop.platform.AppClock
import kotlinx.coroutines.sync.Mutex

sealed interface PendingActionResult {
    data class Applied(val action: PendingAction) : PendingActionResult

    data class Rejected(val action: PendingAction) : PendingActionResult

    data class Failed(val action: PendingAction) : PendingActionResult

    data class AlreadyResolved(val action: PendingAction) : PendingActionResult

    data object NotFound : PendingActionResult
}

/**
 * Application service for mutating tool calls. Proposals only create persisted pending/failed
 * action records. Accepting revalidates inside a transaction, applies the goal/todo change
 * through the existing stores, and atomically marks the action applied; rejecting never touches
 * goal/todo data. A mutex plus the persisted status check prevents double-apply.
 */
class GoalTodoToolService(
    private val goalStore: GoalStore,
    private val todoStore: TodoStore,
    private val pendingActionStore: PendingActionStore,
    private val clock: AppClock,
    private val transactionRunner: AppTransactionRunner,
) {
    private val decisionMutex = Mutex()

    suspend fun propose(toolName: String, rawArgumentsJson: String): PendingAction {
        val nowMillis = clock.now().toEpochMilli()
        val safeToolName = toolName.trim().take(MAX_TOOL_NAME)
        val storedArguments = rawArgumentsJson.take(MAX_STORED_ARGUMENTS)
        val action = when {
            !GoalTodoTools.isKnown(safeToolName) -> failedAction(
                toolName = safeToolName.ifEmpty { "unknown" },
                argumentsJson = storedArguments,
                message = "未知的工具：${safeToolName.ifEmpty { "unknown" }}",
                nowMillis = nowMillis,
            )

            else -> {
                val goals = goalStore.loadAll()
                val todos = todoStore.loadAll()
                val validation = GoalTodoToolValidator.validate(
                    toolName = safeToolName,
                    rawArgumentsJson = rawArgumentsJson,
                    goals = goals,
                    todos = todos,
                    now = clock.localDateTime(),
                )
                when (validation) {
                    is ToolValidationResult.Valid -> PendingAction(
                        toolName = safeToolName,
                        argumentsJson = validation.argumentsJson,
                        title = validation.title,
                        summary = validation.summary,
                        changes = validation.changes,
                        status = PendingActionStatus.Pending,
                        errorDetail = null,
                        createdAt = nowMillis,
                        resolvedAt = null,
                    )

                    is ToolValidationResult.Invalid -> failedAction(
                        toolName = safeToolName,
                        argumentsJson = storedArguments,
                        message = validation.message,
                        nowMillis = nowMillis,
                    )
                }
            }
        }
        return pendingActionStore.create(action)
    }

    suspend fun accept(actionId: Long): PendingActionResult {
        decisionMutex.lock()
        try {
            return transactionRunner.run { resolveAccept(actionId) }
        } finally {
            decisionMutex.unlock()
        }
    }

    suspend fun reject(actionId: Long): PendingActionResult {
        decisionMutex.lock()
        try {
            return transactionRunner.run { resolveReject(actionId) }
        } finally {
            decisionMutex.unlock()
        }
    }

    private suspend fun resolveAccept(actionId: Long): PendingActionResult {
        val action = pendingActionStore.load(actionId)
            ?: return PendingActionResult.NotFound
        if (action.status != PendingActionStatus.Pending) {
            return PendingActionResult.AlreadyResolved(action)
        }
        val nowMillis = clock.now().toEpochMilli()
        val now = clock.localDateTime()
        val goals = goalStore.loadAll()
        val todos = todoStore.loadAll()
        val validation = GoalTodoToolValidator.validate(
            toolName = action.toolName,
            arguments = parseStoredArguments(action.argumentsJson),
            goals = goals,
            todos = todos,
            now = now,
        )
        if (validation is ToolValidationResult.Invalid) {
            val failed = action.copy(
                status = PendingActionStatus.Failed,
                summary = validation.message,
                errorDetail = validation.message,
                resolvedAt = nowMillis,
            )
            pendingActionStore.update(failed)
            return PendingActionResult.Failed(failed)
        }
        val valid = validation as ToolValidationResult.Valid
        applyCommand(valid.command, goals, todos, nowMillis, now)
        val applied = action.copy(
            status = PendingActionStatus.Applied,
            errorDetail = null,
            resolvedAt = nowMillis,
        )
        pendingActionStore.update(applied)
        return PendingActionResult.Applied(applied)
    }

    private suspend fun resolveReject(actionId: Long): PendingActionResult {
        val action = pendingActionStore.load(actionId)
            ?: return PendingActionResult.NotFound
        if (action.status != PendingActionStatus.Pending) {
            return PendingActionResult.AlreadyResolved(action)
        }
        val rejected = action.copy(
            status = PendingActionStatus.Rejected,
            resolvedAt = clock.now().toEpochMilli(),
        )
        pendingActionStore.update(rejected)
        return PendingActionResult.Rejected(rejected)
    }

    private fun parseStoredArguments(argumentsJson: String): Map<String, Any?> {
        val parsed = runCatching { MiniJson.parse(argumentsJson) }
            .getOrNull() as? Map<*, *> ?: return emptyMap()
        return parsed.entries.mapNotNull { (key, value) ->
            (key as? String)?.let { it to value }
        }.toMap()
    }

    private suspend fun applyCommand(
        command: GoalTodoCommand,
        goals: List<Goal>,
        todos: List<Todo>,
        nowMillis: Long,
        now: java.time.LocalDateTime,
    ) {
        when (command) {
            is GoalTodoCommand.CreateGoal -> {
                goalStore.create(
                    Goal(
                        title = command.title,
                        description = command.description,
                        category = command.category,
                        deadline = command.deadline,
                        priority = command.priority,
                        status = GoalStatus.Active,
                        template = null,
                        createdAt = nowMillis,
                        updatedAt = nowMillis,
                    ),
                )
            }

            is GoalTodoCommand.UpdateGoal -> {
                val existing = goals.firstOrNull { it.id == command.goalId }
                    ?: throw IllegalStateException("Validated goal disappeared")
                val patch = command.patch
                goalStore.update(
                    existing.copy(
                        title = patch.title ?: existing.title,
                        description = patch.description ?: existing.description,
                        category = patch.category ?: existing.category,
                        deadline = patch.deadline ?: existing.deadline,
                        priority = patch.priority ?: existing.priority,
                        status = patch.status ?: existing.status,
                        updatedAt = nowMillis,
                    ),
                )
            }

            is GoalTodoCommand.ArchiveGoal -> {
                val existing = goals.firstOrNull { it.id == command.goalId }
                    ?: throw IllegalStateException("Validated goal disappeared")
                goalStore.update(
                    existing.copy(
                        status = GoalStatus.Archived,
                        updatedAt = nowMillis,
                    ),
                )
            }

            is GoalTodoCommand.CreateTodo -> {
                todoStore.create(
                    Todo(
                        goalId = command.goalId,
                        title = command.title,
                        notes = command.notes,
                        dueAt = command.dueAt,
                        recurrence = command.recurrence,
                        estimatedMinutes = command.estimatedMinutes,
                        status = TodoStatus.Open,
                        completedAt = null,
                        createdAt = nowMillis,
                        updatedAt = nowMillis,
                    ),
                )
            }

            is GoalTodoCommand.UpdateTodo -> {
                val existing = todos.firstOrNull { it.id == command.todoId }
                    ?: throw IllegalStateException("Validated todo disappeared")
                val patch = command.patch
                todoStore.update(
                    existing.copy(
                        goalId = if (patch.goalIdSpecified) patch.goalId else existing.goalId,
                        title = patch.title ?: existing.title,
                        notes = patch.notes ?: existing.notes,
                        dueAt = if (patch.dueAtSpecified) patch.dueAt else existing.dueAt,
                        recurrence = if (patch.recurrenceSpecified) {
                            patch.recurrence ?: existing.recurrence
                        } else {
                            existing.recurrence
                        },
                        estimatedMinutes = if (patch.estimatedMinutesSpecified) {
                            patch.estimatedMinutes
                        } else {
                            existing.estimatedMinutes
                        },
                        updatedAt = nowMillis,
                    ),
                )
            }

            is GoalTodoCommand.CompleteTodo -> {
                val existing = todos.firstOrNull { it.id == command.todoId }
                    ?: throw IllegalStateException("Validated todo disappeared")
                val completion = completeTodo(
                    todo = existing,
                    nowMillis = nowMillis,
                    nowLocal = now,
                )
                todoStore.update(completion.completed)
                completion.next?.let { next ->
                    todoStore.create(next)
                }
            }
        }
    }

    private fun failedAction(
        toolName: String,
        argumentsJson: String,
        message: String,
        nowMillis: Long,
    ): PendingAction {
        val known = GoalTodoTools.isKnown(toolName)
        val title = if (known) {
            "无法执行：${GoalTodoTools.displayName(toolName)}"
        } else {
            "无法执行：未知工具"
        }
        return PendingAction(
            toolName = toolName,
            argumentsJson = argumentsJson,
            title = title,
            summary = message,
            changes = emptyList(),
            status = PendingActionStatus.Failed,
            errorDetail = message,
            createdAt = nowMillis,
            resolvedAt = nowMillis,
        )
    }

    companion object {
        private const val MAX_TOOL_NAME = 80
        private const val MAX_STORED_ARGUMENTS = 4000
    }
}
