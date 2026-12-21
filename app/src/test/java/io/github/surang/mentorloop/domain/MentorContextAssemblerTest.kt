package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.domain.model.ConversationSummary
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.MentorPresets
import io.github.surang.mentorloop.domain.model.RecurrenceRule
import io.github.surang.mentorloop.domain.model.RecurrenceType
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import io.github.surang.mentorloop.domain.prompt.ContextPromptLayer
import io.github.surang.mentorloop.domain.prompt.GoalTodoSnapshotBuilder
import io.github.surang.mentorloop.domain.prompt.MentorContextAssembler
import io.github.surang.mentorloop.domain.prompt.MentorContextRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class MentorContextAssemblerTest {
    private val fixedNow = LocalDateTime.of(2026, 12, 20, 8, 10)
    private val fixedZone = ZoneId.of("Asia/Shanghai")
    private val profile = MentorPresets.gentleSenior().copy(
        name = "测试导师",
        speakingStyle = "先鼓励，再给具体下一步",
    )

    @Test
    fun systemPromptIncludesPersonaTimeGoalProgressAndClassifiedTodos() {
        val goals = listOf(
            Goal(
                id = 1,
                title = "期末冲刺",
                description = "刷完三套模拟卷",
                category = "考试",
                deadline = LocalDate.of(2026, 12, 25),
                priority = GoalPriority.High,
                status = GoalStatus.Active,
                subjects = listOf("数学", "物理"),
                dailyStudyMinutes = 60,
            ),
            Goal(
                id = 2,
                title = "每日阅读",
                deadline = LocalDate.of(2027, 1, 20),
                priority = GoalPriority.Medium,
                status = GoalStatus.Active,
            ),
            Goal(
                id = 3,
                title = "已归档旧目标",
                deadline = LocalDate.of(2026, 12, 21),
                status = GoalStatus.Archived,
            ),
            Goal(
                id = 4,
                title = "已完成目标",
                deadline = LocalDate.of(2026, 12, 22),
                status = GoalStatus.Completed,
            ),
        )
        val todos = listOf(
            Todo(
                id = 10,
                goalId = 1,
                title = "补交概率论作业",
                dueAt = fixedNow.minusDays(1),
                estimatedMinutes = 30,
                status = TodoStatus.Open,
            ),
            Todo(
                id = 11,
                goalId = 1,
                title = "复习英语单词",
                dueAt = LocalDateTime.of(2026, 12, 20, 19, 0),
                status = TodoStatus.Open,
            ),
            Todo(
                id = 12,
                goalId = 1,
                title = "完成物理模拟卷",
                dueAt = LocalDateTime.of(2026, 12, 24, 10, 0),
                recurrence = RecurrenceRule(RecurrenceType.Weekly),
                status = TodoStatus.Open,
            ),
            Todo(
                id = 13,
                goalId = 1,
                title = "已经完成的错题整理",
                dueAt = fixedNow.minusDays(2),
                status = TodoStatus.Completed,
                completedAt = 1_700_000_000_000L,
            ),
            Todo(
                id = 14,
                title = "整理笔记",
                notes = "把第三章公式抄一遍",
                status = TodoStatus.Open,
            ),
            Todo(
                id = 15,
                goalId = 3,
                title = "归档目标的遗留待办",
                dueAt = fixedNow,
                status = TodoStatus.Open,
            ),
        )

        val prompt = MentorContextAssembler.assembleSystemPrompt(
            profile = profile,
            now = fixedNow,
            zone = fixedZone,
            goals = goals,
            todos = todos,
        )

        listOf(
            profile.name,
            profile.speakingStyle,
            "【人格】",
            "【安全边界】",
            "2026-12-20 08:10",
            "Asia/Shanghai",
            "【当前目标与待办】",
            "期末冲刺",
            "刷完三套模拟卷",
            "类别：考试",
            "优先级：高",
            "状态：进行中",
            "2026-12-25",
            "还有 5 天",
            "进度：1/4 个待办已完成",
            "科目：数学、物理",
            "每日学习：60 分钟",
            "每日阅读",
            "暂无关联待办",
            "补交概率论作业",
            "复习英语单词",
            "完成物理模拟卷",
            "每周",
            "整理笔记",
            "把第三章公式抄一遍",
        ).forEach { expected ->
            assertTrue("Prompt should contain structural value: $expected", prompt.contains(expected))
        }

        val lines = prompt.lines()
        assertTrue(lines.any { it.contains("补交概率论作业") && it.contains("[逾期]") })
        assertTrue(lines.any { it.contains("复习英语单词") && it.contains("[今天]") })
        assertTrue(lines.any { it.contains("完成物理模拟卷") && it.contains("[即将]") })
        assertTrue(lines.any { it.contains("整理笔记") && it.contains("[未设日期]") })

        listOf(
            "已归档旧目标",
            "已完成目标",
            "已经完成的错题整理",
            "归档目标的遗留待办",
        ).forEach { excluded ->
            assertFalse("Prompt must exclude inactive value: $excluded", prompt.contains(excluded))
        }

        val personaIndex = prompt.indexOf("【人格】")
        val timeIndex = prompt.indexOf("【当前时间】")
        val contextIndex = prompt.indexOf("【当前目标与待办】")
        assertTrue(personaIndex in 0 until timeIndex)
        assertTrue(timeIndex < contextIndex)
    }

    @Test
    fun snapshotClassifiesTodosRelativeToNowHorizonAndExcludesInactiveItems() {
        val goals = listOf(
            Goal(
                id = 1,
                title = "进行中目标",
                deadline = LocalDate.of(2027, 1, 10),
                priority = GoalPriority.High,
                status = GoalStatus.Active,
            ),
            Goal(
                id = 2,
                title = "归档目标",
                deadline = LocalDate.of(2026, 12, 21),
                status = GoalStatus.Archived,
            ),
        )
        val todos = listOf(
            Todo(
                id = 1,
                goalId = 1,
                title = "过去逾期",
                dueAt = fixedNow.minusDays(2),
            ),
            Todo(
                id = 2,
                goalId = 1,
                title = "今天早些时候逾期",
                dueAt = fixedNow.minusHours(1),
            ),
            Todo(
                id = 3,
                goalId = 1,
                title = "今天稍后",
                dueAt = LocalDateTime.of(2026, 12, 20, 20, 0),
            ),
            Todo(
                id = 4,
                goalId = 1,
                title = "六天后",
                dueAt = LocalDateTime.of(2026, 12, 26, 9, 0),
            ),
            Todo(
                id = 5,
                goalId = 1,
                title = "第七天边界",
                dueAt = LocalDateTime.of(2026, 12, 27, 23, 0),
            ),
            Todo(
                id = 6,
                goalId = 1,
                title = "第八天稍后",
                dueAt = LocalDateTime.of(2026, 12, 28, 0, 0),
            ),
            Todo(
                id = 7,
                goalId = 2,
                title = "归档目标待办",
                dueAt = fixedNow,
            ),
            Todo(
                id = 8,
                goalId = 1,
                title = "已完成待办",
                dueAt = fixedNow,
                status = TodoStatus.Completed,
                completedAt = 1_700_000_000_000L,
            ),
            Todo(
                id = 9,
                title = "无日期待办",
                dueAt = null,
            ),
            Todo(
                id = 10,
                title = "独立今天待办",
                dueAt = LocalDateTime.of(2026, 12, 20, 22, 0),
            ),
        )

        val snapshot = GoalTodoSnapshotBuilder.build(goals, todos, fixedNow, upcomingHorizonDays = 7)

        assertEquals(listOf("进行中目标"), snapshot.activeGoals.map { it.goal.title })
        assertEquals(1, snapshot.activeGoals.single().completedTodoCount)
        assertEquals(7, snapshot.activeGoals.single().totalTodoCount)
        assertEquals(listOf(1L, 2L), snapshot.overdueTodos.map { it.todo.id })
        assertEquals(listOf(3L, 10L), snapshot.todayTodos.map { it.todo.id })
        assertEquals(listOf(4L, 5L), snapshot.upcomingTodos.map { it.todo.id })
        assertEquals(listOf(6L), snapshot.laterTodos.map { it.todo.id })
        assertEquals(listOf(9L), snapshot.unscheduledTodos.map { it.todo.id })
        assertEquals("进行中目标", snapshot.todayTodos.first().goalTitle)
        assertNull(snapshot.unscheduledTodos.single().goalTitle)
        assertFalse(snapshot.isEmpty)
    }

    @Test
    fun emptyGoalsAndTodosRenderGracefulEmptyStateWhileRetainingPersonaAndTime() {
        val prompt = MentorContextAssembler.assembleSystemPrompt(
            profile = profile,
            now = fixedNow,
            zone = fixedZone,
            goals = emptyList(),
            todos = emptyList(),
        )

        listOf(
            profile.name,
            profile.speakingStyle,
            "2026-12-20 08:10",
            "Asia/Shanghai",
            "【当前目标与待办】",
            "进行中的目标：暂无",
            "未完成待办：暂无",
        ).forEach { expected ->
            assertTrue("Empty-state prompt should contain: $expected", prompt.contains(expected))
        }
        assertFalse(prompt.contains("[逾期]"))
        assertFalse(prompt.contains("[今天]"))

        val emptySnapshot = GoalTodoSnapshotBuilder.build(emptyList(), emptyList(), fixedNow)
        assertTrue(emptySnapshot.isEmpty)
    }

    @Test
    fun standaloneTodosAppearEvenWhenOnlyInactiveGoalsExist() {
        val goals = listOf(
            Goal(
                id = 1,
                title = "旧归档目标",
                deadline = LocalDate.of(2026, 12, 21),
                status = GoalStatus.Archived,
            ),
        )
        val todos = listOf(
            Todo(
                id = 1,
                title = "独立待办",
                dueAt = LocalDateTime.of(2026, 12, 20, 21, 0),
            ),
        )

        val prompt = MentorContextAssembler.assembleSystemPrompt(
            profile = profile,
            now = fixedNow,
            zone = fixedZone,
            goals = goals,
            todos = todos,
        )

        assertTrue(prompt.contains("进行中的目标：暂无"))
        assertTrue(prompt.contains("独立待办"))
        assertTrue(prompt.lines().any { it.contains("独立待办") && it.contains("[今天]") })
        assertFalse(prompt.contains("旧归档目标"))
    }

    @Test
    fun extraLayersAppendAfterCoreContextForFutureSummaryAndMemory() {
        val request = MentorContextRequest(
            profile = profile,
            now = fixedNow,
            zone = fixedZone,
            goals = listOf(
                Goal(
                    id = 1,
                    title = "期末冲刺",
                    deadline = LocalDate.of(2026, 12, 25),
                    priority = GoalPriority.High,
                    status = GoalStatus.Active,
                ),
            ),
            todos = listOf(
                Todo(
                    id = 1,
                    goalId = 1,
                    title = "复习英语单词",
                    dueAt = LocalDateTime.of(2026, 12, 20, 9, 0),
                ),
            ),
            extraLayers = listOf(
                ContextPromptLayer { _, zone ->
                    "【记忆】\n- 学习者偏好早上学习（${zone.id}）"
                },
                ContextPromptLayer { _, _ -> "   " },
            ),
        )

        val prompt = MentorContextAssembler.assemble(request)

        assertTrue(prompt.contains("【记忆】"))
        assertTrue(prompt.contains("学习者偏好早上学习（Asia/Shanghai）"))
        assertTrue(prompt.indexOf("【当前目标与待办】") < prompt.indexOf("【记忆】"))
        assertTrue(prompt.contains("期末冲刺"))
        assertTrue(prompt.contains("复习英语单词"))
        assertTrue(prompt.contains("测试导师"))
    }

    @Test
    fun conversationSummaryIsIncludedAfterGoalsAndBeforeExtraMemoryLayerOnlyWhenPresent() {
        val goals = listOf(
            Goal(
                id = 1,
                title = "期末冲刺",
                deadline = LocalDate.of(2026, 12, 25),
                priority = GoalPriority.High,
                status = GoalStatus.Active,
            ),
        )
        val baseRequest = MentorContextRequest(
            profile = profile,
            now = fixedNow,
            zone = fixedZone,
            goals = goals,
            extraLayers = listOf(
                ContextPromptLayer { _, _ -> "【记忆】\n- 偏好晨间学习" },
            ),
        )
        val summary = ConversationSummary(
            content = "此前讨论了概率论第一章，学习者承诺今晚完成习题。",
            lastCoveredMessageId = 12L,
            updatedAt = 1_700_000_000_000L,
        )

        val withSummary = MentorContextAssembler.assemble(
            baseRequest.copy(conversationSummary = summary),
        )
        val goalIndex = withSummary.indexOf("【当前目标与待办】")
        val summaryIndex = withSummary.indexOf("【对话摘要】")
        val memoryIndex = withSummary.indexOf("【记忆】")

        assertTrue(withSummary.contains(summary.content))
        assertTrue(goalIndex in 0 until summaryIndex)
        assertTrue(summaryIndex < memoryIndex)

        val withoutSummary = MentorContextAssembler.assemble(baseRequest)
        assertFalse(withoutSummary.contains("【对话摘要】"))
        assertFalse(withoutSummary.contains(summary.content))
        assertTrue(withoutSummary.contains("【记忆】"))

        val blankSummary = MentorContextAssembler.assemble(
            baseRequest.copy(conversationSummary = summary.copy(content = "   ")),
        )
        assertFalse(blankSummary.contains("【对话摘要】"))
    }
}
