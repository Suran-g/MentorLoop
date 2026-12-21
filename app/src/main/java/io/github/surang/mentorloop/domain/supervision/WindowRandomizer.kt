package io.github.surang.mentorloop.domain.supervision

import io.github.surang.mentorloop.domain.model.CheckinWindow
import io.github.surang.mentorloop.platform.RandomSource
import java.time.LocalTime

/**
 * Picks a uniformly random minute inside a check-in window. The window end is exclusive; for a
 * window that is already partially in the past, [earliest] clamps the lower bound so the chosen
 * minute never lands before the caller's current minute. Returns null when no valid minute
 * remains inside the window.
 */
object WindowRandomizer {
    fun pickMinute(
        window: CheckinWindow,
        random: RandomSource,
        earliest: LocalTime? = null,
    ): LocalTime? {
        val startMinute = window.start.toMinuteOfDay()
        val endMinute = window.end.toMinuteOfDay()
        val lowerMinute = maxOf(startMinute, earliest?.toMinuteOfDay() ?: startMinute)
        if (endMinute <= lowerMinute) return null
        val chosen = random.nextInt(lowerMinute, endMinute)
        return LocalTime.of(chosen / MINUTES_PER_HOUR, chosen % MINUTES_PER_HOUR)
    }

    private fun LocalTime.toMinuteOfDay(): Int = hour * MINUTES_PER_HOUR + minute

    private const val MINUTES_PER_HOUR = 60
}
