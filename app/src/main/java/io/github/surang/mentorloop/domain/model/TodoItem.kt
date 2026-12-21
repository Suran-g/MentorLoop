package io.github.surang.mentorloop.domain.model

import java.time.LocalDateTime

data class TodoItem(
    val id: Long,
    val title: String,
    val goalTitle: String? = null,
    val dueAt: LocalDateTime? = null,
    val estimatedMinutes: Int? = null,
    val isCompleted: Boolean = false,
)
