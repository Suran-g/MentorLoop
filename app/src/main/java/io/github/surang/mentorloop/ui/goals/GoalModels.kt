package io.github.surang.mentorloop.ui.goals

import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalProgress
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.GoalTemplateKind
import io.github.surang.mentorloop.domain.model.RecurrenceRule
import io.github.surang.mentorloop.domain.model.RecurrenceType
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.ui.today.TodayCopy
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class GoalTemplateInfo(
    val kind: GoalTemplateKind,
    val index: String,
    val title: String,
    val description: String,
    val meta: String,
    val actionLabel: String,
    val defaultGoalTitle: String,
    val defaultDescription: String,
    val defaultCategory: String,
    val defaultPriority: GoalPriority,
    val defaultDeadlineDays: Long,
    val defaultStudyMinutes: Int,
    val defaultSubjects: List<String>,
)

object GoalCopy {
    fun priorityLabel(priority: GoalPriority): String = when (priority) {
        GoalPriority.High -> "高优先级"
        GoalPriority.Medium -> "中优先级"
        GoalPriority.Low -> "低优先级"
    }

    fun statusLabel(status: GoalStatus): String = when (status) {
        GoalStatus.Active -> "进行中"
        GoalStatus.Completed -> "已完成"
        GoalStatus.Archived -> "已归档"
    }

    fun templateLabel(kind: GoalTemplateKind?): String? = when (kind) {
        GoalTemplateKind.ExamPrep -> "考试备考"
        GoalTemplateKind.DailySelfStudy -> "每日自学"
        null -> null
    }

    fun formatDeadline(date: LocalDate): String =
        "${date.year} 年 ${date.monthValue} 月 ${date.dayOfMonth} 日"

    fun remainingDaysLabel(deadline: LocalDate, today: LocalDate): String {
        val days = ChronoUnit.DAYS.between(today, deadline)
        return when {
            days > 0 -> "还剩 $days 天"
            days == 0L -> "今天截止"
            else -> "已过期 ${-days} 天"
        }
    }

    fun percentLabel(rate: Float): String =
        "${kotlin.math.round(rate.coerceIn(0f, 1f) * 100).toInt()}%"

    fun averageCompletionPercent(progressList: List<GoalProgress>): Int =
        if (progressList.isEmpty()) {
            0
        } else {
            kotlin.math.round(progressList.map { it.completionRate }.average() * 100).toInt()
        }
}

object TodoCopy {
    fun recurrenceLabel(rule: RecurrenceRule): String = when (rule.type) {
        RecurrenceType.None -> "不重复"
        RecurrenceType.Daily -> "每日"
        RecurrenceType.Weekly -> "每周"
        RecurrenceType.Custom -> "每 ${rule.customIntervalDays.coerceAtLeast(1)} 天"
    }

    fun summary(todo: Todo): String {
        val parts = buildList {
            if (todo.notes.isNotBlank()) add(todo.notes)
            if (todo.recurrence.type != RecurrenceType.None) {
                add(recurrenceLabel(todo.recurrence))
            }
            todo.estimatedMinutes?.let { add("$it 分钟") }
        }
        return parts.joinToString(" · ").ifBlank { "待办" }
    }

    fun dayLabel(todo: Todo, today: LocalDate): String? {
        if (todo.isCompleted) return "已完成"
        val dueDate = todo.dueAt?.toLocalDate() ?: return null
        val days = ChronoUnit.DAYS.between(today, dueDate)
        return when {
            days == 0L -> "今天"
            days == 1L -> "明天"
            days == -1L -> "昨天"
            days > 1L -> "$days 天后"
            else -> "已过期 ${-days} 天"
        }
    }

    fun timeText(todo: Todo): String? = todo.dueAt?.let { TodayCopy.formatTime(it.toLocalTime()) }
}
