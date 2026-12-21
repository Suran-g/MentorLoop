package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinWindow
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.supervision.CheckinValidationInput
import io.github.surang.mentorloop.domain.supervision.PlanValidationError
import io.github.surang.mentorloop.domain.supervision.SupervisionPlanValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class SupervisionPlanValidationTest {
    private val schedule = SupervisionSchedule()

    private fun input(
        start: LocalTime,
        end: LocalTime,
        intent: CheckinIntent = CheckinIntent.Plan,
        draft: String = "草稿",
        scheduledTime: LocalTime? = null,
    ) = CheckinValidationInput(
        windowStart = start,
        windowEnd = end,
        scheduledTime = scheduledTime,
        intent = intent,
        draft = draft,
    )

    @Test
    fun validDefaultWindowsPass() {
        val result = SupervisionPlanValidator.validate(
            listOf(
                input(LocalTime.of(7, 30), LocalTime.of(9, 30), CheckinIntent.Plan),
                input(LocalTime.of(20, 30), LocalTime.of(22, 30), CheckinIntent.Review),
            ),
            schedule,
            allowedWindows = schedule.activeWindows(),
        )
        assertTrue(result.isEmpty())
    }

    @Test
    fun windowShorterThanTenMinutesIsRejectedAndTenMinutesIsAccepted() {
        val tooShort = SupervisionPlanValidator.validate(
            listOf(
                input(LocalTime.of(15, 0), LocalTime.of(15, 9)),
                input(LocalTime.of(20, 30), LocalTime.of(22, 30), CheckinIntent.Review),
            ),
            schedule,
        )
        assertTrue(PlanValidationError.WindowTooShort in tooShort)

        val exactlyTen = SupervisionPlanValidator.validate(
            listOf(
                input(LocalTime.of(15, 0), LocalTime.of(15, 10)),
                input(LocalTime.of(20, 30), LocalTime.of(22, 30), CheckinIntent.Review),
            ),
            schedule,
        )
        assertTrue(exactlyTen.isEmpty())
    }

    @Test
    fun overlappingWindowsAreRejectedButTouchingWindowsAreAllowed() {
        val overlap = SupervisionPlanValidator.validate(
            listOf(
                input(LocalTime.of(7, 30), LocalTime.of(9, 30)),
                input(LocalTime.of(9, 0), LocalTime.of(10, 0), CheckinIntent.Review),
            ),
            schedule,
        )
        assertTrue(PlanValidationError.OverlappingWindows in overlap)

        val touching = SupervisionPlanValidator.validate(
            listOf(
                input(LocalTime.of(7, 30), LocalTime.of(9, 30)),
                input(LocalTime.of(9, 30), LocalTime.of(10, 30), CheckinIntent.Review),
            ),
            schedule,
        )
        assertTrue(touching.isEmpty())
    }

    @Test
    fun windowsAndScheduledTimesInsideQuietHoursAreRejected() {
        val lateWindow = SupervisionPlanValidator.validate(
            listOf(
                input(LocalTime.of(22, 50), LocalTime.of(23, 20)),
                input(LocalTime.of(20, 30), LocalTime.of(22, 30), CheckinIntent.Review),
            ),
            schedule,
        )
        assertTrue(PlanValidationError.QuietHours in lateWindow)

        val earlyWindow = SupervisionPlanValidator.validate(
            listOf(
                input(LocalTime.of(7, 0), LocalTime.of(8, 0)),
                input(LocalTime.of(20, 30), LocalTime.of(22, 30), CheckinIntent.Review),
            ),
            schedule,
        )
        assertTrue(PlanValidationError.QuietHours in earlyWindow)

        val quietScheduledTime = SupervisionPlanValidator.validate(
            listOf(
                input(
                    LocalTime.of(20, 30),
                    LocalTime.of(22, 30),
                    scheduledTime = LocalTime.of(23, 15),
                ),
            ),
            schedule,
        )
        assertTrue(PlanValidationError.QuietHours in quietScheduledTime)
    }

    @Test
    fun windowEndingAtQuietBoundaryIsAccepted() {
        val result = SupervisionPlanValidator.validate(
            listOf(
                input(LocalTime.of(7, 30), LocalTime.of(9, 30), scheduledTime = LocalTime.of(8, 0)),
                input(LocalTime.of(20, 30), LocalTime.of(23, 0), CheckinIntent.Review),
            ),
            schedule,
        )
        assertTrue(result.isEmpty())
    }

    @Test
    fun scheduledTimeMustBeInsideWindow() {
        val result = SupervisionPlanValidator.validate(
            listOf(
                input(
                    LocalTime.of(7, 30),
                    LocalTime.of(9, 30),
                    scheduledTime = LocalTime.of(10, 0),
                ),
            ),
            schedule,
        )
        assertTrue(PlanValidationError.ScheduledTimeOutsideWindow in result)
    }

    @Test
    fun generatedPlanMustStayInsideAllowedWindowsAndCount() {
        val outside = SupervisionPlanValidator.validate(
            listOf(
                input(LocalTime.of(10, 0), LocalTime.of(11, 0)),
                input(LocalTime.of(20, 30), LocalTime.of(22, 30), CheckinIntent.Review),
            ),
            schedule,
            allowedWindows = schedule.activeWindows(),
        )
        assertTrue(PlanValidationError.OutsideAllowedWindow in outside)

        val tooMany = SupervisionPlanValidator.validate(
            listOf(
                input(LocalTime.of(7, 30), LocalTime.of(8, 30)),
                input(LocalTime.of(12, 30), LocalTime.of(13, 30), CheckinIntent.Progress),
                input(LocalTime.of(20, 30), LocalTime.of(21, 30), CheckinIntent.Review),
            ),
            schedule,
            allowedWindows = schedule.activeWindows(),
        )
        assertTrue(PlanValidationError.InvalidCount in tooMany)
    }

    @Test
    fun endBeforeStartAndBlankDraftAreRejected() {
        val result = SupervisionPlanValidator.validate(
            listOf(
                input(LocalTime.of(9, 30), LocalTime.of(8, 30), draft = " "),
            ),
            schedule,
        )
        assertTrue(PlanValidationError.InvalidWindow in result)
        assertTrue(PlanValidationError.BlankDraft in result)
    }

    @Test
    fun quietHoursIntersectionHandlesWrapAround() {
        val check = SupervisionPlanValidator.windowIntersectsQuietHours(
            LocalTime.of(22, 0),
            LocalTime.of(23, 1),
            schedule.quietHours,
        )
        assertTrue(check)
        assertEquals(
            false,
            SupervisionPlanValidator.windowIntersectsQuietHours(
                LocalTime.of(23, 0),
                LocalTime.of(23, 0),
                schedule.quietHours,
            ),
        )
    }
}
