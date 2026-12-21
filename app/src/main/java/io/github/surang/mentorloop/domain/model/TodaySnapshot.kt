package io.github.surang.mentorloop.domain.model

data class TodaySnapshot(
    val plan: SupervisionPlan?,
    val todos: List<TodoItem>,
) {
    val completedCount: Int
        get() = todos.count { it.isCompleted }

    val openCount: Int
        get() = todos.count { !it.isCompleted }

    val totalCount: Int
        get() = todos.size
}
