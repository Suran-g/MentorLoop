package io.github.surang.mentorloop.domain.supervision

import io.github.surang.mentorloop.domain.model.QuietHours
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Pure timing helpers for the supervision scheduler: nightly plan generation calculation,
 * minute-safe clamping, delay re-evaluation points, and follow-up windows outside quiet hours.
 */
object SupervisionTiming {
    const val NIGHTLY_HOUR = 22
    const val DELAY_RECHECK_MINUTES = 30L
    const val FOLLOW_UP_DELAY_HOURS = 2L
    const val FOLLOW_UP_WINDOW_MINUTES = 15L

    fun nextNightlyGenerationAt(now: LocalDateTime, zone: ZoneId): Instant {
        val todayAtNightly = now.toLocalDate().atTime(NIGHTLY_HOUR, 0)
        val target = if (now.isBefore(todayAtNightly)) {
            todayAtNightly
        } else {
            now.toLocalDate().plusDays(1).atTime(NIGHTLY_HOUR, 0)
        }
        return target.atZone(zone).toInstant()
    }

    /** Current local minute; advances by one minute when the current time has seconds/nanos. */
    fun currentMinuteCeiling(now: LocalDateTime): LocalTime {
        val truncated = now.toLocalTime().truncatedTo(ChronoUnit.MINUTES)
        if (now.second == 0 && now.nano == 0) return truncated
        val advanced = truncated.plusMinutes(1)
        return if (advanced.isBefore(truncated)) {
            LocalTime.of(23, 59, 59)
        } else {
            advanced
        }
    }

    /**
     * Re-evaluation point while the learner is actively chatting: at most 30 minutes later,
     * clamped to the last minute inside the window. Returns null when no later minute remains.
     */
    fun delayedReevaluationTime(now: LocalDateTime, windowEnd: LocalTime): LocalTime? {
        val nowMinute = now.toLocalTime().truncatedTo(ChronoUnit.MINUTES)
        val plusDelay = nowMinute.plusMinutes(DELAY_RECHECK_MINUTES)
        val lastMinute = windowEnd.minusMinutes(1)
        val candidate = if (plusDelay.isBefore(lastMinute)) plusDelay else lastMinute
        return candidate.takeIf { it.isAfter(nowMinute) }
    }

    /**
     * Builds a short follow-up window starting now and staying outside quiet hours and within
     * the same local day. Returns null when now is in quiet hours or no clean window fits.
     */
    fun followUpWindowEnd(
        start: LocalTime,
        quietHours: QuietHours,
        maxMinutes: Long = FOLLOW_UP_WINDOW_MINUTES,
    ): LocalTime? {
        if (quietHours.contains(start)) return null
        var end = start.plusMinutes(maxMinutes)
        if (!end.isAfter(start)) return null
        val quietStart = quietHours.start
        if (quietStart.isAfter(start) && quietStart.isBefore(end)) {
            end = quietStart
        }
        if (!end.isAfter(start)) return null
        if (
            SupervisionPlanValidator.windowIntersectsQuietHours(
                windowStart = start,
                windowEnd = end,
                quietHours = quietHours,
            )
        ) {
            return null
        }
        return end
    }
}
