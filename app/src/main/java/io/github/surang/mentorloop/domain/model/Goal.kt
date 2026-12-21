package io.github.surang.mentorloop.domain.model

import java.time.LocalDate

enum class GoalPriority { High, Medium, Low }

enum class GoalStatus { Active, Completed, Archived }

enum class GoalTemplateKind { ExamPrep, DailySelfStudy }

/**
 * A learning goal. Template-created goals carry optional study-plan fields (subjects and daily
 * minutes) but remain ordinary editable goals stored alongside blank ones.
 */
data class Goal(
    val id: Long = 0L,
    val title: String,
    val description: String = "",
    val category: String = "",
    val deadline: LocalDate,
    val priority: GoalPriority = GoalPriority.Medium,
    val status: GoalStatus = GoalStatus.Active,
    val template: GoalTemplateKind? = null,
    val subjects: List<String> = emptyList(),
    val dailyStudyMinutes: Int? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)
