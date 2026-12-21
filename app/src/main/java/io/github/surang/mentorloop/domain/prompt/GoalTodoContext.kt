package io.github.surang.mentorloop.domain.prompt

import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.goalProgress
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * A point-in-time view of the learner's active goals and open todos, grouped for prompt use.
 * Archived/completed goals and completed todos are intentionally excluded from the active
 * snapshot; open todos linked to inactive goals are also omitted because those goals are no
 * longer active plans.
 */
data class GoalTodoSnapshot(
    val today: LocalDate,
    val upcomingHorizonDays: Int,
    val activeGoals: List<GoalContextItem>,
    val overdueTodos: List<TodoContextItem>,
    val todayTodos: List<TodoContextItem>,
    val upcomingTodos: List<TodoContextItem>,
    val laterTodos: List<TodoContextItem>,
    val unscheduledTodos: List<TodoContextItem>,
) {
    val hasGoals: Boolean
        get() = activeGoals.isNotEmpty()

    val hasTodos: Boolean
        get() = overdueTodos.isNotEmpty() ||
            todayTodos.isNotEmpty() ||
            upcomingTodos.isNotEmpty() ||
            laterTodos.isNotEmpty() ||
            unscheduledTodos.isNotEmpty()

    val isEmpty: Boolean
        get() = !hasGoals && !hasTodos
}

data class GoalContextItem(
    val goal: Goal,
    val completedTodoCount: Int,
    val totalTodoCount: Int,
)

data class TodoContextItem(
    val todo: Todo,
    val goalTitle: String? = null,
)

/**
 * Pure snapshot builder shared by chat context assembly and future callers such as supervision
 * plan generation. An open todo is "overdue" when its exact due timestamp is before [now]
 * (matching the domain/UI overdue rule), "today" when due later today, "upcoming" when due
 * within the next [upcomingHorizonDays] calendar days, "later" beyond that horizon, and
 * "unscheduled" when it has no due time.
 */
object GoalTodoSnapshotBuilder {
    const val DEFAULT_UPCOMING_HORIZON_DAYS = 7

    fun build(
        goals: List<Goal>,
        todos: List<Todo>,
        now: LocalDateTime,
        upcomingHorizonDays: Int = DEFAULT_UPCOMING_HORIZON_DAYS,
    ): GoalTodoSnapshot {
        val horizonDays = upcomingHorizonDays.coerceAtLeast(0)
        val today = now.toLocalDate()
        val horizonEnd = today.plusDays(horizonDays.toLong())

        val activeGoals = goals
            .filter { it.status == GoalStatus.Active }
            .sortedWith(
                compareBy<Goal> { it.priority.ordinal }
                    .thenBy { it.deadline }
                    .thenBy { it.id },
            )
            .map { goal ->
                val progress = goalProgress(todos, goal.id)
                GoalContextItem(
                    goal = goal,
                    completedTodoCount = progress.completedCount,
                    totalTodoCount = progress.totalCount,
                )
            }
        val activeGoalIds = activeGoals.map { it.goal.id }.toSet()
        val goalTitles = goals.associate { it.id to it.title }

        val overdue = mutableListOf<TodoContextItem>()
        val dueToday = mutableListOf<TodoContextItem>()
        val upcoming = mutableListOf<TodoContextItem>()
        val later = mutableListOf<TodoContextItem>()
        val unscheduled = mutableListOf<TodoContextItem>()

        todos.asSequence()
            .filter { !it.isCompleted }
            .filter { it.goalId == null || it.goalId in activeGoalIds }
            .map { todo ->
                TodoContextItem(
                    todo = todo,
                    goalTitle = todo.goalId?.let(goalTitles::get),
                )
            }
            .forEach { item ->
                val dueAt = item.todo.dueAt
                val dueDate = dueAt?.toLocalDate()
                when {
                    dueAt == null -> unscheduled += item
                    item.todo.isOverdue(now) -> overdue += item
                    dueDate == today -> dueToday += item
                    dueDate != null && dueDate > today && !dueDate.isAfter(horizonEnd) ->
                        upcoming += item
                    else -> later += item
                }
            }

        return GoalTodoSnapshot(
            today = today,
            upcomingHorizonDays = horizonDays,
            activeGoals = activeGoals,
            overdueTodos = overdue.sortedByDueAt(),
            todayTodos = dueToday.sortedByDueAt(),
            upcomingTodos = upcoming.sortedByDueAt(),
            laterTodos = later.sortedByDueAt(),
            unscheduledTodos = unscheduled.sortedWith(
                compareBy<TodoContextItem> { it.todo.title }.thenBy { it.todo.id },
            ),
        )
    }

    private fun List<TodoContextItem>.sortedByDueAt(): List<TodoContextItem> =
        sortedWith(compareBy<TodoContextItem> { it.todo.dueAt }.thenBy { it.todo.id })
}
