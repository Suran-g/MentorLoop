package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.domain.goals.GoalTemplates
import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.GoalTemplateKind
import io.github.surang.mentorloop.domain.model.RecurrenceRule
import io.github.surang.mentorloop.domain.model.RecurrenceType
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import io.github.surang.mentorloop.domain.model.completeTodo
import io.github.surang.mentorloop.domain.model.goalProgress
import io.github.surang.mentorloop.domain.model.goalStreakDays
import io.github.surang.mentorloop.domain.model.todayTodos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class GoalTodoRulesTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.of(2026, 12, 20)
    private val now = LocalDateTime.of(2026, 12, 20, 8, 10)
    private val nowMillis = now.atZone(zone).toInstant().toEpochMilli()

    @Test
    fun completingRecurringTodoGeneratesNextOccurrenceForEachRule() {
        val daily = Todo(
            id = 1,
            title = "daily",
            dueAt = LocalDateTime.of(2026, 12, 20, 9, 0),
            recurrence = RecurrenceRule(RecurrenceType.Daily),
            createdAt = 10,
            updatedAt = 10,
        )
        val dailyCompletion = completeTodo(daily, nowMillis, now)
        assertEquals(TodoStatus.Completed, dailyCompletion.completed.status)
        assertEquals(nowMillis, dailyCompletion.completed.completedAt)
        assertEquals(LocalDateTime.of(2026, 12, 21, 9, 0), dailyCompletion.next?.dueAt)
        assertEquals(0L, dailyCompletion.next?.id)
        assertEquals(TodoStatus.Open, dailyCompletion.next?.status)
        assertNull(dailyCompletion.next?.completedAt)

        val weekly = daily.copy(
            recurrence = RecurrenceRule(RecurrenceType.Weekly),
            dueAt = LocalDateTime.of(2026, 12, 20, 9, 0),
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 27, 9, 0),
            completeTodo(weekly, nowMillis, now).next?.dueAt,
        )

        val custom = daily.copy(
            recurrence = RecurrenceRule(RecurrenceType.Custom, customIntervalDays = 3),
            dueAt = LocalDateTime.of(2026, 12, 20, 9, 0),
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 23, 9, 0),
            completeTodo(custom, nowMillis, now).next?.dueAt,
        )

        val noDue = daily.copy(dueAt = null, recurrence = RecurrenceRule(RecurrenceType.Daily))
        assertEquals(
            now.plusDays(1),
            completeTodo(noDue, nowMillis, now).next?.dueAt,
        )

        val none = daily.copy(recurrence = RecurrenceRule(RecurrenceType.None))
        assertNull(completeTodo(none, nowMillis, now).next)
    }

    @Test
    fun goalProgressAndStreakUseCompletedLinkedTodos() {
        fun completedOn(id: Long, date: LocalDate, goalId: Long = 1) = Todo(
            id = id,
            goalId = goalId,
            title = "done-$id",
            status = TodoStatus.Completed,
            completedAt = date.atTime(20, 0).atZone(zone).toInstant().toEpochMilli(),
            dueAt = date.atTime(20, 0),
        )

        val todos = listOf(
            completedOn(1, today),
            completedOn(2, today.minusDays(1)),
            completedOn(3, today.minusDays(2)),
            completedOn(4, today.minusDays(4)),
            Todo(id = 5, goalId = 1, title = "open"),
            completedOn(6, today, goalId = 2),
        )
        assertEquals(4, goalProgress(todos, 1).completedCount)
        assertEquals(5, goalProgress(todos, 1).totalCount)
        assertEquals(0.8f, goalProgress(todos, 1).completionRate, 0.0001f)
        assertEquals(3, goalStreakDays(todos, 1, today, zone))
        // Today not completed yet still counts a streak ending yesterday.
        assertEquals(2, goalStreakDays(todos.drop(1) + Todo(id = 7, goalId = 1, title = "open"), 1, today, zone))
        assertEquals(0, goalStreakDays(todos, 99, today, zone))
    }

    @Test
    fun todaySelectionIncludesDueTodayOpenOverdueAndCompletedToday() {
        val todos = listOf(
            Todo(
                id = 1,
                title = "overdue",
                dueAt = now.minusDays(1),
                status = TodoStatus.Open,
            ),
            Todo(
                id = 2,
                title = "due-today-open",
                dueAt = today.atTime(10, 0),
                status = TodoStatus.Open,
            ),
            Todo(
                id = 3,
                title = "due-today-done",
                dueAt = today.atTime(7, 0),
                status = TodoStatus.Completed,
                completedAt = nowMillis,
            ),
            Todo(
                id = 4,
                title = "future",
                dueAt = today.plusDays(1).atTime(9, 0),
                status = TodoStatus.Open,
            ),
            Todo(
                id = 5,
                title = "no-due",
                status = TodoStatus.Open,
            ),
            Todo(
                id = 6,
                title = "done-yesterday",
                dueAt = today.minusDays(1).atTime(12, 0),
                status = TodoStatus.Completed,
                completedAt = today.minusDays(1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
            ),
            Todo(
                id = 7,
                title = "overdue-done-today",
                dueAt = today.minusDays(2).atTime(10, 0),
                status = TodoStatus.Completed,
                completedAt = nowMillis,
            ),
        )
        val selected = todayTodos(todos, now, zone)
        assertEquals(listOf(1L, 2L, 3L, 7L), selected.map { it.id })
        assertEquals(7L, selected.first { it.title == "overdue-done-today" }.id)
    }

    @Test
    fun templatesBuildExamPrepAndDailySelfStudyRecords() {
        val exam = GoalTemplates.examPrep(
            title = "物理期末",
            description = "刷题",
            category = "考试",
            examDate = LocalDate.of(2027, 1, 15),
            subjects = listOf("数学", "物理"),
            dailyStudyMinutes = 61,
            priority = GoalPriority.High,
            today = today,
            nowMillis = nowMillis,
        )
        assertEquals(GoalTemplateKind.ExamPrep, exam.goal.template)
        assertEquals(LocalDate.of(2027, 1, 15), exam.goal.deadline)
        assertEquals(listOf("数学", "物理"), exam.goal.subjects)
        assertEquals(61, exam.goal.dailyStudyMinutes)
        assertEquals(GoalStatus.Active, exam.goal.status)
        assertEquals(3, exam.todos.size)
        val dailySubjectTodos = exam.todos.filter { it.recurrence.type == RecurrenceType.Daily }
        assertEquals(2, dailySubjectTodos.size)
        assertEquals(61, dailySubjectTodos.sumOf { it.estimatedMinutes ?: 0 })
        assertEquals(today, dailySubjectTodos.first().dueAt?.toLocalDate())
        assertEquals(1, exam.todos.count { it.recurrence.type == RecurrenceType.Weekly })
        val mock = exam.todos.first { it.recurrence.type == RecurrenceType.Weekly }
        assertEquals(today.plusDays(6), mock.dueAt?.toLocalDate())
        assertTrue(mock.estimatedMinutes!! >= 60)

        val selfStudy = GoalTemplates.dailySelfStudy(
            title = "每日阅读",
            description = "睡前阅读",
            category = "习惯",
            deadline = today.plusDays(30),
            dailyStudyMinutes = 30,
            priority = GoalPriority.Medium,
            today = today,
            nowMillis = nowMillis,
        )
        assertEquals(GoalTemplateKind.DailySelfStudy, selfStudy.goal.template)
        assertEquals(30, selfStudy.goal.dailyStudyMinutes)
        assertEquals(1, selfStudy.todos.size)
        val daily = selfStudy.todos.single()
        assertEquals(RecurrenceType.Daily, daily.recurrence.type)
        assertEquals(30, daily.estimatedMinutes)
        assertEquals(today.atTime(20, 0), daily.dueAt)
    }
}
