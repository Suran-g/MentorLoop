package io.github.surang.mentorloop.domain.model

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Pure domain rules for goal/todo progress, streaks, and Today selection.
 */
data class TodoCompletion(
    val completed: Todo,
    val next: Todo?,
)

fun completeTodo(todo: Todo, nowMillis: Long, nowLocal: LocalDateTime): TodoCompletion {
    val completed = todo.copy(
        status = TodoStatus.Completed,
        completedAt = nowMillis,
        updatedAt = nowMillis,
    )
    val nextDueAt = todo.recurrence.nextDueAt(todo, nowLocal)
    val next = nextDueAt?.let { dueAt ->
        todo.copy(
            id = 0L,
            dueAt = dueAt,
            status = TodoStatus.Open,
            completedAt = null,
            createdAt = nowMillis,
            updatedAt = nowMillis,
        )
    }
    return TodoCompletion(completed = completed, next = next)
}

data class GoalProgress(
    val completedCount: Int,
    val totalCount: Int,
) {
    val completionRate: Float
        get() = if (totalCount == 0) 0f else completedCount.toFloat() / totalCount
}

fun goalTodos(todos: List<Todo>, goalId: Long): List<Todo> =
    todos.filter { it.goalId == goalId }

fun goalProgress(todos: List<Todo>, goalId: Long): GoalProgress {
    val linked = goalTodos(todos, goalId)
    return GoalProgress(
        completedCount = linked.count { it.isCompleted },
        totalCount = linked.size,
    )
}

/**
 * Consecutive days with at least one completed linked todo. If today has no completion yet, a
 * streak ending yesterday still counts.
 */
fun goalStreakDays(
    todos: List<Todo>,
    goalId: Long,
    today: LocalDate,
    zone: ZoneId,
): Int {
    val completedDates = todos.asSequence()
        .filter { it.goalId == goalId && it.isCompleted && it.completedAt != null }
        .map { Instant.ofEpochMilli(it.completedAt!!).atZone(zone).toLocalDate() }
        .toSet()
    if (completedDates.isEmpty()) return 0
    var cursor = if (today in completedDates) today else today.minusDays(1)
    var streak = 0
    while (cursor in completedDates) {
        streak += 1
        cursor = cursor.minusDays(1)
    }
    return streak
}

/**
 * Today includes todos due today, open overdue todos, and todos completed today (so completing
 * an overdue item keeps it visible as done for the day).
 */
fun todayTodos(todos: List<Todo>, now: LocalDateTime, zone: ZoneId): List<Todo> {
    val today = now.toLocalDate()
    return todos.filter { todo ->
        val dueToday = todo.dueAt?.toLocalDate() == today
        val completedToday = todo.isCompleted && todo.completedAt?.let { millis ->
            Instant.ofEpochMilli(millis).atZone(zone).toLocalDate() == today
        } == true
        dueToday || todo.isOverdue(now) || completedToday
    }
}
