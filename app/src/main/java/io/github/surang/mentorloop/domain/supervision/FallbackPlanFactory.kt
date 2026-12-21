package io.github.surang.mentorloop.domain.supervision

import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.CheckinWindow
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.PlanSource
import io.github.surang.mentorloop.domain.model.PlanStatus
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.model.Todo
import java.time.LocalDate

/**
 * Minimal deterministic fallback plan used when AI generation is unavailable, fails, or returns
 * invalid output. It respects the configured rhythm and windows and weaves in the first active
 * goal / open todo when one exists.
 */
object FallbackPlanFactory {
    fun create(
        targetDate: LocalDate,
        schedule: SupervisionSchedule,
        goals: List<Goal> = emptyList(),
        todos: List<Todo> = emptyList(),
        nowMillis: Long = 0L,
    ): SupervisionPlan {
        val windows = schedule.activeWindows()
        val intents = when (windows.size) {
            1 -> listOf(CheckinIntent.Plan)
            2 -> listOf(CheckinIntent.Plan, CheckinIntent.Review)
            else -> listOf(CheckinIntent.Plan, CheckinIntent.Progress, CheckinIntent.Review)
        }
        val focus = selectFocus(goals, todos)
        val checkins = windows.mapIndexed { index, window ->
            val intent = intents.getOrElse(index) { CheckinIntent.FollowUp }
            SupervisionCheckin(
                id = 0L,
                windowStart = window.start,
                windowEnd = window.end,
                scheduledTime = null,
                intent = intent,
                draft = draftFor(intent, window, focus?.title),
                status = CheckinStatus.Planned,
                linkedTodoId = focus?.todoId,
                createdAt = nowMillis,
                updatedAt = nowMillis,
            )
        }
        return SupervisionPlan(
            id = 0L,
            date = targetDate,
            generatedAt = nowMillis,
            source = PlanSource.Fallback,
            status = PlanStatus.Active,
            checkins = checkins,
            createdAt = nowMillis,
            updatedAt = nowMillis,
        )
    }

    private data class Focus(
        val title: String,
        val todoId: Long?,
    )

    private fun selectFocus(goals: List<Goal>, todos: List<Todo>): Focus? {
        val activeGoals = goals.filter { it.status == GoalStatus.Active }
        val activeGoalIds = activeGoals.map { it.id }.toSet()
        val topTodo = todos
            .asSequence()
            .filter { !it.isCompleted }
            .filter { it.goalId == null || it.goalId in activeGoalIds }
            .sortedWith(
                compareBy<Todo> { it.dueAt == null }
                    .thenBy { it.dueAt }
                    .thenBy { it.id },
            )
            .firstOrNull { it.title.trim().isNotEmpty() }
        if (topTodo != null) {
            return Focus(topTodo.title.trim(), topTodo.id.takeIf { it > 0L })
        }
        val topGoal = activeGoals
            .sortedWith(
                compareBy<Goal> { it.priority.ordinal }
                    .thenBy { it.deadline }
                    .thenBy { it.id },
            )
            .map { it.title.trim() }
            .firstOrNull { it.isNotEmpty() }
        return topGoal?.let { Focus(it, null) }
    }

    private fun draftFor(intent: CheckinIntent, window: CheckinWindow, focus: String?): String {
        val greeting = when (window.start.hour) {
            in 5..10 -> "早上好！"
            in 11..13 -> "中午好！"
            in 14..17 -> "下午好！"
            else -> "晚上好！"
        }
        return when (intent) {
            CheckinIntent.Plan -> if (focus != null) {
                "${greeting}先花 10 分钟定下今天的节奏，第一件事就从「$focus」开始。"
            } else {
                "${greeting}先花 10 分钟列出今天最重要的一件事，再开始学习。"
            }

            CheckinIntent.Progress -> if (focus != null) {
                "现在进度如何？挑一个和「$focus」有关的小步骤，告诉我卡在哪里或完成了什么。"
            } else {
                "现在进度如何？告诉我卡住的地方或刚完成的一步，我们一起调整节奏。"
            }

            CheckinIntent.Review -> if (focus != null) {
                "今天辛苦了。回头看看「$focus」和今天的进展，哪一步最值得肯定，明天先做什么？"
            } else {
                "今天辛苦了。回顾一下今天真正弄懂的部分和还没解决的问题，为明天定一个小目标。"
            }

            CheckinIntent.FollowUp -> if (focus != null) {
                "跟进一下「$focus」：现在推进到哪一步了？需要我帮你把下一步拆得更小吗？"
            } else {
                "跟进一下今天的安排：现在推进到哪一步了？需要我帮你把下一步拆得更小吗？"
            }
        }
    }
}
