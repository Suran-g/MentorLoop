package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.PlanSource
import io.github.surang.mentorloop.domain.model.PlanStatus
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import io.github.surang.mentorloop.domain.supervision.CheckinValidationInput
import io.github.surang.mentorloop.domain.supervision.FallbackPlanFactory
import io.github.surang.mentorloop.domain.supervision.SupervisionPlanValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class FallbackPlanFactoryTest {
    private val date = LocalDate.of(2026, 12, 20)

    @Test
    fun defaultFallbackIsDeterministicAndValid() {
        val first = FallbackPlanFactory.create(
            targetDate = date,
            schedule = SupervisionSchedule(),
            nowMillis = 1000L,
        )
        val second = FallbackPlanFactory.create(
            targetDate = date,
            schedule = SupervisionSchedule(),
            nowMillis = 1000L,
        )

        assertEquals(first, second)
        assertEquals(date, first.date)
        assertEquals(PlanSource.Fallback, first.source)
        assertEquals(PlanStatus.Active, first.status)
        assertEquals(1000L, first.generatedAt)
        assertEquals(2, first.checkins.size)
        assertEquals(listOf(CheckinIntent.Plan, CheckinIntent.Review), first.checkins.map { it.intent })
        assertEquals(
            listOf(SupervisionSchedule.DEFAULT_MORNING_WINDOW, SupervisionSchedule.DEFAULT_EVENING_WINDOW),
            first.checkins.map { it.windowStart to it.windowEnd }.map { (s, e) ->
                io.github.surang.mentorloop.domain.model.CheckinWindow(s, e)
            },
        )
        first.checkins.forEach { checkin ->
            assertEquals(CheckinStatus.Planned, checkin.status)
            assertNull(checkin.scheduledTime)
            assertEquals(1000L, checkin.createdAt)
            assertEquals(1000L, checkin.updatedAt)
            assertTrue(checkin.draft.isNotBlank())
        }
        val errors = SupervisionPlanValidator.validate(
            checkins = first.checkins.map { it.toValidationInput() },
            schedule = SupervisionSchedule(),
            allowedWindows = SupervisionSchedule().activeWindows(),
        )
        assertTrue(errors.isEmpty())
    }

    @Test
    fun fallbackPersonalizesDraftsWithFirstOpenTodoOrActiveGoal() {
        val goal = Goal(
            id = 1,
            title = "概率论冲刺",
            deadline = LocalDate.of(2027, 1, 10),
            priority = GoalPriority.High,
            status = GoalStatus.Active,
        )
        val todo = Todo(
            id = 2,
            goalId = 1,
            title = "复习条件概率",
            dueAt = LocalDateTime.of(2026, 12, 20, 18, 0),
            status = TodoStatus.Open,
        )
        val withTodo = FallbackPlanFactory.create(date, SupervisionSchedule(), listOf(goal), listOf(todo), 5L)
        assertTrue(withTodo.checkins.first().draft.contains("复习条件概率"))

        val goalOnly = FallbackPlanFactory.create(date, SupervisionSchedule(), listOf(goal), emptyList(), 5L)
        assertTrue(goalOnly.checkins.first().draft.contains("概率论冲刺"))

        val archivedGoal = goal.copy(status = GoalStatus.Archived)
        val completedTodo = todo.copy(status = TodoStatus.Completed)
        val ignored = FallbackPlanFactory.create(
            date,
            SupervisionSchedule(),
            listOf(archivedGoal),
            listOf(completedTodo),
            5L,
        )
        assertTrue(!ignored.checkins.first().draft.contains("复习条件概率"))
        assertTrue(!ignored.checkins.first().draft.contains("概率论冲刺"))
    }

    @Test
    fun fallbackSupportsOneTwoAndThreeCheckinsAndMiddayWindow() {
        val one = FallbackPlanFactory.create(date, SupervisionSchedule(checkinsPerDay = 1), nowMillis = 1L)
        assertEquals(listOf(CheckinIntent.Plan), one.checkins.map { it.intent })
        assertEquals(1, one.checkins.size)

        val three = FallbackPlanFactory.create(date, SupervisionSchedule(checkinsPerDay = 3), nowMillis = 1L)
        assertEquals(
            listOf(CheckinIntent.Plan, CheckinIntent.Progress, CheckinIntent.Review),
            three.checkins.map { it.intent },
        )
        assertEquals(
            listOf(
                SupervisionSchedule.DEFAULT_MORNING_WINDOW,
                SupervisionSchedule.DEFAULT_MIDDAY_WINDOW,
                SupervisionSchedule.DEFAULT_EVENING_WINDOW,
            ),
            three.checkins.map { io.github.surang.mentorloop.domain.model.CheckinWindow(it.windowStart, it.windowEnd) },
        )

        val errors = SupervisionPlanValidator.validate(
            checkins = three.checkins.map { it.toValidationInput() },
            schedule = SupervisionSchedule(checkinsPerDay = 3),
            allowedWindows = SupervisionSchedule(checkinsPerDay = 3).activeWindows(),
        )
        assertTrue(errors.isEmpty())
    }

    private fun SupervisionCheckin.toValidationInput() = CheckinValidationInput(
        windowStart = windowStart,
        windowEnd = windowEnd,
        scheduledTime = scheduledTime,
        intent = intent,
        draft = draft,
    )
}
