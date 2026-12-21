package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.supervision.FallbackPlanFactory
import io.github.surang.mentorloop.domain.supervision.PlanEditResult
import io.github.surang.mentorloop.domain.supervision.PlanValidationError
import io.github.surang.mentorloop.domain.supervision.SupervisionPlanEditor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class SupervisionPlanEditorTest {
    private val schedule = SupervisionSchedule()
    private val plan = FallbackPlanFactory.create(
        targetDate = LocalDate.of(2026, 12, 20),
        schedule = schedule,
        nowMillis = 100L,
    ).let { base ->
        base.copy(
            id = 1L,
            checkins = base.checkins.mapIndexed { index, checkin ->
                checkin.copy(id = (index + 1).toLong())
            },
        )
    }

    @Test
    fun validWindowAndIntentEditUpdatesPlanAndKeepsOtherCheckins() {
        val result = SupervisionPlanEditor.edit(
            plan = plan,
            checkinId = 1L,
            windowStart = LocalTime.of(8, 0),
            windowEnd = LocalTime.of(9, 0),
            intent = CheckinIntent.Progress,
            schedule = schedule,
            nowMillis = 200L,
        ) as PlanEditResult.Updated

        val edited = result.plan.checkins.first { it.id == 1L }
        assertEquals(LocalTime.of(8, 0), edited.windowStart)
        assertEquals(LocalTime.of(9, 0), edited.windowEnd)
        assertEquals(CheckinIntent.Progress, edited.intent)
        assertEquals(plan.checkins.first { it.id == 1L }.draft, edited.draft)
        assertNull(edited.scheduledTime)
        assertEquals(200L, edited.updatedAt)
        assertEquals(plan.generatedAt, result.plan.generatedAt)
        assertEquals(plan.checkins.first { it.id == 2L }, result.plan.checkins.first { it.id == 2L })
    }

    @Test
    fun editRejectsOverlapTooShortAndQuietHours() {
        val overlap = SupervisionPlanEditor.edit(
            plan = plan,
            checkinId = 1L,
            windowStart = LocalTime.of(20, 45),
            windowEnd = LocalTime.of(21, 15),
            intent = CheckinIntent.Plan,
            schedule = schedule,
            nowMillis = 200L,
        ) as PlanEditResult.Invalid
        assertTrue(PlanValidationError.OverlappingWindows in overlap.errors)

        val tooShort = SupervisionPlanEditor.edit(
            plan = plan,
            checkinId = 1L,
            windowStart = LocalTime.of(8, 0),
            windowEnd = LocalTime.of(8, 9),
            intent = CheckinIntent.Plan,
            schedule = schedule,
            nowMillis = 200L,
        ) as PlanEditResult.Invalid
        assertTrue(PlanValidationError.WindowTooShort in tooShort.errors)

        val quiet = SupervisionPlanEditor.edit(
            plan = plan,
            checkinId = 1L,
            windowStart = LocalTime.of(23, 10),
            windowEnd = LocalTime.of(23, 50),
            intent = CheckinIntent.Plan,
            schedule = schedule,
            nowMillis = 200L,
        ) as PlanEditResult.Invalid
        assertTrue(PlanValidationError.QuietHours in quiet.errors)
    }

    @Test
    fun windowChangeClearsExistingScheduledTimeAndIntentOnlyKeepsIt() {
        val scheduledPlan = plan.copy(
            checkins = plan.checkins.mapIndexed { index, checkin ->
                if (index == 0) checkin.copy(scheduledTime = LocalTime.of(8, 12)) else checkin
            },
        )
        val intentOnly = SupervisionPlanEditor.edit(
            plan = scheduledPlan,
            checkinId = 1L,
            windowStart = scheduledPlan.checkins.first().windowStart,
            windowEnd = scheduledPlan.checkins.first().windowEnd,
            intent = CheckinIntent.Progress,
            schedule = schedule,
            nowMillis = 200L,
        ) as PlanEditResult.Updated
        assertEquals(LocalTime.of(8, 12), intentOnly.plan.checkins.first { it.id == 1L }.scheduledTime)

        val windowChanged = SupervisionPlanEditor.edit(
            plan = scheduledPlan,
            checkinId = 1L,
            windowStart = LocalTime.of(8, 0),
            windowEnd = LocalTime.of(9, 0),
            intent = CheckinIntent.Progress,
            schedule = schedule,
            nowMillis = 200L,
        ) as PlanEditResult.Updated
        assertNull(windowChanged.plan.checkins.first { it.id == 1L }.scheduledTime)
    }

    @Test
    fun missingCheckinReturnsNotFound() {
        assertEquals(
            PlanEditResult.NotFound,
            SupervisionPlanEditor.edit(
                plan = plan,
                checkinId = 99L,
                windowStart = LocalTime.of(8, 0),
                windowEnd = LocalTime.of(9, 0),
                intent = CheckinIntent.Plan,
                schedule = schedule,
                nowMillis = 200L,
            ),
        )
    }

    @Test
    fun editedPlanIsReturnedInChronologicalWindowOrder() {
        val unsorted = plan.copy(checkins = plan.checkins.reversed())
        val result = SupervisionPlanEditor.edit(
            plan = unsorted,
            checkinId = 1L,
            windowStart = LocalTime.of(8, 0),
            windowEnd = LocalTime.of(9, 0),
            intent = CheckinIntent.Progress,
            schedule = schedule,
            nowMillis = 200L,
        ) as PlanEditResult.Updated
        assertEquals(listOf(1L, 2L), result.plan.checkins.map { it.id })
    }
}
