package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.domain.model.CheckinWindow
import io.github.surang.mentorloop.domain.model.QuietHours
import io.github.surang.mentorloop.domain.supervision.SupervisionTiming
import io.github.surang.mentorloop.domain.supervision.WindowRandomizer
import io.github.surang.mentorloop.platform.RandomSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class SupervisionTimingAndRandomizerTest {
    private val zone = ZoneId.of("Asia/Shanghai")

    private class FixedRandom(private val value: Int) : RandomSource {
        var lastRange: IntRange? = null
        override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
            lastRange = fromInclusive until untilExclusive
            return value
        }
    }

    @Test
    fun randomMinuteUsesFullWindowRangeAndRespectsEarliestClamp() {
        val random = FixedRandom(525)
        val window = CheckinWindow(LocalTime.of(7, 30), LocalTime.of(9, 30))
        val picked = WindowRandomizer.pickMinute(window, random)

        assertEquals(LocalTime.of(8, 45), picked)
        assertEquals(450 until 570, random.lastRange)

        val clamped = FixedRandom(490)
        assertEquals(
            LocalTime.of(8, 10),
            WindowRandomizer.pickMinute(window, clamped, earliest = LocalTime.of(8, 10)),
        )
        assertEquals(490 until 570, clamped.lastRange)
    }

    @Test
    fun randomMinuteReturnsNullWhenNoMinuteRemains() {
        val window = CheckinWindow(LocalTime.of(7, 30), LocalTime.of(9, 30))
        assertNull(WindowRandomizer.pickMinute(window, FixedRandom(0), earliest = LocalTime.of(9, 30)))
        assertNull(WindowRandomizer.pickMinute(window, FixedRandom(0), earliest = LocalTime.of(9, 45)))
    }

    @Test
    fun nextNightlyGenerationIsTodayBefore22AndTomorrowAfter22() {
        val before = LocalDateTime.of(2026, 12, 20, 21, 59)
        assertEquals(
            Instant.parse("2026-12-20T14:00:00Z"),
            SupervisionTiming.nextNightlyGenerationAt(before, zone),
        )
        val at = LocalDateTime.of(2026, 12, 20, 22, 0)
        assertEquals(
            Instant.parse("2026-12-21T14:00:00Z"),
            SupervisionTiming.nextNightlyGenerationAt(at, zone),
        )
        val after = LocalDateTime.of(2026, 12, 20, 22, 30)
        assertEquals(
            Instant.parse("2026-12-21T14:00:00Z"),
            SupervisionTiming.nextNightlyGenerationAt(after, zone),
        )
    }

    @Test
    fun minuteCeilingAdvancesWithSeconds() {
        assertEquals(
            LocalTime.of(8, 10),
            SupervisionTiming.currentMinuteCeiling(LocalDateTime.of(2026, 12, 20, 8, 10, 0)),
        )
        assertEquals(
            LocalTime.of(8, 11),
            SupervisionTiming.currentMinuteCeiling(LocalDateTime.of(2026, 12, 20, 8, 10, 30)),
        )
    }

    @Test
    fun delayedReevaluationStaysWithinThirtyMinutesAndWindow() {
        assertEquals(
            LocalTime.of(8, 40),
            SupervisionTiming.delayedReevaluationTime(
                now = LocalDateTime.of(2026, 12, 20, 8, 10),
                windowEnd = LocalTime.of(9, 0),
            ),
        )
        assertEquals(
            LocalTime.of(8, 59),
            SupervisionTiming.delayedReevaluationTime(
                now = LocalDateTime.of(2026, 12, 20, 8, 50),
                windowEnd = LocalTime.of(9, 0),
            ),
        )
        assertNull(
            SupervisionTiming.delayedReevaluationTime(
                now = LocalDateTime.of(2026, 12, 20, 8, 59),
                windowEnd = LocalTime.of(9, 0),
            ),
        )
    }

    @Test
    fun followUpWindowStaysOutsideQuietHoursAndSameDay() {
        val quiet = QuietHours(LocalTime.of(23, 0), LocalTime.of(7, 30))
        assertEquals(
            LocalTime.of(10, 15),
            SupervisionTiming.followUpWindowEnd(LocalTime.of(10, 0), quiet),
        )
        assertEquals(
            LocalTime.of(23, 0),
            SupervisionTiming.followUpWindowEnd(LocalTime.of(22, 50), quiet),
        )
        assertNull(SupervisionTiming.followUpWindowEnd(LocalTime.of(23, 10), quiet))
        assertNull(SupervisionTiming.followUpWindowEnd(LocalTime.of(23, 55), quiet))
    }
}
