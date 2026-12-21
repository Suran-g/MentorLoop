package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.ai.MiniJson
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.PendingAction
import io.github.surang.mentorloop.domain.model.PendingActionChange
import io.github.surang.mentorloop.domain.model.PendingActionStatus
import io.github.surang.mentorloop.domain.model.RecurrenceRule
import io.github.surang.mentorloop.domain.model.RecurrenceType
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import io.github.surang.mentorloop.domain.tools.GoalTodoCommand
import io.github.surang.mentorloop.domain.tools.GoalTodoToolValidator
import io.github.surang.mentorloop.domain.tools.GoalTodoTools
import io.github.surang.mentorloop.domain.tools.ToolOutcomeContextLayer
import io.github.surang.mentorloop.domain.tools.ToolValidationResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class GoalTodoToolValidatorTest {
    private val now = LocalDateTime.of(2026, 12, 20, 8, 10)
    private val zone = ZoneId.of("Asia/Shanghai")
    private val activeGoal = Goal(
        id = 1,
        title = "线性代数",
        description = "旧描述",
        category = "数学",
        deadline = LocalDate.of(2027, 1, 10),
        priority = GoalPriority.Medium,
        status = GoalStatus.Active,
    )
    private val archivedGoal = Goal(
        id = 2,
        title = "旧目标",
        deadline = LocalDate.of(2026, 12, 1),
        status = GoalStatus.Archived,
    )
    private val openTodo = Todo(
        id = 5,
        goalId = 1,
        title = "复习第一章",
        notes = "旧备注",
        dueAt = LocalDateTime.of(2026, 12, 21, 19, 0),
        recurrence = RecurrenceRule(RecurrenceType.None),
        estimatedMinutes = 30,
        status = TodoStatus.Open,
    )

    private fun validateRaw(
        tool: String,
        argsJson: String,
        goals: List<Goal> = listOf(activeGoal, archivedGoal),
        todos: List<Todo> = listOf(openTodo),
    ): ToolValidationResult = GoalTodoToolValidator.validate(tool, argsJson, goals, todos, now)

    private fun valid(
        tool: String,
        argsJson: String,
        goals: List<Goal> = listOf(activeGoal, archivedGoal),
        todos: List<Todo> = listOf(openTodo),
    ): ToolValidationResult.Valid = validateRaw(tool, argsJson, goals, todos) as ToolValidationResult.Valid

    private fun invalid(
        tool: String,
        argsJson: String,
        goals: List<Goal> = listOf(activeGoal, archivedGoal),
        todos: List<Todo> = listOf(openTodo),
    ): ToolValidationResult.Invalid = validateRaw(tool, argsJson, goals, todos) as ToolValidationResult.Invalid

    @Test
    fun createGoalDefaultsAndRejectsInvalidFields() {
        val explicit = valid(
            GoalTodoTools.CREATE_GOAL,
            """{"title":"  期末复习 ","description":"每天两小时","category":"考试","deadline":"2027-01-05","priority":"HIGH"}""",
        )
        val command = explicit.command as GoalTodoCommand.CreateGoal
        assertEquals("期末复习", command.title)
        assertEquals("每天两小时", command.description)
        assertEquals("考试", command.category)
        assertEquals(LocalDate.of(2027, 1, 5), command.deadline)
        assertEquals(GoalPriority.High, command.priority)
        assertEquals("创建目标「期末复习」", explicit.title)
        assertTrue(explicit.changes.any { it.label == "优先级" && it.after == "高" })
        assertTrue(explicit.argumentsJson.contains("\"title\":\"期末复习\""))

        val defaults = valid(GoalTodoTools.CREATE_GOAL, """{"title":"默认目标"}""")
        val defaultCommand = defaults.command as GoalTodoCommand.CreateGoal
        assertEquals("", defaultCommand.description)
        assertEquals("学习", defaultCommand.category)
        assertEquals(now.toLocalDate().plusDays(GoalTodoToolValidator.DEFAULT_DEADLINE_DAYS), defaultCommand.deadline)
        assertEquals(GoalPriority.Medium, defaultCommand.priority)

        assertTrue(invalid(GoalTodoTools.CREATE_GOAL, """{"title":"  "}""").message.contains("不能为空"))
        assertTrue(invalid(GoalTodoTools.CREATE_GOAL, """{"description":"x"}""").message.contains("缺少必填字段"))
        assertTrue(invalid(GoalTodoTools.CREATE_GOAL, """{"title":"x","priority":"urgent"}""").message.contains("low、medium 或 high"))
        assertTrue(invalid(GoalTodoTools.CREATE_GOAL, """{"title":"x","deadline":"2026-02-30"}""").message.contains("YYYY-MM-DD"))
        assertTrue(invalid(GoalTodoTools.CREATE_GOAL, """{"title":"x","extra":1}""").message.contains("不支持的字段"))
        assertTrue(invalid(GoalTodoTools.CREATE_GOAL, "{not json").message.contains("JSON"))
    }

    @Test
    fun updateGoalBuildsDiffAndRejectsInvalidState() {
        val validResult = valid(
            GoalTodoTools.UPDATE_GOAL,
            """{"goalId":1,"title":"线性代数冲刺","description":"","priority":"high"}""",
        )
        val command = validResult.command as GoalTodoCommand.UpdateGoal
        assertEquals(1L, command.goalId)
        assertEquals("线性代数冲刺", command.patch.title)
        assertEquals("", command.patch.description)
        assertEquals(GoalPriority.High, command.patch.priority)
        assertEquals("修改目标「线性代数」", validResult.title)
        val changes = validResult.changes.associateBy { it.label }
        assertEquals(PendingActionChange("标题", "线性代数", "线性代数冲刺"), changes["标题"])
        assertEquals(PendingActionChange("描述", "旧描述", "（空）"), changes["描述"])
        assertEquals(PendingActionChange("优先级", "中", "高"), changes["优先级"])

        assertTrue(invalid(GoalTodoTools.UPDATE_GOAL, """{"goalId":1}""").message.contains("至少提供"))
        assertTrue(invalid(GoalTodoTools.UPDATE_GOAL, """{"goalId":1,"title":"线性代数"}""").message.contains("没有实际变化"))
        assertTrue(invalid(GoalTodoTools.UPDATE_GOAL, """{"goalId":999,"title":"x"}""").message.contains("找不到 ID 为 999 的目标"))
        assertTrue(invalid(GoalTodoTools.UPDATE_GOAL, """{"goalId":2,"title":"x"}""").message.contains("已归档"))
        assertTrue(invalid(GoalTodoTools.UPDATE_GOAL, """{"goalId":1,"status":"paused"}""").message.contains("active、completed 或 archived"))
    }

    @Test
    fun archiveGoalValidatesExistingActiveGoal() {
        val validResult = valid(GoalTodoTools.ARCHIVE_GOAL, """{"goalId":1}""")
        assertEquals(GoalTodoCommand.ArchiveGoal(1), validResult.command)
        assertEquals("归档目标「线性代数」", validResult.title)
        assertEquals(
            listOf(PendingActionChange("状态", "进行中", "已归档")),
            validResult.changes,
        )

        assertTrue(invalid(GoalTodoTools.ARCHIVE_GOAL, """{"goalId":999}""").message.contains("找不到"))
        assertTrue(invalid(GoalTodoTools.ARCHIVE_GOAL, """{"goalId":2}""").message.contains("已经归档"))
        assertTrue(invalid(GoalTodoTools.ARCHIVE_GOAL, """{}""").message.contains("缺少必填字段"))
    }

    @Test
    fun createTodoValidatesLinkDateTimeRecurrenceAndLimits() {
        val validResult = valid(
            GoalTodoTools.CREATE_TODO,
            """{"goalId":1,"title":"整理错题","notes":"第三章","dueAt":"2026-12-22 20:30","recurrence":"custom","customIntervalDays":3,"estimatedMinutes":45}""",
        )
        val command = validResult.command as GoalTodoCommand.CreateTodo
        assertEquals(1L, command.goalId)
        assertEquals("整理错题", command.title)
        assertEquals("第三章", command.notes)
        assertEquals(LocalDateTime.of(2026, 12, 22, 20, 30), command.dueAt)
        assertEquals(RecurrenceRule(RecurrenceType.Custom, 3), command.recurrence)
        assertEquals(45, command.estimatedMinutes)
        assertEquals("创建待办「整理错题」", validResult.title)
        val labels = validResult.changes.map { it.label }
        assertTrue(labels.containsAll(listOf("标题", "关联目标", "备注", "截止时间", "重复规则", "预计时长")))
        assertTrue(validResult.changes.any { it.label == "关联目标" && it.after == "线性代数" })

        val minimal = valid(GoalTodoTools.CREATE_TODO, """{"title":"独立待办"}""")
        val minimalCommand = minimal.command as GoalTodoCommand.CreateTodo
        assertEquals(null, minimalCommand.goalId)
        assertEquals("", minimalCommand.notes)
        assertEquals(null, minimalCommand.dueAt)
        assertEquals(RecurrenceRule(RecurrenceType.None, 1), minimalCommand.recurrence)
        assertEquals(null, minimalCommand.estimatedMinutes)
        assertTrue(minimal.changes.any { it.label == "关联目标" && it.after == "独立待办" })

        assertTrue(invalid(GoalTodoTools.CREATE_TODO, """{"title":"x","goalId":999}""").message.contains("找不到 ID 为 999 的目标"))
        assertTrue(invalid(GoalTodoTools.CREATE_TODO, """{"title":"x","goalId":2}""").message.contains("不是进行中状态"))
        assertTrue(invalid(GoalTodoTools.CREATE_TODO, """{"title":"x","dueAt":"2026-12-22"}""").message.contains("YYYY-MM-DD HH:mm"))
        assertTrue(invalid(GoalTodoTools.CREATE_TODO, """{"title":"x","recurrence":"custom"}""").message.contains("customIntervalDays"))
        assertTrue(invalid(GoalTodoTools.CREATE_TODO, """{"title":"x","recurrence":"daily","customIntervalDays":3}""").message.contains("只有 custom"))
        assertTrue(invalid(GoalTodoTools.CREATE_TODO, """{"title":"x","estimatedMinutes":0}""").message.contains("超出允许范围"))
        assertTrue(invalid(GoalTodoTools.CREATE_TODO, """{"title":"x","estimatedMinutes":9999}""").message.contains("超出允许范围"))
    }

    @Test
    fun updateTodoBuildsDiffHandlesClearingAndRejectsInvalidFields() {
        val validResult = valid(
            GoalTodoTools.UPDATE_TODO,
            """{"todoId":5,"title":"复习第二章","notes":"","goalId":null,"dueAt":null,"estimatedMinutes":null}""",
        )
        val command = validResult.command as GoalTodoCommand.UpdateTodo
        assertEquals(5L, command.todoId)
        assertTrue(command.patch.goalIdSpecified)
        assertEquals(null, command.patch.goalId)
        assertTrue(command.patch.dueAtSpecified)
        assertEquals(null, command.patch.dueAt)
        assertTrue(command.patch.estimatedMinutesSpecified)
        assertEquals(null, command.patch.estimatedMinutes)
        val labels = validResult.changes.map { it.label }
        assertTrue(labels.containsAll(listOf("关联目标", "标题", "备注", "截止时间", "预计时长")))
        assertTrue(validResult.changes.any { it.label == "关联目标" && it.before == "线性代数" && it.after == "独立待办" })
        assertTrue(validResult.changes.any { it.label == "截止时间" && it.after == "不设截止时间" })
        val persistedArgs = MiniJson.parse(validResult.argumentsJson) as Map<*, *>
        assertTrue(persistedArgs.containsKey("dueAt"))
        assertEquals(null, persistedArgs["dueAt"])

        val customTodo = openTodo.copy(recurrence = RecurrenceRule(RecurrenceType.Custom, 2))
        val keepsInterval = valid(
            GoalTodoTools.UPDATE_TODO,
            """{"todoId":5,"title":"新标题","recurrence":"custom"}""",
            todos = listOf(customTodo),
        ).command as GoalTodoCommand.UpdateTodo
        assertEquals(RecurrenceRule(RecurrenceType.Custom, 2), keepsInterval.patch.recurrence)

        assertTrue(invalid(GoalTodoTools.UPDATE_TODO, """{"todoId":999,"title":"x"}""").message.contains("找不到 ID 为 999 的待办"))
        assertTrue(invalid(GoalTodoTools.UPDATE_TODO, """{"todoId":5}""").message.contains("至少提供"))
        assertTrue(invalid(GoalTodoTools.UPDATE_TODO, """{"todoId":5,"title":"复习第一章"}""").message.contains("没有实际变化"))
        assertTrue(invalid(GoalTodoTools.UPDATE_TODO, """{"todoId":5,"recurrence":"custom"}""").message.contains("customIntervalDays"))
        assertTrue(invalid(GoalTodoTools.UPDATE_TODO, """{"todoId":5,"customIntervalDays":3}""").message.contains("只有 custom"))
        assertTrue(invalid(GoalTodoTools.UPDATE_TODO, """{"todoId":5,"goalId":999}""").message.contains("找不到 ID 为 999 的目标"))
    }

    @Test
    fun completeTodoPreviewsRecurringNextOccurrenceAndRejectsCompleted() {
        val plain = valid(GoalTodoTools.COMPLETE_TODO, """{"todoId":5}""")
        assertEquals(GoalTodoCommand.CompleteTodo(5), plain.command)
        assertEquals("完成待办「复习第一章」", plain.title)
        assertEquals(listOf(PendingActionChange("状态", "未完成", "已完成")), plain.changes)

        val recurring = openTodo.copy(
            id = 6,
            recurrence = RecurrenceRule(RecurrenceType.Daily),
            dueAt = LocalDateTime.of(2026, 12, 20, 20, 0),
        )
        val recurringResult = valid(
            GoalTodoTools.COMPLETE_TODO,
            """{"todoId":6}""",
            todos = listOf(recurring),
        )
        assertTrue(recurringResult.changes.any { it.label == "下一次待办" && it.after.contains("2026-12-21 20:00") })
        assertTrue(recurringResult.summary.contains("下一次待办"))

        val completed = openTodo.copy(id = 7, status = TodoStatus.Completed, completedAt = 1L)
        assertTrue(invalid(GoalTodoTools.COMPLETE_TODO, """{"todoId":7}""", todos = listOf(completed)).message.contains("已经完成"))
        assertTrue(invalid(GoalTodoTools.COMPLETE_TODO, """{"todoId":999}""").message.contains("找不到"))
    }

    @Test
    fun unknownToolAndTargetedContextOutcomesAreHandled() {
        assertTrue(
            invalid("save_memory", """{}""").message.contains("未知的工具"),
        )

        val actions = listOf(
            PendingAction(
                id = 1,
                toolName = GoalTodoTools.CREATE_GOAL,
                argumentsJson = "{}",
                title = "创建目标「新目标」",
                summary = "待确认",
                status = PendingActionStatus.Pending,
                createdAt = 1L,
            ),
            PendingAction(
                id = 2,
                toolName = GoalTodoTools.UPDATE_GOAL,
                argumentsJson = "{}",
                title = "修改目标「线性代数」",
                summary = "已修改",
                changes = listOf(PendingActionChange("标题", "线性代数", "线性代数冲刺")),
                status = PendingActionStatus.Applied,
                createdAt = 2L,
                resolvedAt = 2L,
            ),
            PendingAction(
                id = 3,
                toolName = GoalTodoTools.ARCHIVE_GOAL,
                argumentsJson = "{}",
                title = "归档目标「旧目标」",
                summary = "已拒绝",
                status = PendingActionStatus.Rejected,
                createdAt = 3L,
                resolvedAt = 3L,
            ),
            PendingAction(
                id = 4,
                toolName = GoalTodoTools.CREATE_TODO,
                argumentsJson = "{}",
                title = "无法执行：创建待办",
                summary = "缺少必填字段：title",
                status = PendingActionStatus.Failed,
                errorDetail = "缺少必填字段：title",
                createdAt = 4L,
                resolvedAt = 4L,
            ),
            PendingAction(
                id = 5,
                toolName = "update_supervision_plan",
                argumentsJson = "{}",
                title = "调整今日督导计划",
                summary = "已自动应用",
                status = PendingActionStatus.Undone,
                createdAt = 5L,
                resolvedAt = 6L,
            ),
        )
        val rendered = ToolOutcomeContextLayer(actions).render(now, zone)
        assertFalse(rendered.isNullOrBlank())
        assertTrue(rendered!!.contains("【最近工具操作】"))
        assertTrue(rendered.contains("[待确认] 创建目标「新目标」"))
        assertTrue(rendered.contains("[已应用] 修改目标「线性代数」（标题：线性代数→线性代数冲刺）"))
        assertTrue(rendered.contains("[已拒绝] 归档目标「旧目标」"))
        assertTrue(rendered.contains("[失败] 无法执行：创建待办：缺少必填字段：title"))
        assertTrue(rendered.contains("[已撤销] 调整今日督导计划：已自动应用"))
    }
}
