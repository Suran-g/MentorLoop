package io.github.surang.mentorloop.domain.model

import java.time.LocalDate
import java.time.LocalTime

enum class CheckinIntent { Plan, Progress, Review, FollowUp }

enum class CheckinStatus { Planned, Scheduled, Sent, Skipped, Delayed, Cancelled }

enum class PlanSource { Ai, Fallback }

enum class PlanStatus { Active, Superseded, Cancelled }

/**
 * One planned mentor check-in. [scheduledTime] stays null until the scheduler picks a random
 * minute inside the window. A check-in may explicitly link a todo; when that todo is completed
 * the scheduler skips delivery. Follow-up check-ins are marked with [isFollowUp] so the daily cap
 * of three check-ins plus one follow-up can be enforced.
 */
data class SupervisionCheckin(
    val id: Long = 0L,
    val windowStart: LocalTime,
    val windowEnd: LocalTime,
    val scheduledTime: LocalTime? = null,
    val intent: CheckinIntent,
    val draft: String,
    val status: CheckinStatus = CheckinStatus.Planned,
    val linkedTodoId: Long? = null,
    val skipReason: String? = null,
    val sentMessageId: Long? = null,
    val isFollowUp: Boolean = false,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

/**
 * A daily supervision plan. At most one active plan exists per local [date].
 */
data class SupervisionPlan(
    val id: Long = 0L,
    val date: LocalDate,
    val generatedAt: Long,
    val source: PlanSource,
    val status: PlanStatus = PlanStatus.Active,
    val checkins: List<SupervisionCheckin>,
    val createdAt: Long = generatedAt,
    val updatedAt: Long = generatedAt,
)
