package io.github.surang.mentorloop.domain.supervision

import io.github.surang.mentorloop.domain.model.CheckinWindow
import io.github.surang.mentorloop.domain.model.SupervisionSchedule

enum class ScheduleValidationError {
    InvalidTimeFormat,
    InvalidCount,
    InvalidWindow,
    WindowTooShort,
    OverlappingWindows,
    QuietHours,
    OutsideLocalDay,
}

/**
 * Validates the learner's editable supervision rhythm. Only the windows that participate in the
 * current rhythm are checked, matching [SupervisionSchedule.activeWindows]. Every active window
 * must stay within the same local day, last at least ten minutes, avoid overlaps with other
 * active windows, and stay outside quiet hours.
 */
object SupervisionScheduleValidator {
    const val MIN_WINDOW_MINUTES = 10L

    fun validate(schedule: SupervisionSchedule): List<ScheduleValidationError> {
        val errors = mutableListOf<ScheduleValidationError>()
        if (
            schedule.checkinsPerDay !in
            SupervisionSchedule.MIN_CHECKINS_PER_DAY..SupervisionSchedule.MAX_CHECKINS_PER_DAY
        ) {
            errors += ScheduleValidationError.InvalidCount
        }
        val windows = schedule.activeWindows()
        windows.forEach { window ->
            if (!isStructuralValid(window)) {
                errors += ScheduleValidationError.InvalidWindow
                if (!window.end.isAfter(window.start)) {
                    errors += ScheduleValidationError.OutsideLocalDay
                }
            } else {
                if (window.durationMinutes < MIN_WINDOW_MINUTES) {
                    errors += ScheduleValidationError.WindowTooShort
                }
                if (
                    SupervisionPlanValidator.windowIntersectsQuietHours(
                        windowStart = window.start,
                        windowEnd = window.end,
                        quietHours = schedule.quietHours,
                    )
                ) {
                    errors += ScheduleValidationError.QuietHours
                }
            }
        }
        if (hasOverlap(windows)) {
            errors += ScheduleValidationError.OverlappingWindows
        }
        return errors.distinct()
    }

    private fun isStructuralValid(window: CheckinWindow): Boolean =
        window.end.isAfter(window.start)

    private fun hasOverlap(windows: List<CheckinWindow>): Boolean {
        for (i in windows.indices) {
            val a = windows[i]
            if (!isStructuralValid(a)) continue
            for (j in i + 1 until windows.size) {
                val b = windows[j]
                if (!isStructuralValid(b)) continue
                if (a.start.isBefore(b.end) && b.start.isBefore(a.end)) {
                    return true
                }
            }
        }
        return false
    }
}
