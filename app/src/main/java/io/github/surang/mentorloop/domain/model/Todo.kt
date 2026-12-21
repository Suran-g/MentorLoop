package io.github.surang.mentorloop.domain.model

import java.time.LocalDateTime

enum class TodoStatus { Open, Completed }

enum class RecurrenceType { None, Daily, Weekly, Custom }

data class RecurrenceRule(
    val type: RecurrenceType = RecurrenceType.None,
    val customIntervalDays: Int = 1,
) {
    val intervalDays: Int
        get() = when (type) {
            RecurrenceType.None -> 0
            RecurrenceType.Daily -> 1
            RecurrenceType.Weekly -> 7
            RecurrenceType.Custom -> customIntervalDays.coerceAtLeast(1)
        }

    /**
     * Next occurrence due time for a completed recurring todo. The interval is applied to the
     * todo's due time when present, otherwise to the completion time.
     */
    fun nextDueAt(todo: Todo, completedAt: LocalDateTime): LocalDateTime? {
        if (type == RecurrenceType.None) return null
        val base = todo.dueAt ?: completedAt
        return base.plusDays(intervalDays.toLong())
    }
}

data class Todo(
    val id: Long = 0L,
    val goalId: Long? = null,
    val title: String,
    val notes: String = "",
    val dueAt: LocalDateTime? = null,
    val recurrence: RecurrenceRule = RecurrenceRule(),
    val estimatedMinutes: Int? = null,
    val status: TodoStatus = TodoStatus.Open,
    val completedAt: Long? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
) {
    val isCompleted: Boolean
        get() = status == TodoStatus.Completed

    fun isOverdue(now: LocalDateTime): Boolean =
        !isCompleted && dueAt != null && dueAt.isBefore(now)
}
