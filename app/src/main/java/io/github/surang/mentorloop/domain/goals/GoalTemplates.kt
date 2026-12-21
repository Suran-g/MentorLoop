package io.github.surang.mentorloop.domain.goals

import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.GoalTemplateKind
import io.github.surang.mentorloop.domain.model.RecurrenceRule
import io.github.surang.mentorloop.domain.model.RecurrenceType
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import java.time.LocalDate
import java.time.LocalTime

data class TemplateInstantiation(
    val goal: Goal,
    val todos: List<Todo>,
)

/**
 * Builds ordinary goal + todo records for the two starting templates. Nothing returned here is
 * special: once persisted, template records are edited and completed like any other record.
 */
object GoalTemplates {
    private val DEFAULT_STUDY_TIME: LocalTime = LocalTime.of(19, 0)
    private val MOCK_TEST_TIME: LocalTime = LocalTime.of(9, 0)
    private val SELF_STUDY_TIME: LocalTime = LocalTime.of(20, 0)

    fun examPrep(
        title: String,
        description: String,
        category: String,
        examDate: LocalDate,
        subjects: List<String>,
        dailyStudyMinutes: Int,
        priority: GoalPriority,
        today: LocalDate,
        nowMillis: Long,
    ): TemplateInstantiation {
        val cleanSubjects = subjects.map { it.trim() }.filter { it.isNotEmpty() }
            .ifEmpty { listOf("综合") }
        val minutes = dailyStudyMinutes.coerceAtLeast(1)
        val perSubject = distributeMinutes(minutes, cleanSubjects.size)
        val goal = Goal(
            title = title.trim(),
            description = description.trim(),
            category = category.trim().ifBlank { "考试" },
            deadline = examDate,
            priority = priority,
            status = GoalStatus.Active,
            template = GoalTemplateKind.ExamPrep,
            subjects = cleanSubjects,
            dailyStudyMinutes = minutes,
            createdAt = nowMillis,
            updatedAt = nowMillis,
        )
        val subjectTodos = cleanSubjects.mapIndexed { index, subject ->
            val subjectMinutes = perSubject[index]
            Todo(
                title = "复习 $subject",
                notes = "每日科目练习 · 约 $subjectMinutes 分钟",
                dueAt = today.atTime(DEFAULT_STUDY_TIME),
                recurrence = RecurrenceRule(type = RecurrenceType.Daily),
                estimatedMinutes = subjectMinutes,
                status = TodoStatus.Open,
                createdAt = nowMillis,
                updatedAt = nowMillis,
            )
        }
        val mockTest = Todo(
            title = "每周模拟测试",
            notes = "每周模考 · 检验本周复习效果",
            dueAt = today.plusDays(6).atTime(MOCK_TEST_TIME),
            recurrence = RecurrenceRule(type = RecurrenceType.Weekly),
            estimatedMinutes = maxOf(60, minutes),
            status = TodoStatus.Open,
            createdAt = nowMillis,
            updatedAt = nowMillis,
        )
        return TemplateInstantiation(goal = goal, todos = subjectTodos + mockTest)
    }

    fun dailySelfStudy(
        title: String,
        description: String,
        category: String,
        deadline: LocalDate,
        dailyStudyMinutes: Int,
        priority: GoalPriority,
        today: LocalDate,
        nowMillis: Long,
    ): TemplateInstantiation {
        val minutes = dailyStudyMinutes.coerceAtLeast(1)
        val goal = Goal(
            title = title.trim(),
            description = description.trim(),
            category = category.trim().ifBlank { "习惯" },
            deadline = deadline,
            priority = priority,
            status = GoalStatus.Active,
            template = GoalTemplateKind.DailySelfStudy,
            dailyStudyMinutes = minutes,
            createdAt = nowMillis,
            updatedAt = nowMillis,
        )
        val dailyTodo = Todo(
            title = "完成今天的阅读或练习",
            notes = "每日阅读或练习 · ${minutes} 分钟",
            dueAt = today.atTime(SELF_STUDY_TIME),
            recurrence = RecurrenceRule(type = RecurrenceType.Daily),
            estimatedMinutes = minutes,
            status = TodoStatus.Open,
            createdAt = nowMillis,
            updatedAt = nowMillis,
        )
        return TemplateInstantiation(goal = goal, todos = listOf(dailyTodo))
    }

    private fun distributeMinutes(total: Int, parts: Int): List<Int> {
        if (parts <= 0) return emptyList()
        val base = total / parts
        val remainder = total % parts
        return List(parts) { index -> base + if (index < remainder) 1 else 0 }
            .map { it.coerceAtLeast(1) }
    }
}
