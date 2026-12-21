package io.github.surang.mentorloop.domain.supervision

import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinWindow
import io.github.surang.mentorloop.domain.model.QuietHours
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import java.time.LocalTime

enum class PlanValidationError {
    InvalidTimeFormat,
    InvalidCount,
    InvalidWindow,
    WindowTooShort,
    OverlappingWindows,
    QuietHours,
    OutsideAllowedWindow,
    ScheduledTimeOutsideWindow,
    BlankDraft,
    CheckinNotFound,
}

data class CheckinValidationInput(
    val windowStart: LocalTime,
    val windowEnd: LocalTime,
    val scheduledTime: LocalTime? = null,
    val intent: CheckinIntent,
    val draft: String,
    val linkedTodoId: Long? = null,
)

/**
 * Pure validation rules shared by AI plan response validation, fallback safety checks, and
 * manual check-in edits. Windows must end after they start, last at least 10 minutes, not
 * overlap each other or quiet hours, and (when [allowedWindows] is supplied for generation)
 * stay inside one of the configured windows.
 */
object SupervisionPlanValidator {
    const val MIN_WINDOW_MINUTES = 10L

    fun validate(
        checkins: List<CheckinValidationInput>,
        schedule: SupervisionSchedule,
        allowedWindows: List<CheckinWindow>? = null,
    ): List<PlanValidationError> {
        val errors = mutableListOf<PlanValidationError>()
        val maxCheckins = schedule.checkinsPerDay
            .coerceIn(SupervisionSchedule.MIN_CHECKINS_PER_DAY, SupervisionSchedule.MAX_CHECKINS_PER_DAY)
        if (checkins.isEmpty() || checkins.size > maxCheckins) {
            errors += PlanValidationError.InvalidCount
        }

        checkins.forEach { checkin ->
            if (checkin.draft.isBlank()) {
                errors += PlanValidationError.BlankDraft
            }
            if (!checkin.windowEnd.isAfter(checkin.windowStart)) {
                errors += PlanValidationError.InvalidWindow
            } else {
                if (checkin.windowStart.plusMinutes(MIN_WINDOW_MINUTES).isAfter(checkin.windowEnd)) {
                    errors += PlanValidationError.WindowTooShort
                }
                if (windowIntersectsQuietHours(checkin.windowStart, checkin.windowEnd, schedule.quietHours)) {
                    errors += PlanValidationError.QuietHours
                }
                if (allowedWindows != null && allowedWindows.none { allowed ->
                        !checkin.windowStart.isBefore(allowed.start) &&
                            !checkin.windowEnd.isAfter(allowed.end)
                    }
                ) {
                    errors += PlanValidationError.OutsideAllowedWindow
                }
            }

            val scheduled = checkin.scheduledTime
            if (scheduled != null) {
                if (schedule.quietHours.contains(scheduled)) {
                    errors += PlanValidationError.QuietHours
                }
                val insideWindow = checkin.windowEnd.isAfter(checkin.windowStart) &&
                    !scheduled.isBefore(checkin.windowStart) &&
                    scheduled.isBefore(checkin.windowEnd)
                if (!insideWindow) {
                    errors += PlanValidationError.ScheduledTimeOutsideWindow
                }
            }
        }

        if (checkinsHaveOverlap(checkins)) {
            errors += PlanValidationError.OverlappingWindows
        }
        return errors.distinct()
    }

    fun windowIntersectsQuietHours(
        windowStart: LocalTime,
        windowEnd: LocalTime,
        quietHours: QuietHours,
    ): Boolean {
        if (!windowEnd.isAfter(windowStart)) return false
        val start = windowStart.toSecondOfDay()
        val end = windowEnd.toSecondOfDay()
        val quietStart = quietHours.start.toSecondOfDay()
        val quietEnd = quietHours.end.toSecondOfDay()
        if (quietStart == quietEnd) return false
        val quietSegments = if (quietStart < quietEnd) {
            listOf(quietStart to quietEnd)
        } else {
            listOf(quietStart to SECONDS_PER_DAY, 0 to quietEnd)
        }
        return quietSegments.any { (qStart, qEnd) ->
            start < qEnd && qStart < end
        }
    }

    private fun checkinsHaveOverlap(checkins: List<CheckinValidationInput>): Boolean {
        for (i in checkins.indices) {
            val a = checkins[i]
            if (!a.windowEnd.isAfter(a.windowStart)) continue
            for (j in i + 1 until checkins.size) {
                val b = checkins[j]
                if (!b.windowEnd.isAfter(b.windowStart)) continue
                if (a.windowStart.isBefore(b.windowEnd) && b.windowStart.isBefore(a.windowEnd)) {
                    return true
                }
            }
        }
        return false
    }

    private const val SECONDS_PER_DAY = 24 * 60 * 60
}
