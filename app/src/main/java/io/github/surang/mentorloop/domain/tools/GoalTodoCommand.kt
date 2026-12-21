package io.github.surang.mentorloop.domain.tools

import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.RecurrenceRule
import io.github.surang.mentorloop.domain.model.RecurrenceType
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class GoalPatch(
    val title: String? = null,
    val description: String? = null,
    val category: String? = null,
    val deadline: LocalDate? = null,
    val priority: GoalPriority? = null,
    val status: GoalStatus? = null,
) {
    fun isEmpty(): Boolean =
        title == null && description == null && category == null &&
            deadline == null && priority == null && status == null
}

data class TodoPatch(
    val goalIdSpecified: Boolean = false,
    val goalId: Long? = null,
    val title: String? = null,
    val notes: String? = null,
    val dueAtSpecified: Boolean = false,
    val dueAt: LocalDateTime? = null,
    val recurrenceSpecified: Boolean = false,
    val recurrence: RecurrenceRule? = null,
    val estimatedMinutesSpecified: Boolean = false,
    val estimatedMinutes: Int? = null,
) {
    fun isEmpty(): Boolean =
        !goalIdSpecified && title == null && notes == null &&
            !dueAtSpecified && !recurrenceSpecified && !estimatedMinutesSpecified
}

sealed interface GoalTodoCommand {
    val toolName: String

    fun toArgumentMap(): Map<String, Any?>

    data class CreateGoal(
        val title: String,
        val description: String,
        val category: String,
        val deadline: LocalDate,
        val priority: GoalPriority,
    ) : GoalTodoCommand {
        override val toolName: String = GoalTodoTools.CREATE_GOAL

        override fun toArgumentMap(): Map<String, Any?> = linkedMapOf(
            "title" to title,
            "description" to description,
            "category" to category,
            "deadline" to deadline.toString(),
            "priority" to priority.apiValue(),
        )
    }

    data class UpdateGoal(
        val goalId: Long,
        val patch: GoalPatch,
    ) : GoalTodoCommand {
        override val toolName: String = GoalTodoTools.UPDATE_GOAL

        override fun toArgumentMap(): Map<String, Any?> = linkedMapOf<String, Any?>(
            "goalId" to goalId,
        ).apply {
            patch.title?.let { put("title", it) }
            patch.description?.let { put("description", it) }
            patch.category?.let { put("category", it) }
            patch.deadline?.let { put("deadline", it.toString()) }
            patch.priority?.let { put("priority", it.apiValue()) }
            patch.status?.let { put("status", it.apiValue()) }
        }
    }

    data class ArchiveGoal(
        val goalId: Long,
    ) : GoalTodoCommand {
        override val toolName: String = GoalTodoTools.ARCHIVE_GOAL

        override fun toArgumentMap(): Map<String, Any?> = mapOf("goalId" to goalId)
    }

    data class CreateTodo(
        val goalId: Long?,
        val title: String,
        val notes: String,
        val dueAt: LocalDateTime?,
        val recurrence: RecurrenceRule,
        val estimatedMinutes: Int?,
    ) : GoalTodoCommand {
        override val toolName: String = GoalTodoTools.CREATE_TODO

        override fun toArgumentMap(): Map<String, Any?> = linkedMapOf<String, Any?>(
            "title" to title,
            "notes" to notes,
            "recurrence" to recurrence.type.apiValue(),
        ).apply {
            goalId?.let { put("goalId", it) }
            dueAt?.let { put("dueAt", it.format(OUTPUT_DATE_TIME)) }
            if (recurrence.type == RecurrenceType.Custom) {
                put("customIntervalDays", recurrence.customIntervalDays)
            }
            estimatedMinutes?.let { put("estimatedMinutes", it) }
        }
    }

    data class UpdateTodo(
        val todoId: Long,
        val patch: TodoPatch,
    ) : GoalTodoCommand {
        override val toolName: String = GoalTodoTools.UPDATE_TODO

        override fun toArgumentMap(): Map<String, Any?> = linkedMapOf<String, Any?>(
            "todoId" to todoId,
        ).apply {
            if (patch.goalIdSpecified) put("goalId", patch.goalId)
            patch.title?.let { put("title", it) }
            patch.notes?.let { put("notes", it) }
            if (patch.dueAtSpecified) put("dueAt", patch.dueAt?.format(OUTPUT_DATE_TIME))
            if (patch.recurrenceSpecified) {
                val rule = requireNotNull(patch.recurrence)
                put("recurrence", rule.type.apiValue())
                if (rule.type == RecurrenceType.Custom) {
                    put("customIntervalDays", rule.customIntervalDays)
                }
            }
            if (patch.estimatedMinutesSpecified) {
                put("estimatedMinutes", patch.estimatedMinutes)
            }
        }
    }

    data class CompleteTodo(
        val todoId: Long,
    ) : GoalTodoCommand {
        override val toolName: String = GoalTodoTools.COMPLETE_TODO

        override fun toArgumentMap(): Map<String, Any?> = mapOf("todoId" to todoId)
    }
}

internal val OUTPUT_DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

internal fun GoalPriority.apiValue(): String = when (this) {
    GoalPriority.High -> "high"
    GoalPriority.Medium -> "medium"
    GoalPriority.Low -> "low"
}

internal fun GoalStatus.apiValue(): String = when (this) {
    GoalStatus.Active -> "active"
    GoalStatus.Completed -> "completed"
    GoalStatus.Archived -> "archived"
}

internal fun RecurrenceType.apiValue(): String = when (this) {
    RecurrenceType.None -> "none"
    RecurrenceType.Daily -> "daily"
    RecurrenceType.Weekly -> "weekly"
    RecurrenceType.Custom -> "custom"
}
