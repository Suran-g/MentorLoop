package io.github.surang.mentorloop.domain.supervision

import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import java.time.LocalTime

sealed interface PlanEditResult {
    data class Updated(val plan: SupervisionPlan) : PlanEditResult

    data class Invalid(val errors: List<PlanValidationError>) : PlanEditResult

    data object NotFound : PlanEditResult
}

/**
 * Applies a manual check-in window/intent edit to a plan, validating all check-ins together so
 * overlaps and quiet-hour violations are rejected before persistence.
 */
object SupervisionPlanEditor {
    fun edit(
        plan: SupervisionPlan,
        checkinId: Long,
        windowStart: LocalTime,
        windowEnd: LocalTime,
        intent: CheckinIntent,
        schedule: SupervisionSchedule,
        nowMillis: Long,
    ): PlanEditResult {
        val target = plan.checkins.firstOrNull { it.id == checkinId } ?: return PlanEditResult.NotFound
        val windowChanged = target.windowStart != windowStart || target.windowEnd != windowEnd
        val updatedCheckins = plan.checkins.map { checkin ->
            if (checkin.id != checkinId) {
                checkin
            } else {
                checkin.copy(
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    // Old scheduled minute is no longer valid for a new window; Ticket 10
                    // reschedules it. Intent-only edits keep any existing schedule.
                    scheduledTime = if (windowChanged) null else checkin.scheduledTime,
                    intent = intent,
                    updatedAt = nowMillis,
                )
            }
        }
        val errors = SupervisionPlanValidator.validate(
            checkins = updatedCheckins.map { checkin ->
                CheckinValidationInput(
                    windowStart = checkin.windowStart,
                    windowEnd = checkin.windowEnd,
                    scheduledTime = checkin.scheduledTime,
                    intent = checkin.intent,
                    draft = checkin.draft,
                )
            },
            schedule = schedule,
        )
        if (errors.isNotEmpty()) {
            return PlanEditResult.Invalid(errors)
        }
        val sorted = updatedCheckins.sortedWith(
            compareBy<io.github.surang.mentorloop.domain.model.SupervisionCheckin> { it.windowStart }
                .thenBy { it.windowEnd }
                .thenBy { it.id },
        )
        return PlanEditResult.Updated(
            plan.copy(
                checkins = sorted,
                updatedAt = nowMillis,
            ),
        )
    }
}
