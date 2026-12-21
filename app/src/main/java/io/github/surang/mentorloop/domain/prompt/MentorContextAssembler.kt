package io.github.surang.mentorloop.domain.prompt

import io.github.surang.mentorloop.domain.model.ConversationSummary
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.MentorProfile
import io.github.surang.mentorloop.domain.model.RecurrenceRule
import io.github.surang.mentorloop.domain.model.RecurrenceType
import io.github.surang.mentorloop.domain.model.Todo
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * An additional system-prompt layer appended after the core persona/time/goals context.
 * Future features (rolling summary, memory facts, plan-generation instructions) can implement
 * this without changing or duplicating the base prompt assembly.
 */
fun interface ContextPromptLayer {
    fun render(now: LocalDateTime, zone: ZoneId): String?
}

/**
 * Complete input for one mentor system-prompt assembly. Kept as a data class so later tickets
 * can extend the request with memory data or extra [ContextPromptLayer]s while chat and
 * supervision-plan generation continue to share one assembly path.
 */
data class MentorContextRequest(
    val profile: MentorProfile,
    val now: LocalDateTime,
    val zone: ZoneId,
    val goals: List<Goal> = emptyList(),
    val todos: List<Todo> = emptyList(),
    val upcomingHorizonDays: Int = GoalTodoSnapshotBuilder.DEFAULT_UPCOMING_HORIZON_DAYS,
    val conversationSummary: ConversationSummary? = null,
    val extraLayers: List<ContextPromptLayer> = emptyList(),
)

/**
 * Composes the mentor's system context from reusable layers:
 * 1. Base behavior, persona, safety boundaries, and current date/time from
 *    [MentorPromptAssembler] (never duplicated here).
 * 2. The learner's active goals and open todo snapshot.
 * 3. The persisted rolling conversation summary when one exists.
 * 4. Any extra layers supplied by callers for tool outcomes, supervision plan context, future
 *    structured memory, and plan-generation needs.
 */
object MentorContextAssembler {
    private val DUE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    fun assembleSystemPrompt(
        profile: MentorProfile,
        now: LocalDateTime,
        zone: ZoneId,
        goals: List<Goal> = emptyList(),
        todos: List<Todo> = emptyList(),
        upcomingHorizonDays: Int = GoalTodoSnapshotBuilder.DEFAULT_UPCOMING_HORIZON_DAYS,
        conversationSummary: ConversationSummary? = null,
        extraLayers: List<ContextPromptLayer> = emptyList(),
    ): String = assemble(
        MentorContextRequest(
            profile = profile,
            now = now,
            zone = zone,
            goals = goals,
            todos = todos,
            upcomingHorizonDays = upcomingHorizonDays,
            conversationSummary = conversationSummary,
            extraLayers = extraLayers,
        ),
    )

    fun assemble(request: MentorContextRequest): String {
        val snapshot = GoalTodoSnapshotBuilder.build(
            goals = request.goals,
            todos = request.todos,
            now = request.now,
            upcomingHorizonDays = request.upcomingHorizonDays,
        )
        return buildString {
            append(MentorPromptAssembler.assemble(request.profile, request.now, request.zone))
            appendLine()
            appendLine()
            append(renderGoalTodoSection(snapshot))
            val summary = request.conversationSummary?.content?.trim().orEmpty()
            if (summary.isNotEmpty()) {
                appendLine()
                appendLine()
                appendLine("【对话摘要】")
                appendLine(summary)
            }
            request.extraLayers.forEach { layer ->
                val section = layer.render(request.now, request.zone)?.trim().orEmpty()
                if (section.isNotEmpty()) {
                    appendLine()
                    appendLine()
                    append(section)
                }
            }
        }.trimEnd()
    }

    private fun renderGoalTodoSection(snapshot: GoalTodoSnapshot): String = buildString {
        appendLine("【当前目标与待办】")

        if (!snapshot.hasGoals) {
            appendLine("进行中的目标：暂无。")
        } else {
            appendLine("进行中的目标：")
            snapshot.activeGoals.forEach { item ->
                val goal = item.goal
                val details = buildList {
                    val category = singleLine(goal.category)
                    if (category.isNotEmpty()) add("类别：$category")
                    add("优先级：${goal.priority.label()}")
                    add("状态：进行中")
                    add("截止：${goal.deadline}${deadlineRelative(goal.deadline, snapshot.today)}")
                    if (item.totalTodoCount == 0) {
                        add("进度：暂无关联待办")
                    } else {
                        add("进度：${item.completedTodoCount}/${item.totalTodoCount} 个待办已完成")
                    }
                }
                appendLine("- ${singleLine(goal.title)}（${details.joinToString("；")}）")
                val description = singleLine(goal.description)
                if (description.isNotEmpty()) {
                    appendLine("  说明：$description")
                }
                val studyPlan = buildList {
                    if (goal.subjects.isNotEmpty()) {
                        add("科目：${goal.subjects.joinToString("、") { singleLine(it) }}")
                    }
                    goal.dailyStudyMinutes?.let { add("每日学习：$it 分钟") }
                }
                if (studyPlan.isNotEmpty()) {
                    appendLine("  学习安排：${studyPlan.joinToString("；")}")
                }
            }
        }

        if (!snapshot.hasTodos) {
            appendLine("未完成待办：暂无。")
        } else {
            appendLine("未完成待办：")
            appendTodoBucket(
                heading = "逾期",
                tag = "逾期",
                items = snapshot.overdueTodos,
            )
            appendTodoBucket(
                heading = "今天",
                tag = "今天",
                items = snapshot.todayTodos,
            )
            appendTodoBucket(
                heading = "未来 ${snapshot.upcomingHorizonDays} 天",
                tag = "即将",
                items = snapshot.upcomingTodos,
            )
            appendTodoBucket(
                heading = "稍后（${snapshot.upcomingHorizonDays} 天以后）",
                tag = "稍后",
                items = snapshot.laterTodos,
            )
            appendTodoBucket(
                heading = "未设置日期",
                tag = "未设日期",
                items = snapshot.unscheduledTodos,
            )
        }
    }.trimEnd()

    private fun StringBuilder.appendTodoBucket(
        heading: String,
        tag: String,
        items: List<TodoContextItem>,
    ) {
        if (items.isEmpty()) return
        appendLine("- $heading：")
        items.forEach { item ->
            val todo = item.todo
            val details = buildList {
                item.goalTitle?.let { title ->
                    val cleanTitle = singleLine(title)
                    if (cleanTitle.isNotEmpty()) add("目标：$cleanTitle")
                }
                todo.dueAt?.let { add("截止：${it.format(DUE_FORMATTER)}") }
                todo.estimatedMinutes?.let { add("预计 $it 分钟") }
                if (todo.recurrence.type != RecurrenceType.None) {
                    add("重复：${todo.recurrence.label()}")
                }
            }
            val suffix = if (details.isEmpty()) "" else "（${details.joinToString("；")}）"
            appendLine("  - [$tag] ${singleLine(todo.title)}$suffix")
            val notes = singleLine(todo.notes)
            if (notes.isNotEmpty()) {
                appendLine("    备注：$notes")
            }
        }
    }

    private fun GoalPriority.label(): String = when (this) {
        GoalPriority.High -> "高"
        GoalPriority.Medium -> "中"
        GoalPriority.Low -> "低"
    }

    private fun RecurrenceRule.label(): String = when (type) {
        RecurrenceType.None -> "无"
        RecurrenceType.Daily -> "每天"
        RecurrenceType.Weekly -> "每周"
        RecurrenceType.Custom -> "每 ${customIntervalDays.coerceAtLeast(1)} 天"
    }

    private fun deadlineRelative(deadline: LocalDate, today: LocalDate): String {
        val days = ChronoUnit.DAYS.between(today, deadline)
        return when {
            days > 0 -> "，还有 $days 天"
            days == 0L -> "，今天截止"
            else -> "，已过期 ${-days} 天"
        }
    }

    private fun singleLine(raw: String): String = raw.trim().replace(Regex("\\s+"), " ")
}
