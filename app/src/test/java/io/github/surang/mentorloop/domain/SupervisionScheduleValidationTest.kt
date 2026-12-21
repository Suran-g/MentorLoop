package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.domain.model.CheckinWindow
import io.github.surang.mentorloop.domain.model.QuietHours
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.supervision.ScheduleValidationError
import io.github.surang.mentorloop.domain.supervision.SupervisionScheduleValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class SupervisionScheduleValidationTest {
    @Test
    fun defaultsAreValid() {
        assertTrue(SupervisionScheduleValidator.validate(SupervisionSchedule()).isEmpty())
    }

    @Test
    fun rejectsInvalidCountAndInvalidWindows() {
        val badCount = SupervisionScheduleValidator.validate(
            SupervisionSchedule(checkinsPerDay = 0),
        )
        assertTrue(ScheduleValidationError.InvalidCount in badCount)

        val zeroLength = SupervisionScheduleValidator.validate(
            SupervisionSchedule(
                morningWindow = CheckinWindow(LocalTime.of(8, 0), LocalTime.of(8, 0)),
            ),
        )
        assertTrue(ScheduleValidationError.InvalidWindow in zeroLength)

        val reversed = SupervisionScheduleValidator.validate(
            SupervisionSchedule(
                morningWindow = CheckinWindow(LocalTime.of(9, 0), LocalTime.of(8, 0)),
            ),
        )
        assertTrue(ScheduleValidationError.InvalidWindow in reversed)
        assertTrue(ScheduleValidationError.OutsideLocalDay in reversed)
    }

    @Test
    fun rejectsWindowsShorterThanTenMinutes() {
        val errors = SupervisionScheduleValidator.validate(
            SupervisionSchedule(
                morningWindow = CheckinWindow(LocalTime.of(7, 30), LocalTime.of(7, 39)),
            ),
        )
        assertTrue(ScheduleValidationError.WindowTooShort in errors)
    }

    @Test
    fun rejectsOverlappingActiveWindows() {
        val errors = SupervisionScheduleValidator.validate(
            SupervisionSchedule(
                morningWindow = CheckinWindow(LocalTime.of(7, 30), LocalTime.of(9, 30)),
                eveningWindow = CheckinWindow(LocalTime.of(9, 0), LocalTime.of(10, 30)),
            ),
        )
        assertTrue(ScheduleValidationError.OverlappingWindows in errors)

        val midpoint = SupervisionSchedule(
            checkinsPerDay = 3,
            middayEnabled = true,
            middayWindow = CheckinWindow(LocalTime.of(7, 45), LocalTime.of(12, 45)),
            morningWindow = CheckinWindow(LocalTime.of(7, 30), LocalTime.of(9, 30)),
            eveningWindow = CheckinWindow(LocalTime.of(20, 30), LocalTime.of(22, 30)),
        )
        assertTrue(
            ScheduleValidationError.OverlappingWindows in
                SupervisionScheduleValidator.validate(midpoint),
        )
    }

    @Test
    fun rejectsQuietHoursOverlap() {
        val errors = SupervisionScheduleValidator.validate(
            SupervisionSchedule(
                quietHours = QuietHours(LocalTime.of(23, 0), LocalTime.of(8, 0)),
            ),
        )
        assertTrue(ScheduleValidationError.QuietHours in errors)
    }

    @Test
    fun ignoresDisabledMiddayWindow() {
        val schedule = SupervisionSchedule(
            checkinsPerDay = 2,
            middayEnabled = false,
            middayWindow = CheckinWindow(LocalTime.of(12, 30), LocalTime.of(12, 31)),
        )
        assertEquals(emptyList<ScheduleValidationError>(), SupervisionScheduleValidator.validate(schedule))
    }
}
