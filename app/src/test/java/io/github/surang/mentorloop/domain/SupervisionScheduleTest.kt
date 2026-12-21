package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class SupervisionScheduleTest {
    @Test
    fun defaultsMatchDocumentedDailyRhythm() {
        val schedule = SupervisionSchedule()

        assertEquals(2, schedule.checkinsPerDay)
        assertEquals(LocalTime.of(7, 30), schedule.morningWindow.start)
        assertEquals(LocalTime.of(9, 30), schedule.morningWindow.end)
        assertEquals(LocalTime.of(12, 30), schedule.middayWindow.start)
        assertEquals(LocalTime.of(14, 0), schedule.middayWindow.end)
        assertEquals(LocalTime.of(20, 30), schedule.eveningWindow.start)
        assertEquals(LocalTime.of(22, 30), schedule.eveningWindow.end)
        assertFalse(schedule.middayEnabled)
        assertEquals(LocalTime.of(23, 0), schedule.quietHours.start)
        assertEquals(LocalTime.of(7, 30), schedule.quietHours.end)
    }

    @Test
    fun defaultActiveWindowsAreMorningAndEveningOnly() {
        val schedule = SupervisionSchedule()

        assertEquals(
            listOf(schedule.morningWindow, schedule.eveningWindow),
            schedule.activeWindows(),
        )
    }

    @Test
    fun middayWindowParticipatesWhenEnabledOrThreeCheckinsRequested() {
        val withMiddayTwo = SupervisionSchedule(middayEnabled = true)
        assertEquals(
            listOf(withMiddayTwo.morningWindow, withMiddayTwo.middayWindow),
            withMiddayTwo.activeWindows(),
        )

        val withMiddayThree = SupervisionSchedule(checkinsPerDay = 3, middayEnabled = true)
        assertEquals(
            listOf(withMiddayThree.morningWindow, withMiddayThree.middayWindow, withMiddayThree.eveningWindow),
            withMiddayThree.activeWindows(),
        )

        val threeWithoutFlag = SupervisionSchedule(checkinsPerDay = 3)
        assertEquals(
            listOf(threeWithoutFlag.morningWindow, threeWithoutFlag.middayWindow, threeWithoutFlag.eveningWindow),
            threeWithoutFlag.activeWindows(),
        )

        val one = SupervisionSchedule(checkinsPerDay = 1)
        assertEquals(listOf(one.morningWindow), one.activeWindows())
    }

    @Test
    fun quietHoursCrossMidnightAndAllowExactBoundaries() {
        val quiet = SupervisionSchedule().quietHours

        assertTrue(quiet.contains(LocalTime.of(23, 0)))
        assertTrue(quiet.contains(LocalTime.of(23, 30)))
        assertTrue(quiet.contains(LocalTime.of(0, 0)))
        assertTrue(quiet.contains(LocalTime.of(7, 29)))
        assertFalse(quiet.contains(LocalTime.of(7, 30)))
        assertFalse(quiet.contains(LocalTime.of(22, 59)))
    }
}
