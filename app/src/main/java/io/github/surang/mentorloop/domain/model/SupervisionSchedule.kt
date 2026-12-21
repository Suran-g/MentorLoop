package io.github.surang.mentorloop.domain.model

import java.time.LocalTime

/**
 * A local-time check-in window. Windows are always within a single local day and must end
 * after they start.
 */
data class CheckinWindow(
    val start: LocalTime,
    val end: LocalTime,
) {
    val durationMinutes: Long
        get() = java.time.Duration.between(start, end).toMinutes().coerceAtLeast(0)
}

/**
 * Daily quiet hours. When [start] is after [end] the quiet period crosses midnight.
 */
data class QuietHours(
    val start: LocalTime,
    val end: LocalTime,
) {
    fun contains(time: LocalTime): Boolean {
        val t = time.toSecondOfDay()
        val s = start.toSecondOfDay()
        val e = end.toSecondOfDay()
        if (s == e) return false
        return if (s < e) {
            t >= s && t < e
        } else {
            t >= s || t < e
        }
    }
}

/**
 * The learner's daily supervision rhythm used for plan generation and validation. [paused]
 * suppresses plan generation and proactive delivery while keeping the current plan visible.
 */
data class SupervisionSchedule(
    val checkinsPerDay: Int = DEFAULT_CHECKINS_PER_DAY,
    val morningWindow: CheckinWindow = DEFAULT_MORNING_WINDOW,
    val middayWindow: CheckinWindow = DEFAULT_MIDDAY_WINDOW,
    val eveningWindow: CheckinWindow = DEFAULT_EVENING_WINDOW,
    val middayEnabled: Boolean = false,
    val quietHours: QuietHours = DEFAULT_QUIET_HOURS,
    val paused: Boolean = false,
) {
    /**
     * Windows available for plan generation, ordered by time of day. The default two-check-in
     * rhythm is morning + evening; the optional midday window only participates when enabled
     * (or when a three-check-in rhythm explicitly requires it).
     */
    fun activeWindows(): List<CheckinWindow> {
        val count = checkinsPerDay.coerceIn(MIN_CHECKINS_PER_DAY, MAX_CHECKINS_PER_DAY)
        val ordered = buildList {
            add(morningWindow)
            if (middayEnabled || count >= MAX_CHECKINS_PER_DAY) {
                add(middayWindow)
            }
            add(eveningWindow)
        }
        return ordered.take(count)
    }

    companion object {
        const val MIN_CHECKINS_PER_DAY = 1
        const val MAX_CHECKINS_PER_DAY = 3
        const val DEFAULT_CHECKINS_PER_DAY = 2

        val DEFAULT_MORNING_WINDOW = CheckinWindow(
            start = LocalTime.of(7, 30),
            end = LocalTime.of(9, 30),
        )
        val DEFAULT_MIDDAY_WINDOW = CheckinWindow(
            start = LocalTime.of(12, 30),
            end = LocalTime.of(14, 0),
        )
        val DEFAULT_EVENING_WINDOW = CheckinWindow(
            start = LocalTime.of(20, 30),
            end = LocalTime.of(22, 30),
        )
        val DEFAULT_QUIET_HOURS = QuietHours(
            start = LocalTime.of(23, 0),
            end = LocalTime.of(7, 30),
        )
    }
}
